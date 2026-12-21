export interface ChatMessage {
  role: "user" | "assistant";
  text: string;
}

export interface ImageInput {
  mimeType: "image/jpeg" | "image/png" | "image/webp";
  /** Base64, no data: prefix. */
  data: string;
}

/** One request, already prepared, that any provider can send. */
export interface ChatInput {
  system: string;
  messages: ChatMessage[];
  image?: ImageInput;
  youtubeUrl?: string;
  temperature: number;
  maxOutputTokens: number;
  /** Browsing Chat: what to search the web for (the student's words, never the attached document). */
  searchQuery?: string;
}

/** A piece of a streamed answer. */
export interface Chunk {
  text?: string;
  finish?: string;
}

export interface Candidate {
  provider: "gemini" | "groq";
  model: string;
  /** Sends the request; resolves as soon as the response headers arrive. */
  send(signal?: AbortSignal): Promise<Response>;
  /** Turns one SSE "data:" payload into answer text. */
  parse(data: string): Chunk | null;
}

/** Reads a Server-Sent Events body and yields each "data:" payload. */
export async function* sseData(body: ReadableStream<Uint8Array>): AsyncGenerator<string> {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  let data: string[] = [];
  try {
    while (true) {
      const { value, done } = await reader.read();
      buffer += done ? decoder.decode() : decoder.decode(value, { stream: true });
      let nl: number;
      while ((nl = buffer.indexOf("\n")) >= 0) {
        const line = buffer.slice(0, nl).replace(/\r$/, "");
        buffer = buffer.slice(nl + 1);
        if (line === "") {
          if (data.length) yield data.join("\n");
          data = [];
        } else if (line.startsWith("data:")) {
          data.push(line.slice(5).replace(/^ /, ""));
        }
      }
      if (done) {
        if (buffer.startsWith("data:")) data.push(buffer.slice(5).replace(/^ /, ""));
        if (data.length) yield data.join("\n");
        return;
      }
    }
  } finally {
    reader.releaseLock();
  }
}
