import type { Env } from "./env";

/**
 * GET /health        -> {"ok":true}
 * GET /health?keys=1 -> also checks each API key and model name with a free lookup call
 *                       (no AI tokens used). Shows only ok / missing / rejected, never the keys.
 * Results are cached for 5 minutes so the open endpoint cannot be used to spam the providers.
 */
type Status = "ok" | "missing" | "rejected" | "unknown";
let cache: { at: number; body: unknown } | undefined;
const CACHE_MS = 5 * 60 * 1000;

const list = (v: string | undefined) => (v ?? "").split(",").map((s) => s.trim()).filter(Boolean);

async function check(url: string, headers: Record<string, string>): Promise<Status> {
  try {
    const res = await fetch(url, { headers, signal: AbortSignal.timeout(8000) });
    if (res.ok) return "ok";
    if (res.status === 401 || res.status === 403 || res.status === 400) return "rejected";
    if (res.status === 404) return "rejected";
    return "unknown";
  } catch {
    return "unknown";
  }
}

export async function healthReport(env: Env, withKeys: boolean): Promise<unknown> {
  if (!withKeys) return { ok: true };
  if (cache && Date.now() - cache.at < CACHE_MS) return cache.body;

  const gemini = (env.GEMINI_BASE_URL || "https://generativelanguage.googleapis.com").replace(/\/$/, "");
  const groq = (env.GROQ_BASE_URL || "https://api.groq.com").replace(/\/$/, "");
  const tavily = (env.TAVILY_BASE_URL || "https://api.tavily.com").replace(/\/$/, "");

  const geminiModels: Record<string, Status> = {};
  for (const m of list(env.GEMINI_MODELS)) {
    geminiModels[m] = env.GEMINI_API_KEY
      ? await check(`${gemini}/v1beta/models/${encodeURIComponent(m)}`, { "x-goog-api-key": env.GEMINI_API_KEY })
      : "missing";
  }
  const groqModels: Record<string, Status> = {};
  for (const m of list(env.GROQ_MODELS)) {
    groqModels[m] = env.GROQ_API_KEY
      ? await check(`${groq}/openai/v1/models/${encodeURIComponent(m)}`, { authorization: `Bearer ${env.GROQ_API_KEY}` })
      : "missing";
  }
  const tavilyKey: Status = env.TAVILY_API_KEY
    ? await check(`${tavily}/usage`, { authorization: `Bearer ${env.TAVILY_API_KEY}` })
    : "missing";

  const body = {
    ok: true,
    firebaseProjectId: env.FIREBASE_PROJECT_ID && !env.FIREBASE_PROJECT_ID.startsWith("REPLACE") ? env.FIREBASE_PROJECT_ID : "missing",
    gemini: geminiModels,
    groq: groqModels,
    tavily: tavilyKey,
  };
  cache = { at: Date.now(), body };
  return body;
}
