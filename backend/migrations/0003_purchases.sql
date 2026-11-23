-- Google Play subscriptions: which purchase gave the user PRO.
ALTER TABLE entitlements ADD COLUMN purchase_token TEXT;
ALTER TABLE entitlements ADD COLUMN product_id TEXT;
ALTER TABLE entitlements ADD COLUMN updated_at TEXT;
CREATE INDEX IF NOT EXISTS entitlements_token ON entitlements (purchase_token);
