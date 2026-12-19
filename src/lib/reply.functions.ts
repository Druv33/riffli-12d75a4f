import { createServerFn } from "@tanstack/react-start";
import { z } from "zod";
import { requireSupabaseAuth } from "@/integrations/supabase/auth-middleware";
import { generateReplies } from "./reply.server";
import { refundCredit, reserveCredit } from "./auth-api";

const schema = z.object({
  text: z.string().max(6000),
  image: z
    .string()
    .max(3_000_000)
    .regex(/^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/]+=*$/)
    .optional(),
  platform: z.string().max(40),
  tone: z.string().max(40),
  goal: z.string().max(80),
  language: z.string().max(40),
  length: z.string().max(20),
  emoji: z.string().max(30),
  formality: z.number().min(1).max(5),
  playfulness: z.number().min(1).max(5),
  directness: z.number().min(1).max(5),
  custom: z.string().max(1000).optional(),
  contactContext: z.string().max(1200).optional(),
  reference: z.string().min(8).max(120),
});

export const getReplies = createServerFn({ method: "POST" })
  .middleware([requireSupabaseAuth])
  .inputValidator((d) => {
    const v = schema.parse(d);
    if (!v.text.trim() && !v.image) throw new Error("Add a message or screenshot");
    return v;
  })
  .handler(async ({ data, context }) => {
    const ref = context.userId + ":" + crypto.randomUUID();
    let reservation;
    try {
      reservation = await reserveCredit(context.supabase, context.userId, ref);
    } catch (error) {
      const message = String((error as { message?: string })?.message ?? error);
      const noCredits = /NO_CREDITS|insufficient|not enough|zero credits|out of credits/i.test(
        message,
      );
      return {
        language: "",
        script: "",
        meaning: "",
        summary: "",
        detectedTone: "",
        detectedMood: "",
        nextStep: "",
        suggestions: [],
        error: noCredits
          ? "You're out of credits. Choose a top-up to continue."
          : "Could not verify your credits. Try again.",
        errorCode: noCredits ? ("NO_CREDITS" as const) : ("GENERATION_FAILED" as const),
      };
    }
    let result;
    try {
      result = await generateReplies(data);
    } catch (e) {
      await refundCredit(context.supabase, context.userId, ref);
      throw e;
    }
    if (result.blocked) {
      await refundCredit(context.supabase, context.userId, ref);
      return {
        ...result,
        error: "Riff paused on sensitive content.",
        errorCode: "GENERATION_FAILED" as const,
      };
    }
    if (result.error || !result.suggestions.length) {
      await refundCredit(context.supabase, context.userId, ref);
      return { ...result, errorCode: result.errorCode ?? ("GENERATION_FAILED" as const) };
    }
    return { ...result, creditsRemaining: reservation.balance };
  });
