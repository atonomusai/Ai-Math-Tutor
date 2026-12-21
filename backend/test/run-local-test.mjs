// End-to-end test: runs the real Worker with `wrangler dev` (local D1) against the fake
// providers in mock-server.mjs, signs in with locally made Firebase-style tokens, and
// checks every endpoint. No real keys or internet needed.  Run: npm test
import { spawn, execSync } from "node:child_process";
import { generateKeyPair, exportJWK, SignJWT } from "jose";
import { startMock } from "./mock-server.mjs";

const MOCK_PORT = 8790;
const WORKER_PORT = 8788;
const PROJECT = "test-project";
const BASE = `http://127.0.0.1:${WORKER_PORT}`;
const MOCK = `http://127.0.0.1:${MOCK_PORT}`;

let passed = 0;
const failures = [];
const check = (name, ok, info = "") => {
  if (ok) passed++;
  else failures.push(`${name} ${info}`);
  console.log(`${ok ? "PASS" : "FAIL"}  ${name}${ok ? "" : "  " + info}`);
};

// Firebase-like signing key and tokens
const { publicKey, privateKey } = await generateKeyPair("RS256");
const jwk = { ...(await exportJWK(publicKey)), kid: "k1", alg: "RS256", use: "sig" };
const token = (sub, opts = {}) =>
  new SignJWT({})
    .setProtectedHeader({ alg: "RS256", kid: "k1" })
    .setIssuer(opts.iss ?? `https://securetoken.google.com/${PROJECT}`)
    .setAudience(PROJECT)
    .setSubject(sub)
    .setIssuedAt()
    .setExpirationTime(opts.exp ?? "1h")
    .sign(privateKey);

const { server, seen } = await startMock(MOCK_PORT, jwk);

// Fake Google Play service account (its key only has to sign; the mock accepts any assertion)
const { privateKey: playKey } = await generateKeyPair("RS256", { extractable: true });
const { exportPKCS8 } = await import("jose");
const playAccount = JSON.stringify({ client_email: "play@test.iam.gserviceaccount.com", private_key: await exportPKCS8(playKey) });

// Fresh local database
execSync("rm -rf .wrangler/state && npx wrangler d1 migrations apply ai_tutor --local", { stdio: "ignore" });

const vars = {
  GEMINI_API_KEY: "test-gemini",
  GROQ_API_KEY: "test-groq",
  TAVILY_API_KEY: "test-tavily",
  FIREBASE_PROJECT_ID: PROJECT,
  FIREBASE_JWKS_URL: `${MOCK}/jwks`,
  GEMINI_BASE_URL: MOCK,
  GROQ_BASE_URL: MOCK,
  TAVILY_BASE_URL: MOCK,
  GEMINI_MODELS: "gemini-busy,gemini-ok",
  FREE_DAILY_LIMIT: "5",
  PLAY_SERVICE_ACCOUNT_JSON: playAccount,
  PLAY_PACKAGE_NAME: "com.test.app",
  GOOGLE_OAUTH_URL: `${MOCK}/token`,
  ANDROID_PUBLISHER_BASE_URL: MOCK,
};
const args = ["wrangler", "dev", "--port", String(WORKER_PORT), "--ip", "127.0.0.1", "--show-interactive-dev-session=false"];
for (const [k, v] of Object.entries(vars)) args.push("--var", `${k}:${v}`);
const worker = spawn("npx", args, { env: { ...process.env, WRANGLER_SEND_METRICS: "false" }, stdio: ["ignore", "pipe", "pipe"] });
let log = "";
worker.stdout.on("data", (d) => (log += d));
worker.stderr.on("data", (d) => (log += d));

const stop = (code) => {
  worker.kill("SIGTERM");
  server.close();
  process.exit(code);
};

// Wait for the Worker
for (let i = 0; ; i++) {
  try {
    if ((await fetch(`${BASE}/health`)).ok) break;
  } catch {}
  if (i > 120) {
    console.log(log);
    console.log("Worker did not start");
    stop(1);
  }
  await new Promise((r) => setTimeout(r, 500));
}

/** Calls /v1/chat and collects the SSE events. */
async function chat(tok, body, device) {
  const headers = { "content-type": "application/json", authorization: `Bearer ${tok}` };
  if (device) headers["x-device-id"] = device;
  const res = await fetch(`${BASE}/v1/chat`, {
    method: "POST",
    headers,
    body: JSON.stringify(body),
  });
  if (!res.headers.get("content-type")?.includes("event-stream")) return { status: res.status, json: await res.json() };
  const text = await res.text();
  const events = text.split("\n\n").filter(Boolean).map((b) => JSON.parse(b.replace(/^data: /, "")));
  const answer = events.filter((e) => e.type === "delta").map((e) => e.text).join("");
  return { status: res.status, events, answer, last: events.at(-1), meta: events.find((e) => e.type === "meta") };
}
const ask = (text) => [{ role: "user", text }];
const IMG = { mimeType: "image/jpeg", data: Buffer.from("fake-jpeg").toString("base64") };

