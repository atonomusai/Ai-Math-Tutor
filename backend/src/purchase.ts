import type { Env } from "./env";

/**
 * Google Play subscription check. The app sends the purchase token it got from Google Play;
 * the Worker asks Google Play (Android Publisher API, with a service account) whether that
 * subscription is really active and until when, then marks the user PRO in `entitlements`.
 *
 * Setup: Play Console > Users and permissions > invite the service account with
 * "View financial data" (and "Manage orders"), then
 *   npx wrangler secret put PLAY_SERVICE_ACCOUNT_JSON   (paste the whole JSON key file)
 */

export class PurchaseError extends Error {
  constructor(readonly code: "not_configured" | "invalid" | "expired" | "google", message: string) {
    super(message);
  }
}

export interface Verified {
  active: boolean;
  expiresAt: string;
  productId: string;
}

let cachedToken: { value: string; until: number } | null = null;

/** OAuth access token for the Play service account (cached ~55 minutes). */
async function accessToken(env: Env): Promise<string> {
  if (cachedToken && cachedToken.until > Date.now()) return cachedToken.value;
  let key: { client_email: string; private_key: string; token_uri?: string };
  try {
    key = JSON.parse(env.PLAY_SERVICE_ACCOUNT_JSON ?? "");
  } catch {
    throw new PurchaseError("not_configured", "PLAY_SERVICE_ACCOUNT_JSON is not set");
  }
  if (!key?.client_email || !key?.private_key) throw new PurchaseError("not_configured", "service account JSON is incomplete");

  const tokenUri = env.GOOGLE_OAUTH_URL || key.token_uri || "https://oauth2.googleapis.com/token";
  const now = Math.floor(Date.now() / 1000);
  const b64 = (data: ArrayBuffer | string) =>
    btoa(typeof data === "string" ? data : String.fromCharCode(...new Uint8Array(data)))
      .replace(/=+$/, "").replace(/\+/g, "-").replace(/\//g, "_");
  const header = b64(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = b64(JSON.stringify({
    iss: key.client_email,
    scope: "https://www.googleapis.com/auth/androidpublisher",
    aud: tokenUri,
    iat: now,
    exp: now + 3600,
  }));
  const pem = key.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (ch) => ch.charCodeAt(0));
  const signingKey = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", signingKey, new TextEncoder().encode(`${header}.${claims}`));
  const assertion = `${header}.${claims}.${b64(signature)}`;

  const res = await fetch(tokenUri, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
  });
  if (!res.ok) throw new PurchaseError("google", `Google sign-in failed (${res.status})`);
  const json: any = await res.json();
  cachedToken = { value: json.access_token, until: Date.now() + 55 * 60 * 1000 };
  return json.access_token;
}

/** Asks Google Play about one subscription purchase token. */
export async function verifySubscription(env: Env, purchaseToken: string): Promise<Verified> {
  const pkg = env.PLAY_PACKAGE_NAME;
  if (!pkg) throw new PurchaseError("not_configured", "PLAY_PACKAGE_NAME is not set");
  const base = env.ANDROID_PUBLISHER_BASE_URL || "https://androidpublisher.googleapis.com";
  const url = `${base}/androidpublisher/v3/applications/${encodeURIComponent(pkg)}/purchases/subscriptionsv2/tokens/${encodeURIComponent(purchaseToken)}`;
  const res = await fetch(url, { headers: { authorization: `Bearer ${await accessToken(env)}` } });
  if (res.status === 400 || res.status === 404 || res.status === 410) throw new PurchaseError("invalid", "unknown purchase token");
  if (!res.ok) throw new PurchaseError("google", `Google Play answered ${res.status}`);
  const sub: any = await res.json();
  const items: any[] = Array.isArray(sub.lineItems) ? sub.lineItems : [];
  const expiresAt = items.map((i) => String(i.expiryTime ?? "")).sort().pop() ?? "";
  const state = String(sub.subscriptionState ?? "");
  // Trial, paid, grace period and "canceled but not yet expired" all still give PRO.
  const activeStates = ["SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "SUBSCRIPTION_STATE_CANCELED"];
  const active = activeStates.includes(state) && !!expiresAt && new Date(expiresAt).getTime() > Date.now();
  return { active, expiresAt, productId: String(items[0]?.productId ?? "") };
}

/**
 * Gives PRO to [userId] until the subscription ends. A purchase token belongs to one user at a
 * time: restoring on a new phone (new anonymous user) moves PRO to that phone.
 */
export async function saveEntitlement(env: Env, userId: string, purchaseToken: string, v: Verified): Promise<void> {
  await env.DB.batch([
    env.DB.prepare("DELETE FROM entitlements WHERE purchase_token = ? AND user_id <> ?").bind(purchaseToken, userId),
    env.DB.prepare(
      `INSERT INTO entitlements (user_id, expires_at, purchase_token, product_id, updated_at)
       VALUES (?1, ?2, ?3, ?4, ?5)
       ON CONFLICT (user_id) DO UPDATE SET expires_at = ?2, purchase_token = ?3, product_id = ?4, updated_at = ?5`,
    ).bind(userId, v.expiresAt, purchaseToken, v.productId, new Date().toISOString()),
  ]);
}
