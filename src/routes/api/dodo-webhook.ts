import { createFileRoute } from "@tanstack/react-router";
import { createClient } from "@supabase/supabase-js";
import { createHmac, timingSafeEqual } from "node:crypto";
import type { Database } from "@/integrations/supabase/types";

const PACK_CREDITS: Record<string, { credits: number; name: string }> = {
  starter: { credits: 150, name: "Starter Pack" },
  pro: { credits: 500, name: "Pro Pack" },
};

function verifyStandardWebhook(rawBody: string, headers: Headers, secret: string): boolean {
  const webhookId = headers.get("webhook-id") || "";
  const webhookTimestamp = headers.get("webhook-timestamp") || "";
  const webhookSignature = headers.get("webhook-signature") || "";
  if (!webhookId || !webhookTimestamp || !webhookSignature) return false;

  const tsNum = Number(webhookTimestamp);
  if (!Number.isFinite(tsNum)) return false;
  const nowSec = Math.floor(Date.now() / 1000);
  if (Math.abs(nowSec - tsNum) > 300) return false;

  const cleanSecret = secret.startsWith("whsec_") ? secret.slice(6) : secret;
  const keyBytes = Buffer.from(cleanSecret, "base64");
  const signedPayload = `${webhookId}.${webhookTimestamp}.${rawBody}`;
  const expected = createHmac("sha256", keyBytes).update(signedPayload).digest("base64");
  const expectedBuf = Buffer.from(expected);

  const signatures = webhookSignature.split(" ");
  for (const part of signatures) {
    const [, sig] = part.split(",");
    if (!sig) continue;
    const sigBuf = Buffer.from(sig);
    if (sigBuf.length === expectedBuf.length && timingSafeEqual(sigBuf, expectedBuf)) {
      return true;
    }
  }
  return false;
}

export const Route = createFileRoute("/api/dodo-webhook")({
  server: {
    handlers: {
      POST: async ({ request }) => {
        const webhookSecret = process.env["DODO_WEBHOOK_SECRET"]?.trim();
        const supabaseUrl = process.env["SUPABASE_URL"]?.trim();
        const serviceRoleKey = process.env["SUPABASE_SERVICE_ROLE_KEY"]?.trim();

        if (!webhookSecret || !supabaseUrl || !serviceRoleKey) {
          console.error("Dodo webhook missing required server secrets.");
          return Response.json({ error: "Webhook not configured" }, { status: 503 });
        }

        const rawBody = await request.text();
        if (!verifyStandardWebhook(rawBody, request.headers, webhookSecret)) {
          return Response.json({ error: "Invalid webhook signature" }, { status: 401 });
        }

        let event: {
          type?: string;
          data?: {
            payment_id?: string;
            status?: string;
            metadata?: Record<string, string>;
            product_cart?: Array<{ product_id?: string }>;
          };
        };
        try {
          event = JSON.parse(rawBody);
        } catch {
          return Response.json({ error: "Invalid JSON payload" }, { status: 400 });
        }

        if (event.type !== "payment.succeeded") {
          return Response.json({ ok: true, ignored: event.type || "unknown" });
        }

        const paymentId = event.data?.payment_id?.trim() || "";
        const meta = event.data?.metadata || {};
        const userId = (meta["user_id"] || "").trim();
        const packId = (meta["pack_id"] || "").trim();

        let pack = PACK_CREDITS[packId];
        if (!pack && event.data?.product_cart?.[0]?.product_id) {
          const pid = event.data.product_cart[0].product_id;
          if (pid === process.env["DODO_PRODUCT_STARTER"]?.trim()) pack = PACK_CREDITS["starter"];
          else if (pid === process.env["DODO_PRODUCT_PRO"]?.trim()) pack = PACK_CREDITS["pro"];
        }

        if (!paymentId || !userId || !pack) {
          console.error("Dodo webhook missing paymentId, userId, or valid pack.");
          return Response.json({ error: "Missing payment metadata" }, { status: 400 });
        }

        const admin = createClient<Database>(supabaseUrl, serviceRoleKey, {
          auth: { persistSession: false, autoRefreshToken: false },
        });

        const reference = `dodo:${paymentId}`;

        // Idempotency check: prevent duplicate credit grants on webhook retries
        const { data: existing, error: lookupErr } = await admin
          .from("credit_transactions")
          .select("id")
          .eq("reference", reference)
          .maybeSingle();

        if (lookupErr) {
          console.error("Webhook idempotency lookup failed:", lookupErr.message);
          return Response.json({ error: "Database error" }, { status: 500 });
        }
        if (existing) {
          return Response.json({ ok: true, duplicate: true });
        }

        const { data: wallet } = await admin
          .from("credit_wallets")
          .select("balance")
          .eq("user_id", userId)
          .maybeSingle();

        const currentBalance = wallet?.balance ?? 0;
        const nextBalance = currentBalance + pack.credits;

        const { error: walletErr } = await admin.from("credit_wallets").upsert(
          {
            user_id: userId,
            balance: nextBalance,
            updated_at: new Date().toISOString(),
          },
          { onConflict: "user_id" },
        );

        if (walletErr) {
          console.error("Wallet credit update failed:", walletErr.message);
          return Response.json({ error: "Could not credit wallet" }, { status: 500 });
        }

        const { error: txErr } = await admin.from("credit_transactions").insert({
          user_id: userId,
          amount: pack.credits,
          kind: "purchase",
          description: `Dodo Payments · ${pack.name} (+${pack.credits} credits)`,
          reference,
        });

        if (txErr) {
          console.error("Transaction log insert failed:", txErr.message);
        }

        return Response.json({ ok: true, creditsAdded: pack.credits, balance: nextBalance });
      },
    },
  },
});
