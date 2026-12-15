import { createClient } from "@supabase/supabase-js";
import type { Database } from "@/integrations/supabase/types";

function apiFetch(key: string): typeof fetch {
  return (input, init) => {
    const headers = new Headers(typeof Request !== "undefined" && input instanceof Request ? input.headers : undefined);
    if (init?.headers) new Headers(init.headers).forEach((value, name) => headers.set(name, value));
    if (key.startsWith("sb_") && headers.get("Authorization") === `Bearer ${key}`) headers.delete("Authorization");
    headers.set("apikey", key);
    return fetch(input, { ...init, headers });
  };
}

export async function requireRequestUser(request: Request) {
  const token = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "");
  if (!token || token.split(".").length !== 3) throw new Error("Sign in with Google inside Riffli first");
  const key = process.env["SUPABASE_PUBLISHABLE_KEY"];
  const url = process.env["SUPABASE_URL"];
  if (!key || !url) throw new Error("Account service is unavailable");
  const supabase = createClient<Database>(url, key, {
    global: { fetch: apiFetch(key), headers: { Authorization: `Bearer ${token}` } },
    auth: { persistSession: false, autoRefreshToken: false, storage: undefined },
  });
  const { data, error } = await supabase.auth.getClaims(token);
  if (error || !data?.claims?.sub) throw new Error("Your session expired — sign in again");
  return { supabase, userId: data.claims.sub };
}

export async function reserveCredit(supabase: Awaited<ReturnType<typeof requireRequestUser>>["supabase"], userId: string, reference: string) {
  const { data, error } = await supabase.rpc("spend_riffli_credit", { p_reference: reference });
  if (error) throw error;
  return { supabase, userId, balance: data };
}

export async function refundCredit(supabase: Awaited<ReturnType<typeof requireRequestUser>>["supabase"], userId: string, reference: string) {
  const { error } = await supabase.rpc("refund_riffli_credit", { p_reference: reference });
  if (error) console.error("Credit refund failed", reference, error.message);
}

/**
 * Reserves `count` credits (1..4) atomically using unique unit references.
 * If any unit fails (e.g. NO_CREDITS), rolls back all previously reserved units.
 */
export async function reserveCredits(
  supabase: Awaited<ReturnType<typeof requireRequestUser>>["supabase"],
  userId: string,
  reference: string,
  count: number,
) {
  const total = Math.max(1, Math.min(4, Math.round(count)));
  if (total === 1) {
    return reserveCredit(supabase, userId, reference);
  }
  const reservedRefs: string[] = [];
  let latestBalance = 0;
  for (let idx = 1; idx <= total; idx++) {
    const unitRef = `${reference}#${idx}`;
    try {
      const res = await reserveCredit(supabase, userId, unitRef);
      reservedRefs.push(unitRef);
      latestBalance = res.balance;
    } catch (err) {
      for (const doneRef of reservedRefs) {
        await refundCredit(supabase, userId, doneRef);
      }
      throw err;
    }
  }
  return { supabase, userId, balance: latestBalance };
}

export async function refundCredits(
  supabase: Awaited<ReturnType<typeof requireRequestUser>>["supabase"],
  userId: string,
  reference: string,
  count: number,
) {
  const total = Math.max(1, Math.min(4, Math.round(count)));
  if (total === 1) {
    await refundCredit(supabase, userId, reference);
    return;
  }
  for (let idx = 1; idx <= total; idx++) {
    await refundCredit(supabase, userId, `${reference}#${idx}`);
  }
}
