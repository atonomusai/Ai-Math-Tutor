-- Feature requests and support messages sent from Settings (Request Feature, E-mail Support).
CREATE TABLE IF NOT EXISTS feedback (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id     TEXT NOT NULL,
  kind        TEXT NOT NULL,           -- 'feature' or 'support'
  title       TEXT,
  body        TEXT NOT NULL,
  contact     TEXT,                    -- optional e-mail to reply to
  app_version TEXT,
  created_at  TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX IF NOT EXISTS feedback_created ON feedback (created_at);
