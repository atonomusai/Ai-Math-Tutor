import type { Candidate, ChatInput, Chunk } from "./types";
import { isBlockedReason, SAFETY_SETTINGS } from "../safety";

/** Google Gemini API (AI Studio key), streaming with ?alt=sse. */
export function geminiCandidate(model: string, input: ChatInput, apiKey: string, baseUrl?: string): Candidate {
  const base = (baseUrl || "https://generativelanguage.googleapis.com").replace(/\/$/, "");
  const url = `${base}/v1beta/models/${encodeURIComponent(model)}:streamGenerateContent?alt=sse`;

  const contents = input.messages.map((m, i) => {
    const parts: Record<string, unknown>[] = [];
    const isLast = i === input.messages.length - 1;
    if (isLast && input.youtubeUrl) parts.push({ file_data: { file_uri: input.youtubeUrl } });
    if (isLast && input.image) parts.push({ inline_data: { mime_type: input.image.mimeType, data: input.image.data } });
    parts.push({ text: m.text || "(see attachment)" });
    return { role: m.role === "assistant" ? "model" : "user", parts };
  });

  const body = JSON.stringify({
    systemInstruction: { parts: [{ text: input.system }] },
    contents,
    safetySettings: SAFETY_SETTINGS,
    generationConfig: { temperature: input.temperature, maxOutputTokens: input.maxOutputTokens },
  });

  return {
    provider: "gemini",
    model,
    send: (signal) =>
      fetch(url, {
        method: "POST",
        headers: { "content-type": "application/json", "x-goog-api-key": apiKey },
        body,
        signal,
      }),
    parse(data: string): Chunk | null {
      let json: any;
      try {
        json = JSON.parse(data);
      } catch {
        return null;
      }
      const cand = json?.candidates?.[0];
      const parts: any[] = cand?.content?.parts ?? [];
      // Skip "thought" parts; only the answer is shown.
      const text = parts.filter((p) => typeof p?.text === "string" && !p.thought).map((p) => p.text).join("");
      const raw: string | undefined = cand?.finishReason;
      // Any safety reason (sexual content, nudity in a photo, ...) is reported as "SAFETY".
      if (json?.promptFeedback?.blockReason) return { finish: "SAFETY" };
      const finish = isBlockedReason(raw) ? "SAFETY" : raw;
      return { text: text || undefined, finish };
    },
  };
}
