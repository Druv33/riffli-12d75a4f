import { createFileRoute } from "@tanstack/react-router";
import { requireRequestUser } from "@/lib/auth-api";
import {
  getRazorpayCredentials,
  grantRazorpayCredits,
  razorpayAuthHeader,
  verifyRazorpayPaymentSignature,
} from "@/lib/razorpay.server";

export const Route = createFileRoute("/api/razorpay-verify")({
  server: {
    handlers: {
      POST: async ({ request }) => {
        try {
          let userId: string;
          try {
            const auth = await requireRequestUser(request);
            userId = auth.userId;
          } catch (authErr) {
            return Response.json(
              { error: authErr instanceof Error ? authErr.message : "Please sign in first." },
              { status: 401 },
            );
          }

          const creds = getRazorpayCredentials();
          if (!creds) {
            return Response.json({ error: "Payment server not configured." }, { status: 503 });
          }

          const body = (await request.json().catch(() => ({}))) as {
            razorpay_order_id?: string;
            razorpay_payment_id?: string;
            razorpay_signature?: string;
          };

          const orderId = (body.razorpay_order_id || "").trim();
          const paymentId = (body.razorpay_payment_id || "").trim();
          const signature = (body.razorpay_signature || "").trim();

          if (!orderId || !paymentId || !signature) {
            return Response.json({ error: "Missing payment verification fields." }, { status: 400 });
          }

          const valid = verifyRazorpayPaymentSignature(orderId, paymentId, signature, creds.keySecret);
          if (!valid) {
            return Response.json({ error: "Invalid payment signature." }, { status: 400 });
          }

          // Fetch authoritative order notes from Razorpay so pack_id and user_id cannot be forged
          const orderResp = await fetch(`https://api.razorpay.com/v1/orders/${encodeURIComponent(orderId)}`, {
            headers: {
              Authorization: razorpayAuthHeader(creds.keyId, creds.keySecret),
            },
          });

          if (!orderResp.ok) {
            console.error("Razorpay order fetch failed during verify:", orderResp.status);
            return Response.json({ error: "Could not verify order with Razorpay." }, { status: 502 });
          }

          const order = (await orderResp.json()) as {
            notes?: Record<string, string>;
          };

          const orderUserId = (order.notes?.["user_id"] || "").trim();
          const packId = (order.notes?.["pack_id"] || "").trim();

          if (!orderUserId || orderUserId !== userId || !packId) {
            return Response.json({ error: "Order does not match signed-in account." }, { status: 403 });
          }

          const result = await grantRazorpayCredits({
            userId,
            packId,
            paymentId,
          });

          if (!result.ok) {
            return Response.json({ error: result.error }, { status: result.status });
          }

          return Response.json({
            ok: true,
            duplicate: result.duplicate,
            creditsAdded: result.creditsAdded,
            balance: result.balance,
          });
        } catch (err) {
          console.error("Razorpay verify error:", err instanceof Error ? err.message : "unknown");
          return Response.json({ error: "Payment verification failed." }, { status: 500 });
        }
      },
    },
  },
});
