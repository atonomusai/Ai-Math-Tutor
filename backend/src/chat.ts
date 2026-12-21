import { int, list, type Env } from "./env";
import { FEATURE_BY_ID, systemPrompt, type FeatureSpec } from "./features";
import { geminiCandidate } from "./providers/gemini";
import { groqCandidate } from "./providers/groq";
import { sseData, type Candidate, type ChatInput, type ChatMessage, type ImageInput } from "./providers/types";
import { isSmallTalk, resultsAsContext, webSearch, type SearchResult } from "./search";
import { giveBackAll, recordProvider } from "./usage";
import { ADULT_MESSAGE } from "./safety";

/** Body of POST /v1/chat, sent by the app. */
export interface ChatRequest {
  feature: string;
  subtask?: string;
  /** Conversation so far, oldest first; the last one is the new question. */
  messages: ChatMessage[];
  image?: ImageInput;
  /** Text taken from a PDF or document on the phone. */
  fileText?: string;
  youtubeUrl?: string;
  targetLanguage?: string;
  /** The app's language, e.g. "English", "Urdu". */
  appLanguage?: string;
  /** Form choices such as tone or length. */
  options?: Record<string, string>;
}

export class BadRequest extends Error {}

const MAX_MESSAGES = 20;
/** Answers shorter than this are treated as cut off and not counted. */
const MIN_ANSWER_CHARS = 3;
const MAX_IMAGE_BASE64 = 2_000_000; // about 1.5 MB photo; the app sends ~200 KB
const YOUTUBE = /^https:\/\/(www\.|m\.)?(youtube\.com\/(watch\?v=|shorts\/|live\/)|youtu\.be\/)[\w-]{6,}/;

/**
 * Gemini reads YouTube links in the standard form. Short links (youtu.be), Shorts, live links and
 * extra parameters (?si=..., &t=...) are turned into https://www.youtube.com/watch?v=<id>.
 */
export function canonicalYoutube(url: string): string {
  const m = url.match(/(?:watch\?v=|shorts\/|live\/|youtu\.be\/)([\w-]{6,})/);
  return m ? `https://www.youtube.com/watch?v=${m[1]}` : url;
}

/** Checks the request and returns the feature and a provider-ready input. */
export function prepare(body: unknown, env: Env): { feature: FeatureSpec; input: ChatInput; req: ChatRequest } {
  if (!body || typeof body !== "object") throw new BadRequest("body must be JSON");
  const req = body as ChatRequest;
  const feature = FEATURE_BY_ID.get(String(req.feature));
  if (!feature) throw new BadRequest("unknown feature");
  if (feature.onDevice) throw new BadRequest("this feature runs on the phone");

  if (!Array.isArray(req.messages) || req.messages.length === 0) throw new BadRequest("messages required");
  const messages: ChatMessage[] = req.messages.slice(-MAX_MESSAGES).map((m) => {
    if (!m || (m.role !== "user" && m.role !== "assistant") || typeof m.text !== "string") {
      throw new BadRequest("each message needs role user|assistant and text");
    }
    return { role: m.role, text: m.text };
  });
  if (messages[messages.length - 1]!.role !== "user") throw new BadRequest("last message must be from the user");
  // Gemini needs the conversation to start with the user.
  while (messages.length && messages[0]!.role !== "user") messages.shift();

  if (feature.needsImage && !req.image) throw new BadRequest("this feature needs a photo");
  if (req.image) {
    const okType = ["image/jpeg", "image/png", "image/webp"].includes(req.image.mimeType);
    if (!okType || typeof req.image.data !== "string" || req.image.data.length > MAX_IMAGE_BASE64) {
      throw new BadRequest("photo must be jpeg/png/webp base64 under 1.5 MB");
    }
  }
  if (feature.needsYoutube) {
    if (!req.youtubeUrl || !YOUTUBE.test(req.youtubeUrl)) throw new BadRequest("a YouTube link is required");
  }
  if (feature.needsFileText && !req.fileText) throw new BadRequest("file text is required");

  // Search on what the student typed, before the document is put in front of it.
  const searchQuery = messages[messages.length - 1]!.text.slice(0, 300);

  // The file's text goes in front of the first question.
  if (req.fileText) {
    const first = messages[0]!;
    messages[0] = { role: "user", text: `Document text:\n"""\n${req.fileText}\n"""\n\n${first.text}` };
  }

  const maxChars = int(env.MAX_INPUT_CHARS, 60_000);
  const total = messages.reduce((n, m) => n + m.text.length, 0);
  if (total > maxChars) throw new BadRequest(`text too long (max ${maxChars} characters)`);

  const input: ChatInput = {
    system: systemPrompt(feature, req.subtask, {
      targetLanguage: req.targetLanguage?.slice(0, 40),
      appLanguage: req.appLanguage?.slice(0, 40),
      options: req.options,
    }),
    messages,
    image: req.image,
    youtubeUrl: feature.needsYoutube && req.youtubeUrl ? canonicalYoutube(req.youtubeUrl) : undefined,
    temperature: feature.temperature,
    maxOutputTokens: int(env.MAX_OUTPUT_TOKENS, 4096),
    searchQuery,
  };
  return { feature, input, req };
}

