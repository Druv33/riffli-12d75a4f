import { createServerFn } from "@tanstack/react-start";
import { isAssistantGoal } from "./task-mode";
import { z } from "zod";
import { requireSupabaseAuth } from "@/integrations/supabase/auth-middleware";
import { generateReplies } from "./reply.server";
import { refundCredit, reserveCredit } from "./auth-api";

const schema = z.object({
  text: z.string().max(6000),
  image: z.string().max(8_000_000).optional(),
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
  .validator((d) => {
    const v = schema.parse(d);
    if (v.goal === "Image to prompt" && !v.image) throw new Error("Add an image first");
    if (v.goal === "Research the web" && (!v.text.trim() || v.image))
      throw new Error("Type a public query without a screenshot");
    if (!v.text.trim() && !v.image) throw new Error("Add a message or screenshot");
    return v;
  })
  .handler(async ({ data, context }) => {
    if (!data.reference.startsWith(context.userId + ":"))
      throw new Error("Account changed. Reopen Riffli.");
    let reservation;
    try {
      reservation = await reserveCredit(context.supabase, context.userId, data.reference);
    } catch (error) {
      const message =
        error && typeof error === "object" && "message" in error
          ? String(error.message)
          : String(error);
      const noCredits = message.includes("NO_CREDITS");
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
    const assistant = isAssistantGoal(data.goal);
    let result;
    try {
      result = await generateReplies({
        ...data,
        mode: assistant ? "assistant" : "reply",
        quick: assistant && data.goal !== "Ask anything",
        custom: assistant
          ? [data.goal === "Ask anything" ? data.text : data.goal + "\n" + data.text, data.custom]
              .filter(Boolean)
              .join("\n")
          : data.custom,
      });
    } catch {
      await refundCredit(context.supabase, context.userId, data.reference);
      throw new Error("Could not generate a result. Your credit was returned.");
    }
    if (result.error || !result.suggestions.length) {
      await refundCredit(context.supabase, context.userId, data.reference);
      return { ...result, errorCode: result.errorCode ?? ("GENERATION_FAILED" as const) };
    }
    return { ...result, creditsRemaining: reservation.balance };
  });
