/** Bindings and settings from wrangler.toml [vars] and secrets. */
export interface Env {
  DB: D1Database;

  // Secrets
  GEMINI_API_KEY: string;
  GROQ_API_KEY: string;
  TAVILY_API_KEY: string;
  /** Google Play service account key (JSON) used to check subscriptions. */
  PLAY_SERVICE_ACCOUNT_JSON?: string;

  // Settings
  FIREBASE_PROJECT_ID: string;
  /** The app's package name on Google Play. */
  PLAY_PACKAGE_NAME?: string;
  GEMINI_MODELS: string;
  GROQ_MODELS: string;
  GROQ_VISION_MODEL: string;
  GROQ_STT_MODEL: string;
  FREE_DAILY_LIMIT: string;
  PRO_DAILY_LIMIT: string;
  VOICE_DAILY_LIMIT: string;
  /** Feature requests and support messages per user per day (default 10). */
  FEEDBACK_DAILY_LIMIT?: string;
  /** Photo-to-text reads per user per day (default 30). */
  OCR_DAILY_LIMIT?: string;
  /** Query-rewriting calls per user per day for File Upload (default 300). */
  KEYWORDS_DAILY_LIMIT?: string;
  MAX_OUTPUT_TOKENS: string;
  MAX_INPUT_CHARS: string;

  // Local testing only (set in .dev.vars, never in production)
  AUTH_DISABLED?: string;
  GEMINI_BASE_URL?: string;
  GROQ_BASE_URL?: string;
  TAVILY_BASE_URL?: string;
  FIREBASE_JWKS_URL?: string;
  GOOGLE_OAUTH_URL?: string;
  ANDROID_PUBLISHER_BASE_URL?: string;
}

export const list = (value: string | undefined): string[] =>
  (value ?? "").split(",").map((s) => s.trim()).filter(Boolean);

export const int = (value: string | undefined, fallback: number): number => {
  const n = Number.parseInt(value ?? "", 10);
  return Number.isFinite(n) ? n : fallback;
};
