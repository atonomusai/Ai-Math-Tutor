import { healthReport } from "./health";
import { Hono } from "hono";
import { AuthError, deviceIdFromRequest, userIdFromRequest } from "./auth";
import { BadRequest, prepare, streamAnswer } from "./chat";
import { int, type Env } from "./env";
import { publicFeatureList } from "./features";
import { transcribe } from "./providers/groq";
import { allowanceKeys, dailyLimit, giveBackAll, resetAt, takeAll, usedAny } from "./usage";
import { ADULT_BLOCKED, ocrImage } from "./ocr";
import { searchKeywords } from "./keywords";
import { ADULT_MESSAGE } from "./safety";
import { PurchaseError, saveEntitlement, verifySubscription } from "./purchase";
import { GUIDELINES_HTML, PRIVACY_HTML, TERMS_HTML } from "./legal";

/**
 * AI Tutor & Math Helper backend (Cloudflare Worker).
 *   GET  /health          no sign-in (?keys=1 also checks the API keys and model names)
 *   GET  /privacy, /terms, /guidelines   the app's policy pages (no sign-in)
 *   GET  /v1/config       features, today's limit and usage
 *   POST /v1/chat         every AI feature, streamed (text/event-stream)
 *   POST /v1/transcribe   voice to text (multipart "file")
 *   POST /v1/ocr          text in a photo, any language or handwriting ({image:{mimeType,data}})
 *   POST /v1/keywords     search words for a book question (query rewriting, File Upload)
 *   POST /v1/feedback     feature request or support message from Settings
 *   POST /v1/purchase     Google Play subscription token -> PRO ({purchaseToken})
 * Every /v1 call needs "Authorization: Bearer <Firebase ID token>".
 */
type Vars = { userId: string; deviceId: string | null };
const app = new Hono<{ Bindings: Env; Variables: Vars }>();

app.onError((err, c) => {
  if (err instanceof AuthError) return c.json({ error: "unauthorized" }, 401);
  if (err instanceof BadRequest) return c.json({ error: "bad_request", message: err.message }, 400);
  console.error(err);
  return c.json({ error: "server" }, 500);
});

app.get("/health", async (c) => c.json(await healthReport(c.env, c.req.query("keys") === "1")));

// Privacy Policy, Terms of Use and Community Guidelines (linked from the app and the Play listing).
app.get("/privacy", (c) => c.html(PRIVACY_HTML));
app.get("/terms", (c) => c.html(TERMS_HTML));
app.get("/guidelines", (c) => c.html(GUIDELINES_HTML));

app.use("/v1/*", async (c, next) => {
  c.set("userId", await userIdFromRequest(c.req.raw, c.env));
  c.set("deviceId", deviceIdFromRequest(c.req.raw));
  await next();
});

app.get("/v1/config", async (c) => {
  const userId = c.get("userId");
  const { limit, pro } = await dailyLimit(c.env, userId);
  const usedToday = await usedAny(c.env, allowanceKeys("", userId, c.get("deviceId"), pro));
  return c.json({
    pro,
    dailyLimit: limit,
    usedToday,
    limitReached: usedToday >= limit,
    resetAt: resetAt(),
    features: publicFeatureList(),
  });
});

app.post("/v1/chat", async (c) => {
  const userId = c.get("userId");
  const body = await c.req.json().catch(() => {
    throw new BadRequest("body must be JSON");
  });
  const { feature, input } = prepare(body, c.env); // checks before using any allowance

  const { limit, pro } = await dailyLimit(c.env, userId);
  const keys = allowanceKeys("", userId, c.get("deviceId"), pro);
  const count = await takeAll(c.env, keys, limit);
  if (count === null) {
    return c.json({ error: "limit_reached", dailyLimit: limit, resetAt: resetAt() }, 429);
  }
  return streamAnswer(c.env, c.executionCtx as ExecutionContext, feature, input, keys, { used: count, limit });
});

app.post("/v1/transcribe", async (c) => {
  const userId = c.get("userId");
  const form = await c.req.formData().catch(() => {
    throw new BadRequest("send multipart/form-data with a 'file'");
  });
  const file = form.get("file");
  if (!(file instanceof File)) throw new BadRequest("'file' is required");
  if (file.size > 10 * 1024 * 1024) throw new BadRequest("audio must be under 10 MB");

  const keys = allowanceKeys("stt:", userId, c.get("deviceId"), false);
  if ((await takeAll(c.env, keys, int(c.env.VOICE_DAILY_LIMIT, 30))) === null) {
    return c.json({ error: "limit_reached", resetAt: resetAt() }, 429);
  }
  const language = form.get("language");
  const res = await transcribe(
    file,
    c.env.GROQ_STT_MODEL,
    c.env.GROQ_API_KEY,
    c.env.GROQ_BASE_URL,
    typeof language === "string" ? language : undefined,
  );
  if (!res.ok) {
    console.warn("transcribe", res.status, (await res.text()).slice(0, 300));
    return c.json({ error: "busy" }, 503);
  }
  const json: any = await res.json();
  return c.json({ text: String(json?.text ?? "").trim() });
});

