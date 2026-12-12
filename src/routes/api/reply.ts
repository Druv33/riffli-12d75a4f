import { createFileRoute } from "@tanstack/react-router";
import { z } from "zod";
import { generateReplies } from "@/lib/reply.server";
import { refundCredit, requireRequestUser, reserveCredit } from "@/lib/auth-api";

// Native bubble: bearer-authenticated, account-credit verified, supports Reply (3 options) & Assistant (4-frame visual analysis + device actions).
const body = z.object({
  text: z.string().max(9000).default(""),
  mode: z.enum(["reply", "assistant"]).default("reply"),
  images: z.array(z.string().max(450000)).max(4).optional(),
  interactiveElements: z.string().max(6000).optional(),
  customApiKey: z.string().max(200).optional(),
  tone: z.string().max(40).default("Auto"),
  language: z.string().max(40).default("Auto"),
  platform: z.string().max(80).default("Chat app"),
  goal: z.string().max(120).default("Reply to a message"),
  custom: z.string().max(1200).optional(),
  contactContext: z.string().max(1000).optional(),
  reference: z.string().min(8).max(120),
}).refine((d) => d.text.trim().length > 0 || (d.custom && d.custom.trim().length > 0) || (d.images && d.images.length > 0) || (d.interactiveElements && d.interactiveElements.trim().length > 0), {
  message: "Provide screen text, a command, or a screenshot",
});

export const Route = createFileRoute("/api/reply")({
  server: { handlers: { POST: async ({ request }) => {
    try {
      const { supabase, userId } = await requireRequestUser(request);
      const rawJson = await request.json().catch(() => null);
      if (rawJson && typeof rawJson === "object" && (rawJson as Record<string, unknown>)["action"] === "save") {
        const textVal = String((rawJson as Record<string, unknown>)["text"] ?? "").trim();
        const labelVal = String((rawJson as Record<string, unknown>)["label"] ?? "Saved").trim().slice(0, 60) || "Saved";
        if (!textVal) return Response.json({ error: "Nothing to save" }, { status: 400 });
        const { error } = await supabase.from("saved_replies").insert({ user_id: userId, text: textVal.slice(0, 4000), label: labelVal });
        if (error) return Response.json({ error: error.message }, { status: 500 });
        return Response.json({ ok: true });
      }
      const parsed = body.safeParse(rawJson);
      if (!parsed.success) return Response.json({ error: "Invalid request" }, { status: 400 });
      const d = parsed.data;
      let reservation;
      try { reservation = await reserveCredit(supabase, userId, d.reference); }
      catch (error) {
        const noCredits = (error instanceof Error ? error.message : String(error)).includes("NO_CREDITS");
        return Response.json({ error: noCredits ? "You're out of credits. Open Riffli for a top-up." : "Could not verify credits", errorCode: noCredits ? "NO_CREDITS" : "GENERATION_FAILED" }, { status: noCredits ? 402 : 503 });
      }
      const r = await generateReplies({
        ...d,
        length: d.mode === "assistant" ? "Detailed" : "Short",
        emoji: "Match conversation",
        formality: 2,
        playfulness: 3,
        directness: 3,
      });
      if (r.error || !r.suggestions.length) {
        await refundCredit(supabase, userId, d.reference);
        return Response.json({
          error: r.error || "No result—your credit was refunded",
          errorCode: r.errorCode || "GENERATION_FAILED",
        }, { status: 502 });
      }
      return Response.json({ ...r, creditsRemaining: reservation.balance });
    } catch (error) {
      return Response.json({ error: error instanceof Error ? error.message : "Sign in required", errorCode: "AUTH" }, { status: 401 });
    }
  } } },
});
