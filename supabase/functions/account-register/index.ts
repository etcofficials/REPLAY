// account-register: creates an ETC Account from a username and password (ETC Labs, for REPLAY, GPL-3.0).
//
// POST { username, password, email?, replay_id?, joined_on? }
//   -> 200 { access_token, refresh_token, expires_in, user, username, replay_id, recovery_codes: [8 codes] }
//   -> 400 { error: "username_<problem>" | "password_<problem>" | "bad_request" }
//   -> 409 { error: "username_taken" | "username_reserved" }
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
  // a name kept for REPLAY is refused as reserved, one an account has as taken, so the app can say which
  const { data: status, error: statusError } = await db.rpc("etc_username_status", { p_username: username });
  if (statusError) return json(500, { error: "create_failed" });
  if (status === "reserved") return json(409, { error: "username_reserved" });
  if (status !== "available" || await accountFor(db, username)) return json(409, { error: "username_taken" });

  let replayId = typeof body.replay_id === "string" ? body.replay_id : "";
  const { data: idFree } = replayId ? await db.rpc("etc_replay_id_free", { p_replay_id: replayId }) : { data: false };
  if (idFree !== true) replayId = newReplayId();
  const joinedOn = typeof body.joined_on === "string" && /^\d{4}-\d{2}-\d{2}$/.test(body.joined_on) ? body.joined_on : undefined;

  const signInEmail = email ?? placeholderEmail();
  const { data: created, error } = await db.auth.admin.createUser({
    email: signInEmail,
    password,
    email_confirm: true,
    // app_metadata is what the database trusts (only the service role can set it); user_metadata is for display
    app_metadata: { username, replay_id: replayId, joined_on: joinedOn },
    user_metadata: { username, replay_id: replayId },
  });
  if (error || !created?.user) {
    // a race for the same name ends here, on the unique index
    if ((error?.message ?? "").toLowerCase().includes("duplicate")) return json(409, { error: "username_taken" });
    return json(500, { error: "create_failed" });
  }
  // Supabase Auth adds custom app_metadata after its insert, so the new-user trigger can't see the username; the
  // profile gets its username and REPLAY ID here, as the service role. The unique indexes settle any race.
  const { error: profileError } = await db.from("etc_profiles").update({
    username,
    username_key: username.toLowerCase(),
    display_name: username,
    replay_id: replayId,
    joined_on: joinedOn ?? new Date().toISOString().slice(0, 10),
    recovery_email: email !== null,
  }).eq("user_id", created.user.id);
  if (profileError) {
    await db.auth.admin.deleteUser(created.user.id);
    const taken = profileError.code === "23505" && (profileError.message ?? "").includes("username");
    return json(taken ? 409 : 500, { error: taken ? "username_taken" : "create_failed" });
  }

  const codes = newRecoveryCodes();
  await db.rpc("etc_set_recovery_codes", { p_user: created.user.id, p_codes: codes });

  const session = await passwordSession(signInEmail, password);
  if (!session) return json(500, { error: "sign_in_failed" });
  return json(200, { ...session, username, replay_id: replayId, recovery_codes: codes });
});
