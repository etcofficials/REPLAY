// account-recover: sets a new password with a one-time recovery code (ETC Labs, for REPLAY, GPL-3.0).
//
// POST { username, code, new_password } -> 200 { access_token, refresh_token, expires_in, user, username, replay_id, codes_left }
//                                         -> 401 { error: "wrong_code" }   (the same answer for an unknown name)
//                                         -> 400 { error: "password_<problem>" }
//                                         -> 429 { error: "rate_limited" } (5 failures for a username in an hour)
// The code is checked against its bcrypt hash and can't be used again. Every other session of the account is ended,
// since someone who needed to recover it may have lost control of it.
//
// Deploy: supabase functions deploy account-recover --no-verify-jwt

import { accountFor, admin, json, passwordProblem, passwordSession, readJson, recentFailures, recordAttempt, usernameProblem } from "../_shared/account.ts";

Deno.serve(async (req) => {
  if (req.method !== "POST") return json(405, { error: "method_not_allowed" });
  const body = await readJson(req);
  if (!body || usernameProblem(body.username) || typeof body.code !== "string") return json(401, { error: "wrong_code" });
  const passProblem = passwordProblem(body.new_password);
  if (passProblem) return json(400, { error: `password_${passProblem}` });
  const username = (body.username as string).trim();
  const key = username.toLowerCase();

  const db = admin();
  if (await recentFailures(db, key, "recover", 60) >= 5) return json(429, { error: "rate_limited" });

  const account = await accountFor(db, username);
  const { data: ok } = account ? await db.rpc("etc_use_recovery_code", { p_user: account.userId, p_code: body.code }) : { data: false };
  await recordAttempt(db, key, "recover", ok === true);
  if (ok !== true || !account) return json(401, { error: "wrong_code" });

  const { error } = await db.auth.admin.updateUserById(account.userId, { password: body.new_password as string });
  if (error) return json(500, { error: "update_failed" });
  // end every session the account had, so old refresh tokens stop working, before signing this phone in afresh
  await db.rpc("etc_end_sessions", { p_user: account.userId });

  const session = await passwordSession(account.email, body.new_password as string);
  if (!session) return json(500, { error: "sign_in_failed" });
  const { count } = await db.from("etc_recovery_codes").select("id", { count: "exact", head: true }).eq("user_id", account.userId).is("used_at", null);
  const { data: profile } = await db.from("etc_profiles").select("username, replay_id").eq("user_id", account.userId).maybeSingle();
  return json(200, { ...session, username: profile?.username ?? username, replay_id: profile?.replay_id ?? null, codes_left: count ?? 0 });
});
