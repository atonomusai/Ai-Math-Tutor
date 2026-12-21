import { list, type Env } from "./env";
import { SAFETY_SETTINGS } from "./safety";

/**
 * Query rewriting for File Upload (as ChatGPT and Perplexity do). The phone searches a book's pages
 * by keywords; when the student's words are not the book's words ("how do plants eat" vs
 * "photosynthesis"), the app asks here for the words the book would use and searches again.
 * One short call to the cheapest model (about $0.0001); the book itself is never sent.
 */
const PROMPT = `You help search a long document with a keyword index.
Given a student's question and a little about the document, return the words to search for:
the technical terms, names and synonyms the document itself would most likely use for this topic,
in the document's language, plus the question's own key words.
Return ONLY a JSON array of 6 to 12 short strings (1 to 3 words each). No other text.`;

export interface KeywordsRequest {
  question?: string;
  /** Document name and headings found on the phone (helps with language and subject). */
  context?: string;
}

export function keywordsPrompt(req: KeywordsRequest): string {
  const question = String(req.question ?? "").slice(0, 500);
  const context = String(req.context ?? "").slice(0, 2000);
  return `${PROMPT}\n\nDocument: ${context || "(unknown)"}\n\nQuestion: ${question}`;
}

/** Keywords, or null when every model is busy. */
export async function searchKeywords(env: Env, req: KeywordsRequest): Promise<string[] | null> {
  const base = (env.GEMINI_BASE_URL || "https://generativelanguage.googleapis.com").replace(/\/$/, "");
  for (const model of list(env.GEMINI_MODELS)) {
    try {
      const res = await fetch(`${base}/v1beta/models/${encodeURIComponent(model)}:generateContent`, {
        method: "POST",
        headers: { "content-type": "application/json", "x-goog-api-key": env.GEMINI_API_KEY },
        signal: AbortSignal.timeout(8_000),
        body: JSON.stringify({
          contents: [{ role: "user", parts: [{ text: keywordsPrompt(req) }] }],
          safetySettings: SAFETY_SETTINGS,
          generationConfig: { temperature: 0, maxOutputTokens: 200, responseMimeType: "application/json" },
        }),
      });
      if (!res.ok) continue;
      const json: any = await res.json();
      if (json?.promptFeedback?.blockReason) return [];
      const text = (json?.candidates?.[0]?.content?.parts ?? []).map((p: any) => (typeof p?.text === "string" ? p.text : "")).join("");
      return parseKeywords(text);
    } catch (e) {
      console.warn(`keywords ${model} error`, e);
    }
  }
  return null;
}

/** Accepts a JSON array, or falls back to a comma/line separated list. */
export function parseKeywords(text: string): string[] {
  let items: unknown[] = [];
  const m = text.match(/\[[\s\S]*\]/);
  try {
    items = m ? JSON.parse(m[0]) : [];
  } catch {
    items = text.split(/[,\n]/);
  }
  return [...new Set(items.filter((x): x is string => typeof x === "string").map((x) => x.replace(/["\[\]]/g, "").trim()).filter((x) => x.length > 0 && x.length <= 40))].slice(0, 15);
}
