import { createFileRoute } from "@tanstack/react-router";
import {
  getRazorpayWebhookSecret,
  grantRazorpayCredits,
  verifyRazorpayWebhookSignature,
} from "@/lib/razorpay.server";

interface RazorpayWebhookPayload {
  event?: string;
  payload?: {
    payment?: {
      entity?: {
        id?: string;
        status?: string;
        notes?: Record<string, string>;
      };
    };
    order?: {
      entity?: {
        id?: string;
        notes?: Record<string, string>;
      };
    };
    payment_link?: {
      entity?: {
        id?: string;
        notes?: Record<string, string>;
      };
    };
  };
}

export const Route = createFileRoute("/api/razorpay-webhook")({
  server: {
    handlers: {
      POST: async ({ request }) => {
        const webhookSecret = getRazorpayWebhookSecret();
        if (!webhookSecret) {
          console.error("Razorpay webhook missing RAZORPAY_WEBHOOK_SECRET.");
          return Response.json({ error: "Webhook not configured" }, { status: 503 });
        }

        const rawBody = await request.text();
        const signature = request.headers.get("x-razorpay-signature") || "";

        if (!verifyRazorpayWebhookSignature(rawBody, signature, webhookSecret)) {
          return Response.json({ error: "Invalid webhook signature" }, { status: 401 });
        }

        let body: RazorpayWebhookPayload;
        try {
          body = JSON.parse(rawBody) as RazorpayWebhookPayload;
        } catch {
          return Response.json({ error: "Invalid JSON payload" }, { status: 400 });
        }

        const eventName = body.event || "";
        if (
          eventName !== "payment.captured" &&
          eventName !== "order.paid" &&
          eventName !== "payment_link.paid"
        ) {
          return Response.json({ ok: true, ignored: eventName || "unknown" });
        }

        const paymentEntity = body.payload?.payment?.entity;
        const orderEntity = body.payload?.order?.entity;
        const linkEntity = body.payload?.payment_link?.entity;

        const paymentId = (paymentEntity?.id || "").trim();
        const notes = {
          ...(linkEntity?.notes || {}),
          ...(orderEntity?.notes || {}),
          ...(paymentEntity?.notes || {}),
        };

        const userId = (notes["user_id"] || "").trim();
        const packId = (notes["pack_id"] || "").trim();

        if (!paymentId || !userId || !packId) {
          console.error("Razorpay webhook missing paymentId, userId, or packId.");
          return Response.json({ error: "Missing payment metadata" }, { status: 400 });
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
      },
    },
  },
});
