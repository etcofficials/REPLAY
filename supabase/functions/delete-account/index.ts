// delete-account: removes an ETC Account and everything ETC Cloud keeps for it.
// ETC Labs, for ETC Music (a fork of Mochy Music by realidkroo, GPL-3.0).
//
// The caller proves who they are with their own access token. The function checks that token with Supabase
// Auth, then uses the service-role key, which only exists here on the server, to delete that one user.
// Every etc_* row references auth.users with ON DELETE CASCADE, so the user's cloud data goes with it.
//
// Deploy: supabase functions deploy delete-account
// (SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY are provided to Edge Functions automatically.)

import { createClient } from "jsr:@supabase/supabase-js@2.49.1";

const json = (status: number, body: Record<string, unknown>) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

Deno.serve(async (req) => {
  if (req.method !== "POST") return json(405, { error: "method_not_allowed" });

  const auth = req.headers.get("Authorization") ?? "";
  const token = auth.startsWith("Bearer ") ? auth.slice("Bearer ".length) : "";
  if (!token) return json(401, { error: "not_signed_in" });

  const url = Deno.env.get("SUPABASE_URL")!;
  const anon = Deno.env.get("SUPABASE_ANON_KEY")!;
  const serviceRole = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;

  // who is asking, according to Supabase Auth itself (a forged or expired token fails here)
  const asUser = createClient(url, anon, { auth: { persistSession: false } });
  const { data, error } = await asUser.auth.getUser(token);
  if (error || !data?.user) return json(401, { error: "invalid_session" });

  // the body must name the same account, so a stray call can't delete anything by accident
  let body: { confirm?: string } = {};
  try {
    body = await req.json();
  } catch {
    // no body
  }
  if (body.confirm !== data.user.id) return json(400, { error: "confirmation_mismatch" });

  const admin = createClient(url, serviceRole, { auth: { persistSession: false } });
  const { error: deleteError } = await admin.auth.admin.deleteUser(data.user.id);
  if (deleteError) return json(500, { error: "delete_failed" });

  return json(200, { deleted: true });
});
