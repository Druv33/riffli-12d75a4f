import { createClient } from "@supabase/supabase-js";
import { createHmac, timingSafeEqual } from "node:crypto";
import type { Database } from "@/integrations/supabase/types";

export type RazorpayPackId = "starter" | "pro";

export interface RazorpayPackConfig {
  id: RazorpayPackId;
  name: string;
  credits: number;
  inrPaise: number;
  usdCents: number;
}

export const RAZORPAY_PACKS: Record<RazorpayPackId, RazorpayPackConfig> = {
  starter: {
    id: "starter",
    name: "Starter Pack",
    credits: 150,
    inrPaise: 14900, // ₹149.00
    usdCents: 199,   // $1.99
  },
  pro: {
    id: "pro",
    name: "Pro Pack",
    credits: 500,
    inrPaise: 39900, // ₹399.00
    usdCents: 499,   // $4.99
  },
};

export function getRazorpayCredentials(): { keyId: string; keySecret: string } | null {
  const keyId = (
    process.env["RAZORPAY_KEY_ID"] ||
    process.env["RAZORPAY_PUBLIC_KEY"] ||
    ""
  ).trim();
  const keySecret = (
    process.env["RAZORPAY_KEY_SECRET"] ||
    process.env["RAZORPAY_SECRET"] ||
    ""
  ).trim();
  if (!keyId || !keySecret) return null;
  return { keyId, keySecret };
}

export function getRazorpayWebhookSecret(): string {
  return (process.env["RAZORPAY_WEBHOOK_SECRET"] || "").trim();
}

export function razorpayAuthHeader(keyId: string, keySecret: string): string {
  return `Basic ${Buffer.from(`${keyId}:${keySecret}`).toString("base64")}`;
}

export function safeHexCompare(a: string, b: string): boolean {
  if (!a || !b || a.length !== b.length) return false;
  try {
    return timingSafeEqual(Buffer.from(a, "utf8"), Buffer.from(b, "utf8"));
  } catch {
    return false;
  }
}

export function verifyRazorpayPaymentSignature(
  orderId: string,
  paymentId: string,
  signature: string,
  keySecret: string,
): boolean {
  if (!orderId || !paymentId || !signature || !keySecret) return false;
  const expected = createHmac("sha256", keySecret)
    .update(`${orderId}|${paymentId}`)
    .digest("hex");
  return safeHexCompare(expected, signature.trim());
}

export function verifyRazorpayWebhookSignature(
  rawBody: string,
  signature: string,
  webhookSecret: string,
): boolean {
  if (!rawBody || !signature || !webhookSecret) return false;
  const expected = createHmac("sha256", webhookSecret)
    .update(rawBody)
    .digest("hex");
  return safeHexCompare(expected, signature.trim());
}

export async function grantRazorpayCredits(params: {
  userId: string;
  packId: string;
  paymentId: string;
}): Promise<{ ok: true; duplicate: boolean; creditsAdded: number; balance: number } | { ok: false; error: string; status: number }> {
  const supabaseUrl = process.env["SUPABASE_URL"]?.trim();
  const serviceRoleKey = process.env["SUPABASE_SERVICE_ROLE_KEY"]?.trim();
  if (!supabaseUrl || !serviceRoleKey) {
    return { ok: false, error: "Server database configuration missing", status: 503 };
  }

  const pack = RAZORPAY_PACKS[params.packId as RazorpayPackId];
  if (!pack) {
    return { ok: false, error: "Invalid credit pack", status: 400 };
  }

  const admin = createClient<Database>(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const reference = `rzp:${params.paymentId}`;

  // Idempotency check: prevent duplicate credits across verify + webhook
  const { data: existing, error: lookupErr } = await admin
    .from("credit_transactions")
    .select("id")
    .eq("reference", reference)
    .maybeSingle();

  if (lookupErr) {
    console.error("Razorpay idempotency lookup failed:", lookupErr.message);
    return { ok: false, error: "Database error", status: 500 };
  }

  const { data: wallet } = await admin
    .from("credit_wallets")
    .select("balance")
    .eq("user_id", params.userId)
    .maybeSingle();

  const currentBalance = wallet?.balance ?? 0;

  if (existing) {
    return { ok: true, duplicate: true, creditsAdded: 0, balance: currentBalance };
  }

  const nextBalance = currentBalance + pack.credits;

  const { error: walletErr } = await admin.from("credit_wallets").upsert(
    {
      user_id: params.userId,
      balance: nextBalance,
      updated_at: new Date().toISOString(),
    },
    { onConflict: "user_id" },
  );

  if (walletErr) {
    console.error("Razorpay wallet credit update failed:", walletErr.message);
    return { ok: false, error: "Could not credit wallet", status: 500 };
  }

  const { error: txErr } = await admin.from("credit_transactions").insert({
    user_id: params.userId,
    amount: pack.credits,
    kind: "purchase",
    description: `Razorpay · ${pack.name} (+${pack.credits} credits)`,
    reference,
  });

  if (txErr) {
    console.error("Razorpay transaction log insert failed:", txErr.message);
  }

  return { ok: true, duplicate: false, creditsAdded: pack.credits, balance: nextBalance };
}
