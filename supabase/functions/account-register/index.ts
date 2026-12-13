// account-register: creates an ETC Account from a username and password (ETC Labs, for REPLAY, GPL-3.0).
//
// POST { username, password, email?, replay_id?, joined_on? }
//   -> 200 { access_token, refresh_token, expires_in, user, username, replay_id, recovery_codes: [8 codes] }
//   -> 400 { error: "username_<problem>" | "password_<problem>" | "bad_request" }
//   -> 409 { error: "username_taken" }
// The phone's REPLAY ID is kept when it's free, so a profile made before signing up keeps its ID; otherwise a new one
// is given and returned. Recovery codes are shown to the person once and stored only as bcrypt hashes.
//
// Deploy: supabase functions deploy account-register --no-verify-jwt   (it's how people without an account get one)

import { accountFor, admin, json, newRecoveryCodes, newReplayId, passwordProblem, passwordSession, placeholderEmail, readJson, usernameProblem } from "../_shared/account.ts";

Deno.serve(async (req) => {
  if (req.method !== "POST") return json(405, { error: "method_not_allowed" });
  const body = await readJson(req);
  if (!body) return json(400, { error: "bad_request" });

  const userProblem = usernameProblem(body.username);
  if (userProblem) return json(400, { error: `username_${userProblem}` });
  const passProblem = passwordProblem(body.password);
  if (passProblem) return json(400, { error: `password_${passProblem}` });
  const username = (body.username as string).trim();
  const password = body.password as string;
  const email = typeof body.email === "string" && body.email.includes("@") ? body.email.trim() : null;

  const db = admin();
  const { data: available } = await db.rpc("etc_username_available", { p_username: username });
  if (available !== true || await accountFor(db, username)) return json(409, { error: "username_taken" });

  let replayId = typeof body.replay_id === "string" ? body.replay_id : "";
  const { data: idFree } = replayId ? await db.rpc("etc_replay_id_free", { p_replay_id: replayId }) : { data: false };
  if (idFree !== true) replayId = newReplayId();
  const joinedOn = typeof body.joined_on === "string" && /^\d{4}-\d{2}-\d{2}$/.test(body.joined_on) ? body.joined_on : undefined;

  const signInEmail = email ?? placeholderEmail();
  const { data: created, error } = await db.auth.admin.createUser({
    email: signInEmail,
    password,
    email_confirm: true,
    user_metadata: { username, replay_id: replayId, joined_on: joinedOn },
  });
  if (error || !created?.user) {
    // a race for the same name ends here, on the unique index
    if ((error?.message ?? "").toLowerCase().includes("duplicate")) return json(409, { error: "username_taken" });
    return json(500, { error: "create_failed" });
  }
  if (email) await db.from("etc_profiles").update({ recovery_email: true }).eq("user_id", created.user.id);

  const codes = newRecoveryCodes();
  await db.rpc("etc_set_recovery_codes", { p_user: created.user.id, p_codes: codes });

  const session = await passwordSession(signInEmail, password);
  if (!session) return json(500, { error: "sign_in_failed" });
  return json(200, { ...session, username, replay_id: replayId, recovery_codes: codes });
});
