import { createFileRoute } from "@tanstack/react-router";
import { z } from "zod";
import { generateReplies } from "@/lib/reply.server";
import { refundCredit, requireRequestUser, reserveCredit } from "@/lib/auth-api";

// Native bubble: bearer-authenticated, account-credit verified, capped input.
const body = z.object({
  text: z.string().min(1).max(5000),
  tone: z.string().max(40).default("Auto"),
  language: z.string().max(40).default("Auto"),
  platform: z.string().max(80).default("Chat app"),
  goal: z.string().max(80).default("Reply to a message"),
  custom: z.string().max(800).optional(),
  contactContext: z.string().max(1000).optional(),
  reference: z.string().min(8).max(120),
});

export const Route = createFileRoute("/api/reply")({
  server: { handlers: { POST: async ({ request }) => {
    try {
      const { supabase, userId } = await requireRequestUser(request);
      const parsed = body.safeParse(await request.json().catch(() => null));
      if (!parsed.success) return Response.json({ error: "Invalid request" }, { status: 400 });
      const d = parsed.data;
      let reservation;
      try { reservation = await reserveCredit(supabase, userId, d.reference); }
      catch (error) {
        const noCredits = (error instanceof Error ? error.message : String(error)).includes("NO_CREDITS");
        return Response.json({ error: noCredits ? "You're out of credits. Open Riffli for a top-up." : "Could not verify credits", errorCode: noCredits ? "NO_CREDITS" : "GENERATION_FAILED" }, { status: noCredits ? 402 : 503 });
      }
      const r = await generateReplies({ ...d, length: "Short", emoji: "Match conversation", formality: 2, playfulness: 3, directness: 3 });
      if (r.error || !r.suggestions.length) {
        await refundCredit(supabase, userId, d.reference);
        return Response.json({ ...r, error: r.error || "No result—your credit was refunded" }, { status: 502 });
      }
      return Response.json({ ...r, creditsRemaining: reservation.balance });
    } catch (error) {
      return Response.json({ error: error instanceof Error ? error.message : "Sign in required", errorCode: "AUTH" }, { status: 401 });
    }
  } } },
});