app.post("/v1/ocr", async (c) => {
  const userId = c.get("userId");
  const body: any = await c.req.json().catch(() => {
    throw new BadRequest("body must be JSON");
  });
  const image = body?.image;
  const okType = ["image/jpeg", "image/png", "image/webp"].includes(image?.mimeType);
  if (!okType || typeof image?.data !== "string" || !image.data || image.data.length > 2_000_000) {
    throw new BadRequest("image must be a JPEG, PNG or WebP under 1.5 MB, base64");
  }
  const keys = allowanceKeys("ocr:", userId, c.get("deviceId"), false);
  if ((await takeAll(c.env, keys, int(c.env.OCR_DAILY_LIMIT, 30))) === null) {
    return c.json({ error: "limit_reached", resetAt: resetAt() }, 429);
  }
  const text = await ocrImage(c.env, { mimeType: image.mimeType, data: image.data });
  if (text === ADULT_BLOCKED) {
    return c.json({ error: "adult_content", message: ADULT_MESSAGE }, 422);
  }
  if (text === null) {
    await giveBackAll(c.env, keys);
    return c.json({ error: "busy" }, 503);
  }
  return c.json({ text });
});

app.post("/v1/keywords", async (c) => {
  const userId = c.get("userId");
  const body: any = await c.req.json().catch(() => {
    throw new BadRequest("body must be JSON");
  });
  const question = typeof body?.question === "string" ? body.question.trim() : "";
  if (!question) throw new BadRequest("question is required");
  // Part of a File Upload question (which already counted); this cap only stops abuse.
  const keys = allowanceKeys("kw:", userId, c.get("deviceId"), false);
  if ((await takeAll(c.env, keys, int(c.env.KEYWORDS_DAILY_LIMIT, 300))) === null) {
    return c.json({ error: "limit_reached", resetAt: resetAt() }, 429);
  }
  const keywords = await searchKeywords(c.env, { question, context: typeof body?.context === "string" ? body.context : "" });
  if (keywords === null) {
    await giveBackAll(c.env, keys);
    return c.json({ error: "busy" }, 503);
  }
  return c.json({ keywords });
});

app.post("/v1/feedback", async (c) => {
  const userId = c.get("userId");
  const body: any = await c.req.json().catch(() => {
    throw new BadRequest("body must be JSON");
  });
  const kind = body?.kind;
  if (kind !== "feature" && kind !== "support") throw new BadRequest("kind must be 'feature' or 'support'");
  const text = typeof body.text === "string" ? body.text.trim() : "";
  if (!text || text.length > 3000) throw new BadRequest("text is required (max 3000 characters)");
  const short = (v: unknown, max: number) => (typeof v === "string" && v.trim() ? v.trim().slice(0, max) : null);

  // A few messages a day per user is plenty; this stops spam.
  if ((await takeAll(c.env, allowanceKeys("fb:", userId, c.get("deviceId"), false), int(c.env.FEEDBACK_DAILY_LIMIT, 10))) === null) {
    return c.json({ error: "limit_reached", resetAt: resetAt() }, 429);
  }
  await c.env.DB.prepare(
    "INSERT INTO feedback (user_id, kind, title, body, contact, app_version) VALUES (?, ?, ?, ?, ?, ?)",
  )
    .bind(userId, kind, short(body.title, 200), text, short(body.contact, 200), short(body.appVersion, 40))
    .run();
  return c.json({ ok: true });
});

app.post("/v1/purchase", async (c) => {
  const userId = c.get("userId");
  const body: any = await c.req.json().catch(() => {
    throw new BadRequest("body must be JSON");
  });
  const purchaseToken = typeof body?.purchaseToken === "string" ? body.purchaseToken.trim() : "";
  if (!purchaseToken || purchaseToken.length > 1000) throw new BadRequest("purchaseToken is required");
  try {
    const v = await verifySubscription(c.env, purchaseToken);
    if (!v.active) return c.json({ pro: false, error: "expired", expiresAt: v.expiresAt || null }, 200);
    await saveEntitlement(c.env, userId, purchaseToken, v);
    return c.json({ pro: true, expiresAt: v.expiresAt, productId: v.productId });
  } catch (e) {
    if (!(e instanceof PurchaseError)) throw e;
    console.error("purchase check:", e.code, e.message);
    if (e.code === "invalid") return c.json({ pro: false, error: "invalid" }, 400);
    return c.json({ pro: false, error: e.code === "not_configured" ? "not_configured" : "busy" }, 503);
  }
});

app.notFound((c) => c.json({ error: "not_found" }, 404));

export default app;
