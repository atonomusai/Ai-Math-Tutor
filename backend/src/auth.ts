import { createRemoteJWKSet, jwtVerify, type JWTVerifyGetKey } from "jose";
import type { Env } from "./env";

/**
 * The app signs in silently with Firebase Anonymous Auth and sends its ID token as
 * "Authorization: Bearer <token>". We check Google's signature, issuer and audience,
 * and use the token's `sub` (the Firebase uid) as the user id. No login screen needed.
 */
const GOOGLE_JWKS =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

let jwks: JWTVerifyGetKey | undefined;
let jwksUrl: string | undefined;

export class AuthError extends Error {}

/**
 * The phone's own id, sent by the app as "X-Device-Id": a SHA-256 hash (64 hex characters) of
 * Android's ANDROID_ID, which stays the same after the app is deleted and installed again or its
 * data is cleared. A new install gets a new Firebase uid, so the free daily count is kept per
 * phone as well as per uid. Returns null when the header is missing or malformed (old app versions).
 */
export function deviceIdFromRequest(req: Request): string | null {
  const id = (req.headers.get("X-Device-Id") ?? "").trim().toLowerCase();
  return /^[0-9a-f]{64}$/.test(id) ? id : null;
}

export async function userIdFromRequest(req: Request, env: Env): Promise<string> {
  if (env.AUTH_DISABLED === "true") {
    // Local testing only.
    return req.headers.get("X-Debug-User") ?? "dev-user";
  }
  const header = req.headers.get("Authorization") ?? "";
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : "";
  if (!token) throw new AuthError("missing token");

  const url = env.FIREBASE_JWKS_URL || GOOGLE_JWKS;
  if (!jwks || jwksUrl !== url) {
    jwks = createRemoteJWKSet(new URL(url), { cacheMaxAge: 6 * 60 * 60 * 1000 });
    jwksUrl = url;
  }
  try {
    const { payload } = await jwtVerify(token, jwks, {
      issuer: `https://securetoken.google.com/${env.FIREBASE_PROJECT_ID}`,
      audience: env.FIREBASE_PROJECT_ID,
      algorithms: ["RS256"],
    });
    if (!payload.sub) throw new AuthError("token has no user");
    return payload.sub;
  } catch (e) {
    throw new AuthError(e instanceof Error ? e.message : "invalid token");
  }
}
