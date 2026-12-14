// _shared/account.ts: helpers for REPLAY's ETC Account functions (ETC Labs, for REPLAY, a fork of Mochy Music, GPL-3.0).
//
// Every function here runs on Supabase's servers, with the service-role key Supabase provides to Edge Functions.
// That key never leaves the server; the app only ever holds the public anon key and the user's own session.

import { createClient, SupabaseClient } from "jsr:@supabase/supabase-js@2.49.1";

export const json = (status: number, body: Record<string, unknown>) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

export const url = () => Deno.env.get("SUPABASE_URL")!;
export const anonKey = () => Deno.env.get("SUPABASE_ANON_KEY")!;
const serviceKey = () => Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;

export const admin = (): SupabaseClient =>
  createClient(url(), serviceKey(), { auth: { persistSession: false, autoRefreshToken: false } });

const anonClient = (): SupabaseClient =>
  createClient(url(), anonKey(), { auth: { persistSession: false, autoRefreshToken: false } });

// the same rules as the app's UsernameRules and the database's check constraint
export function usernameProblem(raw: unknown): string | null {
  if (typeof raw !== "string") return "missing";
  const name = raw.trim();
  if (name.length < 3) return "too_short";
  if (name.length > 20) return "too_long";
  if (!/^[A-Za-z0-9._]+$/.test(name)) return "bad_characters";
  if (name.startsWith(".") || name.endsWith(".") || name.includes("..")) return "bad_edges";
  return null;
}

export function passwordProblem(raw: unknown): string | null {
  if (typeof raw !== "string") return "missing";
  if (raw.length < 8) return "too_short";
  if (raw.length > 128) return "too_long";
  // a space typed by accident at either end would make the password impossible to type back; inside it is fine
  if (raw !== raw.trim()) return "edge_spaces";
  return null;
}

/** an account with no email gets a private placeholder address no mail ever goes to */
export const placeholderEmail = () => `${crypto.randomUUID()}@users.replay.invalid`;

/** the account a username belongs to, with its sign-in email; null when there's none */
export async function accountFor(db: SupabaseClient, username: string): Promise<{ userId: string; email: string } | null> {
  const { data: profile } = await db.from("etc_profiles").select("user_id").eq("username_key", username.trim().toLowerCase()).maybeSingle();
  if (!profile) return null;
  const { data, error } = await db.auth.admin.getUserById(profile.user_id);
  if (error || !data?.user?.email) return null;
  return { userId: profile.user_id, email: data.user.email };
}

/** signs in with the account's email and password, the way the app would, returning Supabase's own session reply */
export async function passwordSession(email: string, password: string) {
  const { data, error } = await anonClient().auth.signInWithPassword({ email, password });
  if (error || !data?.session) return null;
  const s = data.session;
  return {
    access_token: s.access_token,
    refresh_token: s.refresh_token,
    expires_in: s.expires_in,
    token_type: s.token_type,
    user: s.user,
  };
}

/** a username's failures of [kind] in the last [minutes]; and recording an attempt */
export async function recentFailures(db: SupabaseClient, key: string, kind: "login" | "recover", minutes: number): Promise<number> {
  const { data } = await db.rpc("etc_recent_failures", { p_username_key: key, p_kind: kind, p_window: `${minutes} minutes` });
  return typeof data === "number" ? data : 0;
}

export async function recordAttempt(db: SupabaseClient, key: string, kind: "login" | "recover", succeeded: boolean) {
  await db.from("etc_auth_attempts").insert({ username_key: key, kind, succeeded });
}

/** n recovery codes like K7Q2-MX9P-4TRA, from an alphabet without look-alike characters */
export function newRecoveryCodes(n = 8): string[] {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const codes: string[] = [];
  for (let i = 0; i < n; i++) {
    const bytes = crypto.getRandomValues(new Uint8Array(12));
    const chars = Array.from(bytes, (b) => alphabet[b % alphabet.length]).join("");
    codes.push(`${chars.slice(0, 4)}-${chars.slice(4, 8)}-${chars.slice(8, 12)}`);
  }
  return codes;
}

/** a fresh 11-digit REPLAY ID */
export function newReplayId(): string {
  const bytes = crypto.getRandomValues(new Uint32Array(2));
  const n = (BigInt(bytes[0]) << 32n | BigInt(bytes[1])) % 89_999_999_999n + 10_000_000_000n;
  return n.toString();
}

export async function readJson(req: Request): Promise<Record<string, unknown> | null> {
  try {
    const body = await req.json();
    return body && typeof body === "object" ? body as Record<string, unknown> : null;
  } catch {
    return null;
  }
}