try {
  const alice = await token("alice");

  check("health", (await (await fetch(`${BASE}/health`)).json()).ok === true);
  const keys = await (await fetch(`${BASE}/health?keys=1`)).json();
  check("health?keys=1 reports keys and models", keys.tavily === "ok" && Object.values(keys.groq).every((v) => v === "ok") && Object.keys(keys.gemini).length > 0, JSON.stringify(keys));

  check("no token -> 401", (await fetch(`${BASE}/v1/config`)).status === 401);
  const wrongIss = await token("eve", { iss: "https://securetoken.google.com/other" });
  check("token for another project -> 401", (await fetch(`${BASE}/v1/config`, { headers: { authorization: `Bearer ${wrongIss}` } })).status === 401);

  const cfg = await (await fetch(`${BASE}/v1/config`, { headers: { authorization: `Bearer ${alice}` } })).json();
  check("config lists 15 features", cfg.features?.length === 15, JSON.stringify(cfg).slice(0, 200));
  check("config daily limit 5, used 0", cfg.dailyLimit === 5 && cfg.usedToday === 0);
  check("listen_text is on-device", cfg.features.find((f) => f.id === "listen_text")?.onDevice === true);

  let r = await chat(alice, { feature: "ai_tutor", messages: ask("What is 2+2?") });
  check("ai_tutor streams an answer", r.last?.type === "done" && r.answer.startsWith("Hello from gemini-ok"), JSON.stringify(r).slice(0, 300));
  check("busy Gemini model skipped, next one used", r.meta?.model === "gemini-ok" && r.meta.used === 1 && r.meta.limit === 5);
  check("thought text not shown", !r.answer.includes("thinking"));
  const gem = seen.filter((s) => s.path.includes("gemini-ok")).at(-1);
  check("system prompt has the tutor rules", gem.body.systemInstruction.parts[0].text.includes("personal tutor"));
  check("Gemini key sent in header", gem.headers["x-goog-api-key"] === "test-gemini");

  r = await chat(alice, { feature: "scan_math", messages: ask("") });
  check("scan_math without photo -> 400", r.status === 400 && r.json.error === "bad_request");

  r = await chat(alice, { feature: "scan_math", messages: ask(""), image: IMG });
  check("scan_math sends the photo", r.answer.includes("image=true"), r.answer);

  r = await chat(alice, { feature: "browsing_chat", messages: ask("latest news?") });
  const src = r.events?.find((e) => e.type === "sources");
  check("browsing_chat returns sources", src?.items?.length === 2 && src.items[0].url === "https://example.com/1");
  const sent = seen.filter((s) => s.path.includes("gemini-ok")).at(-1).body.contents.at(-1).parts.at(-1).text;
  check("web results given to the AI", sent.includes("Fresh fact number one") && sent.includes("Question: latest news?"));
  const searchesBefore = seen.filter((x) => x.path === "/search").length;
  r = await chat(alice, { feature: "browsing_chat", messages: ask("Hy") });
  check("browsing_chat greeting skips web search", seen.filter((x) => x.path === "/search").length === searchesBefore && !r.events?.some((e) => e.type === "sources"));

  const bob = await token("bob");
  r = await chat(bob, { feature: "youtube_summary", messages: ask("Summarize"), youtubeUrl: "https://www.youtube.com/watch?v=dQw4w9WgXcQ" });
  check("youtube_summary sends the video link", r.answer.includes("video=true"), r.answer);
  r = await chat(bob, { feature: "youtube_summary", messages: ask("Summarize"), youtubeUrl: "https://youtu.be/dQw4w9WgXcQ?si=abc123" });
  const ytSent = JSON.stringify(seen.filter((x) => x.path.includes(":streamGenerateContent")).at(-1).body);
  check("short YouTube link sent in standard form", ytSent.includes("https://www.youtube.com/watch?v=dQw4w9WgXcQ") && !ytSent.includes("si=abc"));
  r = await chat(bob, { feature: "youtube_summary", messages: ask("Summarize"), youtubeUrl: "https://evil.example/watch?v=1" });
  check("non-YouTube link -> 400", r.status === 400);

  r = await chat(bob, { feature: "file_upload", messages: ask("Summarize this"), fileText: "Photosynthesis makes sugar." });
  const fileSent = seen.filter((s) => s.path.includes("gemini-ok")).at(-1).body.contents[0].parts.at(-1).text;
  check("file_upload puts the file text first", fileSent.includes("Photosynthesis makes sugar.") && r.last?.type === "done");

  // Policy pages for the app's links and the Play listing
  for (const path of ["/privacy", "/terms", "/guidelines"]) {
    const page = await fetch(`${BASE}${path}`);
    const html = await page.text();
    check(`${path} page served`, page.status === 200 && (page.headers.get("content-type") ?? "").includes("text/html") && html.includes("AI Tutor"));
  }

  const nora = await token("nora");
  const searchCount = seen.filter((x) => x.path === "/search").length;
  r = await chat(nora, { feature: "browsing_chat", messages: ask("modify it"), fileText: "SECRET CV TEXT phone 0300" });
  const query = seen.filter((x) => x.path === "/search").at(-1)?.body?.query;
  check("browsing with a file searches the question, not the document", seen.filter((x) => x.path === "/search").length === searchCount + 1 && query === "modify it", query);
  const withDoc = seen.filter((s) => s.path.includes("gemini-ok")).at(-1).body.contents.at(-1).parts.at(-1).text;
  check("browsing with a file gives the document to the AI", withDoc.includes("SECRET CV TEXT") && withDoc.includes("modify it"));

  r = await chat(nora, { feature: "learning_assistant", subtask: "trivia", messages: ask("water cycle") });
  const triviaSys = seen.filter((s) => s.path.includes("gemini-ok")).at(-1).body.systemInstruction.parts[0].text;
  check("trivia asks for the tappable quiz format", triviaSys.includes("Q1.") && triviaSys.includes("✓"));
  check("math rule: plain Unicode, no LaTeX", triviaSys.includes("never LaTeX") && !triviaSys.includes("Write all math in LaTeX"));

  r = await chat(nora, { feature: "language", subtask: "grammar", messages: ask("he go school"), options: { text_language: "Spanish" }, appLanguage: "Urdu" });
  const gSys = seen.filter((s) => s.path.includes("gemini-ok")).at(-1).body.systemInstruction.parts[0].text;
  check("grammar check never translates, no app-language reply rule", gSys.includes("Never translate") && gSys.includes("text language: Spanish") && !gSys.includes("Reply in Urdu"));

  const otto = await token("otto");
  r = await chat(otto, { feature: "ai_tutor", messages: ask("SHORTREPLY please") });
  const ottoCfg = await (await fetch(`${BASE}/v1/config`, { headers: { authorization: `Bearer ${otto}` } })).json();
  check("cut-off reply -> error, question not counted", r.last?.type === "error" && r.last.code === "empty" && ottoCfg.usedToday === 0, JSON.stringify({ last: r.last, used: ottoCfg.usedToday }));

  r = await chat(bob, { feature: "content_generator", subtask: "poem", messages: ask("rain"), options: { tone: "happy" }, appLanguage: "Urdu" });
  const sys = seen.filter((s) => s.path.includes("gemini-ok")).at(-1).body.systemInstruction.parts[0].text;
  check("sub-task, options and app language in prompt", sys.includes("Write a poem") && sys.includes("tone: happy") && sys.includes("Reply in Urdu"));

  const carol = await token("carol");
  r = await chat(carol, { feature: "ai_tutor", messages: ask("ALLBUSY question") });
  check("Gemini limit reached -> Groq answers", r.meta?.provider === "groq" && r.answer === "Groq openai/gpt-oss-120b here." && r.last?.type === "done", JSON.stringify(r.events));
  check("Groq reasoning not shown", !r.answer.includes("hmm"));

  r = await chat(carol, { feature: "scan_math", messages: ask("ALLBUSY"), image: IMG });
  check("photo + Gemini busy, no Groq vision model -> busy", r.last?.type === "error" && r.last.code === "busy");

  const dave = await token("dave");
  r = await chat(dave, { feature: "ai_tutor", messages: ask("NOBODY can answer") });
  check("everyone busy -> error busy", r.last?.type === "error" && r.last.code === "busy");
  await new Promise((res) => setTimeout(res, 300));
  const daveCfg = await (await fetch(`${BASE}/v1/config`, { headers: { authorization: `Bearer ${dave}` } })).json();
  check("failed question not counted", daveCfg.usedToday === 0, JSON.stringify(daveCfg.usedToday));

  const erin = await token("erin");
  const statuses = [];
  for (let i = 0; i < 6; i++) statuses.push((await chat(erin, { feature: "summarizer", messages: ask("text " + i) })).status);
  check("daily limit: 5 answers then 429", statuses.slice(0, 5).every((s) => s === 200) && statuses[5] === 429, statuses.join(","));
  r = await chat(erin, { feature: "summarizer", messages: ask("again") });
  check("limit response has reset time", r.json?.error === "limit_reached" && typeof r.json.resetAt === "string");

  // Same phone, app deleted and installed again (new Firebase uid): no new free questions.
  const PHONE = "a".repeat(64);
  const cfgOf = async (tok, device) =>
    (await fetch(`${BASE}/v1/config`, { headers: { authorization: `Bearer ${tok}`, ...(device ? { "x-device-id": device } : {}) } })).json();
  const henry = await token("henry");
  for (let i = 0; i < 5; i++) await chat(henry, { feature: "ai_tutor", messages: ask("q" + i) }, PHONE);
  const henry2 = await token("henry-after-reinstall");
  r = await chat(henry2, { feature: "ai_tutor", messages: ask("one more") }, PHONE);
  check("reinstall on the same phone -> still 429", r.status === 429 && r.json?.error === "limit_reached", JSON.stringify(r.json));
  const h2cfg = await cfgOf(henry2, PHONE);
  check("config shows the limit on app open after reinstall", h2cfg.usedToday === 5 && h2cfg.limitReached === true, JSON.stringify(h2cfg).slice(0, 120));
  r = await chat(henry, { feature: "ai_tutor", messages: ask("fake phone id") }, "b".repeat(64));
  check("same uid with a made-up phone id -> still 429", r.status === 429);
  const ivy = await token("ivy");
  r = await chat(ivy, { feature: "ai_tutor", messages: ask("hello") }, "c".repeat(64));
  check("another phone is not affected", r.status === 200 && r.last?.type === "done");
  check("bad phone id header is ignored", (await cfgOf(ivy, "not-a-hash")).usedToday === 1);

  // Adult content is refused in every feature and still counts.
  const jack = await token("jack");
  r = await chat(jack, { feature: "scan_general", messages: ask("ADULT photo"), image: IMG }, "d".repeat(64));
  check("adult photo -> adult_content message", r.last?.type === "error" && r.last.code === "adult_content" && r.last.message.includes("adult content is not allowed"), JSON.stringify(r.last));
  r = await chat(jack, { feature: "ai_tutor", messages: ask("ADULT question") }, "d".repeat(64));
  check("adult text -> adult_content message", r.last?.code === "adult_content");
  await new Promise((res) => setTimeout(res, 300));
  check("blocked questions still count", (await cfgOf(jack, "d".repeat(64))).usedToday === 2);
  const gemCall = seen.filter((x) => x.path.includes("streamGenerateContent")).at(-1);
  check("Gemini gets strict safety settings", gemCall.body.safetySettings?.some((s) => s.category === "HARM_CATEGORY_SEXUALLY_EXPLICIT" && s.threshold === "BLOCK_LOW_AND_ABOVE"));
  check("no-adult rule in every prompt", gemCall.body.systemInstruction.parts[0].text.includes("adult content is not allowed"));
  const ocrAdult = await fetch(`${BASE}/v1/ocr`, {
    method: "POST",
    headers: { authorization: `Bearer ${jack}`, "content-type": "application/json" },
    body: JSON.stringify({ image: { mimeType: "image/jpeg", data: Buffer.from("ADULT").toString("base64") } }),
  });
  check("adult photo in a form -> 422 adult_content", ocrAdult.status === 422 && (await ocrAdult.json()).error === "adult_content");

  // Query rewriting for File Upload
  const kw = await fetch(`${BASE}/v1/keywords`, {
    method: "POST",
    headers: { authorization: `Bearer ${alice}`, "content-type": "application/json" },
    body: JSON.stringify({ question: "how do plants make food", context: "Biology.pdf - Chapter 3: Plants" }),
  });
  const kwJson = await kw.json();
  check("keywords for a book question", kw.status === 200 && kwJson.keywords.includes("photosynthesis") && kwJson.keywords.length === 3, JSON.stringify(kwJson));
  const kwSent = seen.filter((x) => x.path.includes(":generateContent")).at(-1);
  check("keywords call: question and document context, JSON reply", kwSent.raw.includes("how do plants make food") && kwSent.raw.includes("Chapter 3: Plants") && kwSent.body.generationConfig.responseMimeType === "application/json");
  const kwBad = await fetch(`${BASE}/v1/keywords`, { method: "POST", headers: { authorization: `Bearer ${alice}`, "content-type": "application/json" }, body: "{}" });
  check("keywords without question -> 400", kwBad.status === 400);

  check("unknown feature -> 400", (await chat(alice, { feature: "nope", messages: ask("x") })).status === 400);
  check("listen_text via backend -> 400", (await chat(alice, { feature: "listen_text", messages: ask("x") })).status === 400);
  check("last message must be user -> 400", (await chat(alice, { feature: "ai_tutor", messages: [{ role: "assistant", text: "hi" }] })).status === 400);

  const form = new FormData();
  form.append("file", new Blob([Buffer.from("fake audio")], { type: "audio/m4a" }), "voice.m4a");
  const tr = await fetch(`${BASE}/v1/transcribe`, { method: "POST", headers: { authorization: `Bearer ${alice}` }, body: form });
  const trJson = await tr.json();
  check("transcribe returns text", tr.status === 200 && trJson.text === "hello world", JSON.stringify(trJson));

  const ocr = await fetch(`${BASE}/v1/ocr`, {
    method: "POST",
    headers: { authorization: `Bearer ${alice}`, "content-type": "application/json" },
    body: JSON.stringify({ image: { mimeType: "image/jpeg", data: "aGVsbG8=" } }),
  });
  check("ocr reads any language (busy model skipped)", ocr.status === 200 && (await ocr.json()).text === "سلام دنیا");
  const ocrBad = await fetch(`${BASE}/v1/ocr`, {
    method: "POST",
    headers: { authorization: `Bearer ${alice}`, "content-type": "application/json" },
    body: JSON.stringify({ image: { mimeType: "image/gif", data: "x" } }),
  });
  check("ocr rejects other file types", ocrBad.status === 400);

  const fb = (tok, body) =>
    fetch(`${BASE}/v1/feedback`, { method: "POST", headers: { authorization: `Bearer ${tok}`, "content-type": "application/json" }, body: JSON.stringify(body) });
  check("feature request saved", (await fb(alice, { kind: "feature", title: "Dark mode", text: "Please add flashcards export" })).status === 200);
  check("support message saved", (await fb(alice, { kind: "support", text: "App is great", contact: "a@b.c" })).status === 200);
  check("feedback without text -> 400", (await fb(alice, { kind: "feature", text: " " })).status === 400);
  check("feedback wrong kind -> 400", (await fb(alice, { kind: "spam", text: "x" })).status === 400);
  const rows = execSync(`npx wrangler d1 execute ai_tutor --local --json --command "SELECT kind, title, body FROM feedback ORDER BY id"`, { encoding: "utf8" });
  check("feedback rows in D1", rows.includes("Please add flashcards export") && rows.includes("App is great"), rows.slice(0, 200));

  // Google Play subscription -> PRO
  const buy = (tok, purchaseToken) =>
    fetch(`${BASE}/v1/purchase`, { method: "POST", headers: { authorization: `Bearer ${tok}`, "content-type": "application/json" }, body: JSON.stringify({ purchaseToken }) });
  const frank = await token("frank");
  let pr = await buy(frank, "good-token");
  let prJson = await pr.json();
  check("active subscription -> pro", pr.status === 200 && prJson.pro === true && prJson.productId === "pro_weekly", JSON.stringify(prJson));
  const frankCfg = await (await fetch(`${BASE}/v1/config`, { headers: { authorization: `Bearer ${frank}` } })).json();
  check("pro user gets the PRO limit", frankCfg.pro === true && frankCfg.dailyLimit === 300, JSON.stringify(frankCfg));
  const gina = await token("gina");
  pr = await buy(gina, "good-token");
  const frankAfter = await (await fetch(`${BASE}/v1/config`, { headers: { authorization: `Bearer ${frank}` } })).json();
  const ginaCfg = await (await fetch(`${BASE}/v1/config`, { headers: { authorization: `Bearer ${gina}` } })).json();
  check("restore on a new phone moves PRO", ginaCfg.pro === true && frankAfter.pro === false, `${ginaCfg.pro} ${frankAfter.pro}`);
  prJson = await (await buy(frank, "old-token")).json();
  check("expired subscription -> not pro", prJson.pro === false && prJson.error === "expired", JSON.stringify(prJson));
  pr = await buy(frank, "made-up");
  check("unknown purchase token -> 400", pr.status === 400);
  check("purchase without token -> 400", (await buy(frank, "")).status === 400);
} catch (e) {
  failures.push(String(e?.stack || e));
  console.log(e);
}

console.log(`\n${passed} passed, ${failures.length} failed`);
if (failures.length) console.log(log.split("\n").filter((l) => /error|warn/i.test(l)).slice(-20).join("\n"));
stop(failures.length ? 1 : 0);
