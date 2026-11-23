# AI Tutor & Math Helper: backend

Cloudflare Worker (TypeScript, Hono) + D1 database. It keeps the API keys off the phone,
checks the app's silent Firebase sign-in, counts each user's questions per day, and streams
answers from Gemini, falling back to Groq when Gemini's free limit is reached.

## Endpoints

All `/v1` calls need `Authorization: Bearer <Firebase ID token>` (from Anonymous sign-in).

| Method | Path | What it does |
| --- | --- | --- |
| GET | `/health` | `{"ok":true}`, no sign-in. `/health?keys=1` also checks each API key and model name with a free lookup (no tokens used; cached 5 min) |
| GET | `/v1/config` | Features, today's limit, used today, reset time |
| POST | `/v1/chat` | Every AI feature, streamed as Server-Sent Events |
| POST | `/v1/transcribe` | Voice to text (multipart `file`, optional `language`) |
| POST | `/v1/purchase` | Google Play subscription → PRO: `{purchaseToken}`. Checked with Google Play (Android Publisher API, service account in secret `PLAY_SERVICE_ACCOUNT_JSON`, package `PLAY_PACKAGE_NAME`); active → `{pro: true, expiresAt}` and the user gets `PRO_DAILY_LIMIT`. Restoring on a new phone moves PRO to that phone |
| POST | `/v1/feedback` | Feature request or support message from Settings: `{kind: "feature"\|"support", title?, text, contact?, appVersion?}`. Stored in the D1 `feedback` table; read them with `npx wrangler d1 execute ai_tutor --remote --command "SELECT * FROM feedback ORDER BY id DESC LIMIT 50"` |

### POST /v1/chat

```json
{
  "feature": "scan_math",
  "subtask": "explain",
  "messages": [{ "role": "user", "text": "Solve this" }],
  "image": { "mimeType": "image/jpeg", "data": "<base64>" },
  "fileText": "text taken from a PDF on the phone",
  "youtubeUrl": "https://www.youtube.com/watch?v=...",
  "targetLanguage": "French",
  "appLanguage": "English",
  "options": { "tone": "formal", "length": "short" }
}
```

Only `feature` and `messages` are always needed. `image` for the 3 Scan features,
`youtubeUrl` for YouTube Summary, `fileText` for Chat with a file.

Answer stream, one JSON object per `data:` line:

```
{"type":"meta","provider":"gemini","model":"gemini-3.1-flash-lite","used":3,"limit":15}
{"type":"sources","items":[{"title":"...","url":"..."}]}      Browsing Chat only
{"type":"delta","text":"Step 1: ..."}                          many
{"type":"done","finish":"STOP"}
{"type":"error","code":"busy","message":"..."}                instead of done
```

Before streaming: `400 bad_request`, `401 unauthorized`, `429 limit_reached` (with `resetAt`).
A question that gets no answer (`busy`, `blocked`, `empty`) is not counted.

### Features

Ids match `Feature.kt` in the app. Sub-tasks:

| Feature | Sub-tasks |
| --- | --- |
| `scan_math`, `scan_general`, `scan_translate` | photo required; translate uses `targetLanguage` |
| `browsing_chat` | searches the web (Tavily) first |
| `listen_text` | on the phone (text-to-speech), not the backend |
| `youtube_summary` | Gemini only |
| `santa_ai`, `ai_tutor` | chat |
| `file_upload` | `fileText` required |
| `learning_assistant` | `ask`, `explain`, `trivia` |
| `content_generator` | `essay`, `poem`, `blog`, `story`, `email`, `social_post` |
| `language` | `translate`, `grammar` |
| `essay_helper` | `enhance`, `paraphrase`, `outline` |
| `summarizer` | `text`, `book`, `keywords` |
| `code_enhancer` | `analyze`, `check`, `optimize` |

Prompts live in `src/features.ts`; edit and redeploy, no app update needed.

## Settings (wrangler.toml `[vars]`)

| Setting | Default | Meaning |
| --- | --- | --- |
| `GEMINI_MODELS` | `gemini-3.1-flash-lite,gemini-3.5-flash-lite` | Tried in order |
| `GROQ_MODELS` | `openai/gpt-oss-120b,openai/gpt-oss-20b` | Backup for text features |
| `GROQ_VISION_MODEL` | empty | Backup for photo features (empty = Gemini only) |
| `FREE_DAILY_LIMIT` | 15 | Questions per user per UTC day |
| `PRO_DAILY_LIMIT` | 300 | For users in the `entitlements` table |
| `VOICE_DAILY_LIMIT` | 30 | Voice transcriptions per user per day |
| `MAX_OUTPUT_TOKENS` | 4096 | Longest answer |
| `MAX_INPUT_CHARS` | 60000 | Longest question + file text |

Going paid later = turn on billing for the same Gemini key. Nothing here changes.

## Deploy (Windows, one command)

Needs Node.js 20+, a Cloudflare account, the Gemini/Groq/Tavily keys and the Firebase project id.
In PowerShell, from this folder:

```powershell
powershell -ExecutionPolicy Bypass -File .\deploy.ps1
```

It signs in to Cloudflare, creates or reuses the `ai_tutor` database, writes its id and the
Firebase project id into `wrangler.toml`, creates the tables, asks for the three keys (saved as
Cloudflare secrets), deploys, writes `BACKEND_BASE_URL` into `../local.properties` and checks
`/health`. Run it again any time to redeploy.

## Deploy (once)

Needs Node 20+ and the Cloudflare account from the setup doc.

```bash
cd backend
npm install
npx wrangler login
npx wrangler d1 create ai_tutor          # paste the printed database_id into wrangler.toml
npm run db:migrate                       # creates the tables
npx wrangler secret put GEMINI_API_KEY
npx wrangler secret put GROQ_API_KEY
npx wrangler secret put TAVILY_API_KEY
# set FIREBASE_PROJECT_ID in wrangler.toml, then:
npm run deploy                           # prints https://ai-tutor.<subdomain>.workers.dev
```

Put that address in the app's `local.properties`: `BACKEND_BASE_URL=https://ai-tutor.<subdomain>.workers.dev/`

## Run on your PC

```bash
cp .dev.vars.example .dev.vars           # add your keys; AUTH_DISABLED=true skips sign-in
npm run db:migrate:local
npm run dev                              # http://localhost:8787 (emulator: http://10.0.2.2:8787)
```

```bash
curl -N http://localhost:8787/v1/chat -H "content-type: application/json" \
  -d '{"feature":"ai_tutor","messages":[{"role":"user","text":"Explain photosynthesis"}]}'
```

## Test

`npm test` starts the Worker locally against fake Gemini/Groq/Tavily servers and checks
sign-in, all feature rules, Gemini-to-Groq fallback, daily limits and voice (40 checks).
No keys or internet needed.

## Watching the free tier

```bash
npx wrangler d1 execute ai_tutor --remote --command \
  "SELECT * FROM provider_daily ORDER BY day DESC LIMIT 20"
```

Many `failures` on Gemini = its free daily limit is being reached: time to turn on billing.
