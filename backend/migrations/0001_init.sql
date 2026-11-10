-- One row per user per UTC day: how many AI answers they used.
-- Voice transcriptions use user_id 'stt:<uid>' so they have their own limit.
CREATE TABLE IF NOT EXISTS usage_daily (
  user_id TEXT NOT NULL,
  day     TEXT NOT NULL,              -- YYYY-MM-DD (UTC)
  count   INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (user_id, day)
);

-- Calls per provider/model per day, to see when the free tier is running out.
CREATE TABLE IF NOT EXISTS provider_daily (
  day      TEXT NOT NULL,
  provider TEXT NOT NULL,
  model    TEXT NOT NULL,
  calls    INTEGER NOT NULL DEFAULT 0,
  failures INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (day, provider, model)
);

-- PRO users (filled later by purchase verification). expires_at = ISO time.
CREATE TABLE IF NOT EXISTS entitlements (
  user_id    TEXT PRIMARY KEY,
  expires_at TEXT NOT NULL
);
