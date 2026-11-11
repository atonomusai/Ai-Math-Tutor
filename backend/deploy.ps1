# Deploys the AI Tutor backend to Cloudflare (Worker + D1) from this Windows PC.
# Run in PowerShell from the backend folder:   powershell -ExecutionPolicy Bypass -File .\deploy.ps1
# Safe to run again: it reuses the database and only asks for keys you choose to (re)enter.
$ErrorActionPreference = "Continue"  # wrangler prints notes on stderr; exit codes are checked instead
Set-Location $PSScriptRoot

function Step($text) { Write-Host "`n== $text" -ForegroundColor Cyan }

Step "1/7 Installing tools (npm install)"
npm install
if ($LASTEXITCODE -ne 0) { throw "npm install failed. Install Node.js 20+ from nodejs.org and try again." }

Step "2/7 Cloudflare sign-in"
npx wrangler whoami 2>&1 | Out-String | Tee-Object -Variable who | Out-Null
if ($who -notmatch "associated with the email") {
    Write-Host "A browser window opens: sign in to Cloudflare and click Allow."
    npx wrangler login
    if ($LASTEXITCODE -ne 0) { throw "Cloudflare sign-in failed." }
}

Step "3/7 Database (D1: ai_tutor)"
$toml = Get-Content wrangler.toml -Raw
$dbId = $null
$list = npx wrangler d1 list --json 2>$null | Out-String
try {
    $dbs = $list | ConvertFrom-Json
    $existing = $dbs | Where-Object { $_.name -eq "ai_tutor" } | Select-Object -First 1
    if ($existing) { $dbId = $existing.uuid }
} catch { }
if (-not $dbId) {
    $created = npx wrangler d1 create ai_tutor 2>&1 | Out-String
    Write-Host $created
    $m = [regex]::Match($created, 'database_id"?\s*[:=]\s*"([0-9a-fA-F-]{36})"')
    if (-not $m.Success) { throw "Could not read the new database id. Copy it into wrangler.toml (database_id) and run again." }
    $dbId = $m.Groups[1].Value
}
Write-Host "Database id: $dbId"
$toml = [regex]::Replace($toml, 'database_id = "[^"]*"', "database_id = `"$dbId`"")

Step "4/7 Firebase project id"
$fm = [regex]::Match($toml, 'FIREBASE_PROJECT_ID = "([^"]*)"')
$fid = $fm.Groups[1].Value
if ($fid -eq "" -or $fid -like "REPLACE*") {
    Write-Host "Firebase console > Project settings > General > Project ID (e.g. ai-tutor-12345)"
    $fid = Read-Host "Firebase project id"
    $toml = $toml.Replace($fm.Value, "FIREBASE_PROJECT_ID = `"$fid`"")
} else { Write-Host "Using $fid" }
Set-Content -Path wrangler.toml -Value $toml -NoNewline

Step "5/7 Creating tables"
npx wrangler d1 migrations apply ai_tutor --remote
if ($LASTEXITCODE -ne 0) { throw "Creating tables failed." }

Step "6/7 API keys (stored as Cloudflare secrets, never in code)"
$secrets = npx wrangler secret list 2>$null | Out-String
foreach ($name in @("GEMINI_API_KEY", "GROQ_API_KEY", "TAVILY_API_KEY")) {
    $have = $secrets -match $name
    $ask = $true
    if ($have) { $ask = (Read-Host "$name is already set. Replace it? (y/N)") -match '^[yY]' }
    if ($ask) {
        Write-Host "Paste $name and press Enter:"
        npx wrangler secret put $name
        if ($LASTEXITCODE -ne 0) { throw "Saving $name failed." }
    }
}

Step "7/7 Deploying the Worker"
$out = npx wrangler deploy 2>&1 | Out-String
Write-Host $out
if ($LASTEXITCODE -ne 0) { throw "Deploy failed (see above)." }
$um = [regex]::Match($out, 'https://[a-zA-Z0-9.-]+\.workers\.dev')
if ($um.Success) {
    $url = $um.Value + "/"
    $props = Join-Path (Split-Path $PSScriptRoot -Parent) "local.properties"
    $lines = @()
    if (Test-Path $props) { $lines = Get-Content $props | Where-Object { $_ -notmatch '^BACKEND_BASE_URL=' } }
    $lines += "BACKEND_BASE_URL=$url"
    Set-Content -Path $props -Value $lines
    Write-Host "`nLive at $url" -ForegroundColor Green
    Write-Host "Saved to local.properties. Rebuild the app in Android Studio to use it."
    try {
        $health = Invoke-RestMethod "$($um.Value)/health"
        Write-Host "Health check: ok=$($health.ok)" -ForegroundColor Green
    } catch { Write-Host "Health check did not answer yet; try $($um.Value)/health in a browser in a minute." }
} else {
    Write-Host "Deployed. Copy the workers.dev address above into local.properties as BACKEND_BASE_URL=<address>/"
}
