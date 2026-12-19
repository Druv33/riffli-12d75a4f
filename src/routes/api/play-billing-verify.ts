import { createFileRoute } from "@tanstack/react-router";
import { requireRequestUser } from "@/lib/auth-api";
import {
  PLAY_PACKAGE_NAME,
  PLAY_PACKS,
  grantPlayBillingCredits,
  verifyWithGooglePlayApi,
  type PlayProductId,
} from "@/lib/play-billing.server";

export const Route = createFileRoute("/api/play-billing-verify")({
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

          const body = (await request.json().catch(() => ({}))) as {
            productId?: string;
            purchaseToken?: string;
            orderId?: string;
            packageName?: string;
          };

          if (
            !body ||
            typeof body.productId !== "string" ||
            typeof body.purchaseToken !== "string" ||
            (body.packageName !== undefined && typeof body.packageName !== "string")
          )
            return Response.json({ error: "Invalid product details" }, { status: 400 });
          const productId = body.productId.trim();
          const purchaseToken = (body.purchaseToken || "").trim();
          const orderId = typeof body.orderId === "string" ? body.orderId.trim() : "";
          const packageName = (body.packageName || PLAY_PACKAGE_NAME).trim();

          if (!productId || !Object.hasOwn(PLAY_PACKS, productId)) {
            return Response.json({ error: "Invalid Google Play product ID." }, { status: 400 });
          }

          if (!purchaseToken || purchaseToken.length < 16 || purchaseToken.length > 4096) {
            return Response.json({ error: "Missing or invalid purchase token." }, { status: 400 });
          }

          if (packageName !== PLAY_PACKAGE_NAME) {
            return Response.json({ error: "Package name mismatch." }, { status: 403 });
          }

          const apiCheck = await verifyWithGooglePlayApi({
            userId,
            packageName,
            productId: productId as PlayProductId,
            purchaseToken,
          });

          if (!apiCheck.verified) {
            return Response.json(
              { error: apiCheck.error || "Google Play purchase verification failed." },
              { status: 400 },
            );
          }

          const result = await grantPlayBillingCredits({
            userId,
            productId,
            purchaseToken,
            orderId: orderId || undefined,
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
          console.error(
            "Play Billing verify error:",
            err instanceof Error ? err.message : "unknown",
          );
          return Response.json(
            { error: "Could not verify Google Play purchase." },
            { status: 500 },
          );
        }
      },
    },
  },
});