/** Gemini models first, then Groq. Photos and YouTube only go where they are supported. */
export function candidates(feature: FeatureSpec, input: ChatInput, env: Env): Candidate[] {
  const out: Candidate[] = [];
  if (env.GEMINI_API_KEY) {
    for (const m of list(env.GEMINI_MODELS)) out.push(geminiCandidate(m, input, env.GEMINI_API_KEY, env.GEMINI_BASE_URL));
  }
  if (env.GROQ_API_KEY && !feature.needsYoutube) {
    const models = input.image ? list(env.GROQ_VISION_MODEL) : list(env.GROQ_MODELS);
    for (const m of models) out.push(groqCandidate(m, input, env.GROQ_API_KEY, env.GROQ_BASE_URL));
  }
  return out;
}

const encoder = new TextEncoder();
const event = (obj: unknown) => encoder.encode(`data: ${JSON.stringify(obj)}\n\n`);

/**
 * Streams the answer to the app as Server-Sent Events:
 *   {"type":"meta","provider","model","used","limit"}
 *   {"type":"sources","items":[{"title","url"}]}     (Browsing Chat)
 *   {"type":"delta","text":"..."}                     (many)
 *   {"type":"done","finish":"STOP"}
 *   {"type":"error","code":"busy|interrupted|...","message":"..."}
 * The usage unit is given back if no provider could answer.
 */
export function streamAnswer(
  env: Env,
  ctx: ExecutionContext,
  feature: FeatureSpec,
  input: ChatInput,
  usageKeys: string[],
  usage: { used: number; limit: number },
): Response {
  const { readable, writable } = new TransformStream<Uint8Array, Uint8Array>();
  const writer = writable.getWriter();
  const write = (obj: unknown) => writer.write(event(obj)).catch(() => {});

  const run = async () => {
    const stats: Promise<unknown>[] = [];
    try {
      // Browsing Chat: search first, then give the results to the AI.
      // Greetings like "hi" skip the search: faster, and the answer stays short.
      const query = input.searchQuery ?? lastUserText(input);
      if (feature.webSearch && !isSmallTalk(query)) {
        let results: SearchResult[] = [];
        try {
          if (env.TAVILY_API_KEY) results = await webSearch(query, env.TAVILY_API_KEY, env.TAVILY_BASE_URL);
        } catch (e) {
          console.warn("search failed", e);
        }
        await write({ type: "sources", items: results.map(({ title, url }) => ({ title, url })) });
        const last = input.messages[input.messages.length - 1]!;
        input.messages[input.messages.length - 1] = {
          role: "user",
          text: `${resultsAsContext(results)}\n\nQuestion: ${last.text}`,
        };
      }

      const list = candidates(feature, input, env);
      for (const cand of list) {
        let res: Response;
        try {
          res = await cand.send();
        } catch (e) {
          console.warn(`${cand.provider}/${cand.model} network error`, e);
          stats.push(recordProvider(env, cand.provider, cand.model, false));
          continue;
        }
        if (!res.ok || !res.body) {
          const detail = await res.text().catch(() => "");
          console.warn(`${cand.provider}/${cand.model} -> ${res.status} ${detail.slice(0, 300)}`);
          stats.push(recordProvider(env, cand.provider, cand.model, false));
          continue; // 429 limit, 5xx busy, 404 unknown model: try the next one
        }

        stats.push(recordProvider(env, cand.provider, cand.model, true));
        await write({ type: "meta", provider: cand.provider, model: cand.model, ...usage });
        let finish = "STOP";
        let gotText = false;
        let length = 0;
        let start = "";
        try {
          for await (const data of sseData(res.body)) {
            const chunk = cand.parse(data);
            if (!chunk) continue;
            if (chunk.text) {
              gotText = true;
              length += chunk.text.trim().length;
              if (start.length < 10) start += chunk.text;
              await write({ type: "delta", text: chunk.text });
            }
            if (chunk.finish) finish = chunk.finish;
          }
        } catch (e) {
          console.warn("stream broke", e);
          await write({ type: "error", code: "interrupted", message: "The answer was cut off. Please try again." });
          return;
        }
        if (finish === "SAFETY") {
          // Adult or other unsafe content: tell the student, and the question still counts.
          await write({ type: "error", code: "adult_content", message: ADULT_MESSAGE });
          return;
        }
        // A cut-off reply ("It") is not an answer; a short number ("4") is.
        if ((!gotText && finish !== "STOP") || (gotText && length < MIN_ANSWER_CHARS && !/\d/.test(start))) {
          // No answer, or a cut-off one: the question is not counted.
          await write({ type: "error", code: "empty", message: "No answer came back. Please try again." });
          stats.push(giveBackAll(env, usageKeys));
          return;
        }
        await write({ type: "done", finish });
        return;
      }

      // Nobody could answer: free tier used up or services down.
      stats.push(giveBackAll(env, usageKeys));
      await write({
        type: "error",
        code: "busy",
        message: "Our AI is very busy right now. Please try again in a minute.",
      });
    } catch (e) {
      console.error("chat failed", e);
      stats.push(giveBackAll(env, usageKeys));
      await write({ type: "error", code: "server", message: "Something went wrong. Please try again." });
    } finally {
      await writer.close().catch(() => {});
      ctx.waitUntil(Promise.allSettled(stats));
    }
  };

  ctx.waitUntil(run());
  return new Response(readable, {
    headers: {
      "content-type": "text/event-stream; charset=utf-8",
      "cache-control": "no-cache, no-transform",
      "x-accel-buffering": "no",
    },
  });
}

const lastUserText = (input: ChatInput) => input.messages[input.messages.length - 1]?.text ?? "";
