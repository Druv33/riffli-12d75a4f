import { createFileRoute } from "@tanstack/react-router";
import { requireRequestUser } from "@/lib/auth-api";
import {
  RAZORPAY_PACKS,
  getRazorpayCredentials,
  razorpayAuthHeader,
  type RazorpayPackId,
} from "@/lib/razorpay.server";

export const Route = createFileRoute("/api/razorpay-order")({
  server: {
    handlers: {
      POST: async ({ request }) => {
        try {
          let userId: string;
          let userEmail = "";
          try {
            const auth = await requireRequestUser(request);
            userId = auth.userId;
            const userResp = await auth.supabase.auth.getUser();
            userEmail = userResp.data?.user?.email || "";
          } catch (authErr) {
            return Response.json(
              { error: authErr instanceof Error ? authErr.message : "Please sign in with Google first." },
              { status: 401 },
            );
          }

          const body = (await request.json().catch(() => ({}))) as {
            packId?: string;
            currency?: string;
            channel?: string;
          };

          const packId = (body.packId || "").trim() as RazorpayPackId;
          const pack = RAZORPAY_PACKS[packId];
          if (!pack) {
            return Response.json({ error: "Invalid credit pack selected." }, { status: 400 });
          }

          const creds = getRazorpayCredentials();
          if (!creds) {
            return Response.json(
              { error: "Payments are being configured. Please add RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET in Cloud Secrets." },
              { status: 503 },
            );
          }

          const currency = body.currency === "USD" ? "USD" : "INR";
          const amount = currency === "USD" ? pack.usdCents : pack.inrPaise;
          const authHeader = razorpayAuthHeader(creds.keyId, creds.keySecret);
          const origin = new URL(request.url).origin;
          const notes = {
            user_id: userId,
            pack_id: pack.id,
            credits: String(pack.credits),
          };

          // On Android app, prefer Razorpay Hosted Payment Link so Chrome launches native UPI apps cleanly
          if (body.channel === "android") {
            const linkResp = await fetch("https://api.razorpay.com/v1/payment_links", {
              method: "POST",
              headers: {
                "Content-Type": "application/json",
                Authorization: authHeader,
              },
              body: JSON.stringify({
                amount,
                currency,
                description: `Riffli ${pack.name} (${pack.credits} credits)`,
                ...(userEmail ? { customer: { email: userEmail } } : {}),
                notify: {
                  sms: false,
                  email: Boolean(userEmail),
                },
                notes,
                callback_url: `${origin}/pro?paid=1`,
                callback_method: "get",
              }),
            });

            if (linkResp.ok) {
              const linkData = (await linkResp.json().catch(() => ({}))) as {
                short_url?: string;
                id?: string;
              };
              if (linkData.short_url) {
                return Response.json({
                  mode: "link",
                  checkoutUrl: linkData.short_url,
                  paymentLinkId: linkData.id,
                });
              }
            }
          }

          // Standard Razorpay Order (Web Checkout modal + Android fallback)
          const receipt = `rf_${pack.id}_${Date.now().toString(36)}`.slice(0, 40);
          const orderResp = await fetch("https://api.razorpay.com/v1/orders", {
            method: "POST",
            headers: {
              "Content-Type": "application/json",
              Authorization: authHeader,
            },
            body: JSON.stringify({
              amount,
              currency,
              receipt,
              notes,
            }),
          });

          if (!orderResp.ok) {
            console.error("Razorpay order creation failed with HTTP", orderResp.status);
            return Response.json(
              { error: "Unable to start Razorpay checkout right now. Please try again." },
              { status: 502 },
            );
          }

          const order = (await orderResp.json()) as {
            id?: string;
            amount?: number;
            currency?: string;
          };

          if (!order.id) {
            return Response.json({ error: "Payment provider did not return an order ID." }, { status: 502 });
          }

          return Response.json({
            mode: "checkout",
            keyId: creds.keyId,
            orderId: order.id,
            amount: order.amount ?? amount,
            currency: order.currency ?? currency,
            packId: pack.id,
            packName: pack.name,
            credits: pack.credits,
            userEmail,
          });
        } catch (err) {
          console.error("Razorpay order error:", err instanceof Error ? err.message : "unknown");
          return Response.json({ error: "Payment request failed." }, { status: 500 });
        }
      },
    },
  },
});
