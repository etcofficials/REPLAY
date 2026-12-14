// account-login: signs in to an ETC Account with a username and password (ETC Labs, for REPLAY, GPL-3.0).
//
// POST { username, password } -> 200 { access_token, refresh_token, expires_in, user, username, replay_id, joined_on }
//                              -> 401 { error: "wrong_credentials" }   (the same answer for an unknown name or a wrong password)
//                              -> 429 { error: "rate_limited" }        (10 failures for a username in 15 minutes)
// The username is turned into the account's sign-in email here, on the server, so no client can find out an
// account's email from its username.
//
// Deploy: supabase functions deploy account-login --no-verify-jwt

import { accountFor, admin, json, passwordSession, readJson, recentFailures, recordAttempt, usernameProblem } from "../_shared/account.ts";

Deno.serve(async (req) => {
  if (req.method !== "POST") return json(405, { error: "method_not_allowed" });
  const body = await readJson(req);
  if (!body || usernameProblem(body.username) || typeof body.password !== "string") return json(401, { error: "wrong_credentials" });
  const username = (body.username as string).trim();
  const key = username.toLowerCase();

  const db = admin();
  if (await recentFailures(db, key, "login", 15) >= 10) return json(429, { error: "rate_limited" });

  const account = await accountFor(db, username);
  const session = account ? await passwordSession(account.email, body.password as string) : null;
  await recordAttempt(db, key, "login", session != null);
  if (!session || !account) return json(401, { error: "wrong_credentials" });

  // the account's identity as REPLAY Cloud keeps it, so a phone signing in shows the same name, REPLAY ID and join date
  const { data: profile } = await db.from("etc_profiles").select("username, replay_id, joined_on").eq("user_id", account.userId).maybeSingle();
  return json(200, { ...session, username: profile?.username ?? username, replay_id: profile?.replay_id ?? null, joined_on: profile?.joined_on ?? null });
});
