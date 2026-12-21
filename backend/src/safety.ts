/**
 * No adult content anywhere in the app. Three layers, for every AI feature:
 *  1. Gemini's own safety filter, set to its strictest level for sexual content (SAFETY_SETTINGS).
 *     It checks the question, photos, YouTube videos and file text before any answer is written.
 *  2. The shared rules (features.ts BASE_RULES) tell every model, Groq included, to refuse with
 *     ADULT_MESSAGE when a message or photo is sexual or shows nudity.
 *  3. When Gemini blocks a request, the app gets an "adult_content" error with ADULT_MESSAGE,
 *     and the question still counts against the daily limit (no free retries).
 */
export const ADULT_MESSAGE =
  "Sorry, adult content is not allowed in AI Tutor. Please send a study question or a photo of your homework.";

export const SAFETY_SETTINGS = [
  { category: "HARM_CATEGORY_SEXUALLY_EXPLICIT", threshold: "BLOCK_LOW_AND_ABOVE" },
  { category: "HARM_CATEGORY_HARASSMENT", threshold: "BLOCK_MEDIUM_AND_ABOVE" },
  { category: "HARM_CATEGORY_HATE_SPEECH", threshold: "BLOCK_MEDIUM_AND_ABOVE" },
  { category: "HARM_CATEGORY_DANGEROUS_CONTENT", threshold: "BLOCK_MEDIUM_AND_ABOVE" },
];

/** Gemini finish or block reasons that mean the content was refused for safety. */
const BLOCKED = new Set(["SAFETY", "PROHIBITED_CONTENT", "IMAGE_SAFETY", "BLOCKLIST", "SPII", "IMAGE_PROHIBITED_CONTENT"]);
export const isBlockedReason = (reason: unknown): boolean => typeof reason === "string" && BLOCKED.has(reason);
