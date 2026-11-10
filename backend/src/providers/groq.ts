import type { Candidate, ChatInput, Chunk } from "./types";

/** Groq (OpenAI-compatible), streaming. Used when Gemini's limit is reached. */
export function groqCandidate(model: string, input: ChatInput, apiKey: string, baseUrl?: string): Candidate {
  const base = (baseUrl || "https://api.groq.com").replace(/\/$/, "");
  const url = `${base}/openai/v1/chat/completions`;

  const messages: Record<string, unknown>[] = [{ role: "system", content: input.system }];
  input.messages.forEach((m, i) => {
    const isLast = i === input.messages.length - 1;
    if (isLast && input.image) {
      messages.push({
        role: "user",
        content: [
          { type: "text", text: m.text || "(see image)" },
          { type: "image_url", image_url: { url: `data:${input.image.mimeType};base64,${input.image.data}` } },
        ],
      });
    } else {
      messages.push({ role: m.role, content: m.text });
    }
  });

  const body = JSON.stringify({
    model,
    messages,
    stream: true,
    temperature: input.temperature,
    max_completion_tokens: input.maxOutputTokens,
  });

  return {
    provider: "groq",
    model,
    send: (signal) =>
      fetch(url, {
        method: "POST",
        headers: { "content-type": "application/json", authorization: `Bearer ${apiKey}` },
        body,
        signal,
      }),
    parse(data: string): Chunk | null {
      if (data.trim() === "[DONE]") return { finish: "STOP" };
      let json: any;
      try {
        json = JSON.parse(data);
      } catch {
        return null;
      }
      const choice = json?.choices?.[0];
      // gpt-oss also streams its reasoning in delta.reasoning; only the answer is shown.
      const text: string | undefined = choice?.delta?.content || undefined;
      const finish: string | undefined = choice?.finish_reason ?? undefined;
      return { text, finish: finish ? finish.toUpperCase() : undefined };
    },
  };
}

/** Speech to text (Whisper on Groq). */
export async function transcribe(
  audio: File,
  model: string,
  apiKey: string,
  baseUrl?: string,
  language?: string,
): Promise<Response> {
  const base = (baseUrl || "https://api.groq.com").replace(/\/$/, "");
  const form = new FormData();
  form.append("file", audio, audio.name || "audio.m4a");
  form.append("model", model);
  form.append("response_format", "json");
  if (language) form.append("language", language);
  return fetch(`${base}/openai/v1/audio/transcriptions`, {
    method: "POST",
    headers: { authorization: `Bearer ${apiKey}` },
    body: form,
  });
}
