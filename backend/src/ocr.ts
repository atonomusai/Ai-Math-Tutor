import { list, type Env } from "./env";

/**
 * Reads the text in a photo (any language, handwriting, math) with Gemini, for the "+" photo
 * button in the tool forms when the phone's own text recognition finds nothing (for example
 * Urdu, Arabic, Chinese or handwriting). Returns null when every model is busy.
 */
const PROMPT = `Transcribe all text in this image exactly as written, in its original language and script.
Keep the line breaks and the reading order. Write math in LaTeX ($...$).
Output only the transcribed text, with no comments. If there is no text, output nothing.`;

export async function ocrImage(env: Env, image: { mimeType: string; data: string }): Promise<string | null> {
  const base = (env.GEMINI_BASE_URL || "https://generativelanguage.googleapis.com").replace(/\/$/, "");
  for (const model of list(env.GEMINI_MODELS)) {
    try {
      const res = await fetch(`${base}/v1beta/models/${encodeURIComponent(model)}:generateContent`, {
        method: "POST",
        headers: { "content-type": "application/json", "x-goog-api-key": env.GEMINI_API_KEY },
        signal: AbortSignal.timeout(30_000),
        body: JSON.stringify({
          contents: [{ role: "user", parts: [{ inline_data: { mime_type: image.mimeType, data: image.data } }, { text: PROMPT }] }],
          generationConfig: { temperature: 0, maxOutputTokens: 2048 },
        }),
      });
      if (!res.ok) {
        console.warn(`ocr ${model}`, res.status, (await res.text()).slice(0, 200));
        continue;
      }
      const json: any = await res.json();
      const parts: any[] = json?.candidates?.[0]?.content?.parts ?? [];
      return parts.map((p) => (typeof p?.text === "string" ? p.text : "")).join("").trim();
    } catch (e) {
      console.warn(`ocr ${model} error`, e);
    }
  }
  return null;
}
