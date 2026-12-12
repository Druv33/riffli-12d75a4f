import { createClient } from "@supabase/supabase-js";
import type { Database } from "@/integrations/supabase/types";

function apiFetch(key: string): typeof fetch {
  return (input, init) => {
    const headers = new Headers(
      typeof Request !== "undefined" && input instanceof Request ? input.headers : undefined,
    );
    if (init?.headers) new Headers(init.headers).forEach((value, name) => headers.set(name, value));
    if (key.startsWith("sb_") && headers.get("Authorization") === `Bearer ${key}`)
      headers.delete("Authorization");
    headers.set("apikey", key);
    return fetch(input, { ...init, headers });
  };
}

export class SessionError extends Error {}

export async function requireRequestUser(request: Request) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
  if (!token || token.split(".").length !== 3)
    throw new SessionError("Sign in with Google inside Riffli first");
  const key = process.env["SUPABASE_PUBLISHABLE_KEY"];
  const url = process.env["SUPABASE_URL"];
  if (!key || !url) throw new Error("Account service is unavailable");
  const supabase = createClient<Database>(url, key, {
    global: { fetch: apiFetch(key), headers: { Authorization: `Bearer ${token}` } },
    auth: { persistSession: false, autoRefreshToken: false, storage: undefined },
  });
  const { data, error } = await supabase.auth.getClaims(token);
  if (error && (error.status === 0 || (error.status ?? 0) >= 500 || error.status === 429))
    throw new Error("Account service unavailable");
  if (error || !data?.claims?.sub) throw new SessionError("Your session expired — sign in again");
  return { supabase, userId: data.claims.sub };
}

export async function reserveCredit(
  supabase: Awaited<ReturnType<typeof requireRequestUser>>["supabase"],
  userId: string,
  reference: string,
) {
  const { data, error } = await supabase.rpc("spend_riffli_credit", { p_reference: reference });
  if (error) throw error;
  return { supabase, userId, balance: data };
}

export async function refundCredit(
  supabase: Awaited<ReturnType<typeof requireRequestUser>>["supabase"],
  userId: string,
  reference: string,
) {
  const { error } = await supabase.rpc("refund_riffli_credit", { p_reference: reference });
  if (error) throw new Error("Credit refund could not be confirmed");
}
