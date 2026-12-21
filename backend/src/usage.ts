import { int, type Env } from "./env";

/** UTC day key, e.g. "2026-11-10". */
export const today = (now = new Date()): string => now.toISOString().slice(0, 10);

/** Start of the next UTC day, when daily limits reset. */
export const resetAt = (now = new Date()): string => {
  const d = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate() + 1));
  return d.toISOString();
};

export async function isPro(env: Env, userId: string): Promise<boolean> {
  const row = await env.DB.prepare("SELECT expires_at FROM entitlements WHERE user_id = ?")
    .bind(userId)
    .first<{ expires_at: string }>();
  return !!row && row.expires_at > new Date().toISOString();
}

export async function dailyLimit(env: Env, userId: string): Promise<{ limit: number; pro: boolean }> {
  const pro = await isPro(env, userId);
  return { pro, limit: pro ? int(env.PRO_DAILY_LIMIT, 300) : int(env.FREE_DAILY_LIMIT, 15) };
}

export async function used(env: Env, key: string): Promise<number> {
  const row = await env.DB.prepare("SELECT count FROM usage_daily WHERE user_id = ? AND day = ?")
    .bind(key, today())
    .first<{ count: number }>();
  return row?.count ?? 0;
}

/**
 * Takes one unit of today's allowance in a single statement (safe when two requests
 * arrive together). Returns the new count, or null when the limit is already reached.
 */
export async function take(env: Env, key: string, limit: number): Promise<number | null> {
  if (limit <= 0) return null;
  const row = await env.DB.prepare(
    `INSERT INTO usage_daily (user_id, day, count) VALUES (?1, ?2, 1)
     ON CONFLICT (user_id, day) DO UPDATE SET count = count + 1 WHERE count < ?3
     RETURNING count`,
  )
    .bind(key, today(), limit)
    .first<{ count: number }>();
  return row?.count ?? null;
}

/**
 * The keys a user's daily allowance is counted on. PRO is bought on the account, so PRO users are
 * counted on their uid only. Free users are counted on their uid AND their phone: reinstalling
 * the app (new uid) or sending a made-up phone id (same uid) does not give new free questions.
 */
export function allowanceKeys(prefix: string, userId: string, deviceId: string | null, pro: boolean): string[] {
  const keys = [`${prefix}${userId}`];
  if (deviceId && !pro) keys.push(`${prefix}dev:${deviceId}`);
  return keys;
}

/** Highest count of today among [keys]. */
export async function usedAny(env: Env, keys: string[]): Promise<number> {
  let max = 0;
  for (const k of keys) max = Math.max(max, await used(env, k));
  return max;
}

/**
 * Takes one unit on every key. If any key is already at [limit], the units taken are given back
 * and null is returned. Otherwise returns the highest new count.
 */
export async function takeAll(env: Env, keys: string[], limit: number): Promise<number | null> {
  const taken: string[] = [];
  let max = 0;
  for (const k of keys) {
    const n = await take(env, k, limit);
    if (n === null) {
      await giveBackAll(env, taken);
      return null;
    }
    taken.push(k);
    max = Math.max(max, n);
  }
  return max;
}

export async function giveBackAll(env: Env, keys: string[]): Promise<void> {
  for (const k of keys) await giveBack(env, k);
}

/** Gives the unit back when no answer could be produced. */
export async function giveBack(env: Env, key: string): Promise<void> {
  await env.DB.prepare(
    "UPDATE usage_daily SET count = MAX(count - 1, 0) WHERE user_id = ? AND day = ?",
  )
    .bind(key, today())
    .run();
}

/** Counts calls and failures per model, to watch the free tier. */
export async function recordProvider(
  env: Env,
  provider: string,
  model: string,
  ok: boolean,
): Promise<void> {
  await env.DB.prepare(
    `INSERT INTO provider_daily (day, provider, model, calls, failures) VALUES (?1, ?2, ?3, 1, ?4)
     ON CONFLICT (day, provider, model) DO UPDATE SET calls = calls + 1, failures = failures + ?4`,
  )
    .bind(today(), provider, model, ok ? 0 : 1)
    .run();
}
