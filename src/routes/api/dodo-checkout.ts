import { createFileRoute } from "@tanstack/react-router";
import { z } from "zod";
import { requireRequestUser } from "@/lib/auth-api";

const PACKS = {
  starter: { name: "Starter Pack", credits: 150, inr: 149, usd: 1.99, envVar: "DODO_PRODUCT_STARTER" },
  pro: { name: "Pro Pack", credits: 500, inr: 399, usd: 4.99, envVar: "DODO_PRODUCT_PRO" },
} as const;

const reqSchema = z.object({
  packId: z.enum(["starter", "pro"]),
  currency: z.enum(["INR", "USD"]).optional(),
});

export const Route = createFileRoute("/api/dodo-checkout")({
  server: {
    handlers: {
      POST: async ({ request }) => {
        try {
          const { supabase, userId } = await requireRequestUser(request);
          const raw = await request.json().catch(() => null);
          const parsed = reqSchema.safeParse(raw);
          if (!parsed.success) {
            return Response.json({ error: "Invalid credit pack selected" }, { status: 400 });
          }

          const pack = PACKS[parsed.data.packId];
          const apiKey = process.env["DODO_PAYMENTS_API_KEY"]?.trim();
          const productId = process.env[pack.envVar]?.trim();
          if (!apiKey || !productId) {
            return Response.json(
              { error: "Payments are being configured. Please add Dodo Payments keys in Cloud Secrets." },
              { status: 503 },
            );
          }

          const envMode = (process.env["DODO_PAYMENTS_ENVIRONMENT"] || "live_mode").trim().toLowerCase();
          const dodoBase = envMode === "test_mode" ? "https://test.dodopayments.com" : "https://live.dodopayments.com";

          const { data: userData } = await supabase.auth.getUser();
          const email = userData.user?.email || undefined;
          const name =
            (userData.user?.user_metadata?.["full_name"] as string | undefined) ||
            (email ? email.split("@")[0] : "Riffli User");

          const origin = new URL(request.url).origin;
          const returnUrl = `${origin}/pro?paid=1&pack=${parsed.data.packId}`;

          const payload: Record<string, unknown> = {
            product_cart: [{ product_id: productId, quantity: 1 }],
            return_url: returnUrl,
            metadata: {
              user_id: userId,
              pack_id: parsed.data.packId,
              credits: String(pack.credits),
            },
          };
          if (email) {
            payload["customer"] = { email, name };
          }
          if (parsed.data.currency) {
            payload["billing_currency"] = parsed.data.currency;
          }

          const resp = await fetch(`${dodoBase}/checkouts`, {
            method: "POST",
            headers: {
              "Content-Type": "application/json",
              Authorization: `Bearer ${apiKey}`,
            },
            body: JSON.stringify(payload),
          });

          if (!resp.ok) {
            console.error("Dodo checkout creation failed with HTTP", resp.status);
            return Response.json({ error: "Could not start checkout right now. Please try again." }, { status: 502 });
          }

          const data = (await resp.json()) as { checkout_url?: string; session_id?: string };
          if (!data.checkout_url) {
            return Response.json({ error: "Payment link unavailable. Try again." }, { status: 502 });
          }

          return Response.json({ checkoutUrl: data.checkout_url, sessionId: data.session_id || "" });
        } catch (error) {
          return Response.json(
            { error: error instanceof Error ? error.message : "Sign in required" },
            { status: 401 },
          );
        }
      },
    },
  },
});
