import { z } from "zod";
import { generateReplies } from "./reply.server";
import { refundCredit, requireRequestUser, reserveCredit, SessionError } from "./auth-api";

const reference = z.string().min(8).max(120);
const save = z.object({
  operation: z.literal("save"),
  text: z.string().trim().min(1).max(16000),
  label: z.string().trim().min(1).max(60),
});
const generation = z
  .object({
    operation: z.literal("generate").default("generate"),
    text: z.string().max(9000).default(""),
    mode: z.enum(["reply", "assistant"]).default("reply"),
    images: z
      .array(
        z
          .string()
          .max(450000)
          .regex(/^data:image\/(?:jpg|png|jpeg|webp);base64,[a-zA-Z0-9+/]+=*$/),
      )
      .max(4)
      .optional(),
    locale: z.string().max(60).optional(),
    length: z.enum(["Short", "Medium", "Detailed"]).default("Short"),
    tone: z.string().max(40).default("Auto"),
    language: z.string().max(40).default("Auto"),
    platform: z.string().max(120).default("Chat app"),
    goal: z.string().max(2400).default("Reply to a message"),
    custom: z.string().max(2400).optional(),
    previous: z.string().max(3600).optional(),
    research: z.boolean().default(false),
    interests: z.string().max(350).optional(),
    albumReview: z.boolean().default(false),
    imagePrompt: z.boolean().default(false),
    quick: z.boolean().default(false),
    reference,
  })
  .refine((d) => !!(d.text.trim() || d.custom?.trim() || d.images?.length));

function failure(status: number, errorCode: string, error: string) {
  return Response.json({ errorCode, error }, { status, headers: { "Cache-Control": "no-store" } });
}

export async function handleNativeRequest(request: Request) {
  let auth;
  try {
    auth = await requireRequestUser(request);
  } catch (e) {
    return e instanceof SessionError
      ? failure(401, "AUTH", "Open Riffli to renew your Google session.")
      : failure(503, "ACCOUNT", "Account service unavailable. Try again.");
  }
  const { supabase, userId } = auth;
  const raw = await request.json().catch(() => null);
  if (raw && raw.action === "save" && !raw.operation) {
    raw.operation = "save";
    raw.label = raw.label || "Saved";
  }
  const parsed = z.union([save, generation]).safeParse(raw);
  if (!parsed.success) return failure(400, "INVALID_INPUT", "Check the request or try less text.");
  const d = parsed.data;
  if (d.operation === "save") {
    try {
      const { error } = await supabase
        .from("saved_replies")
        .insert({ user_id: userId, label: d.label, text: d.text });
      if (!error) return Response.json({ saved: true, ok: true });
    } catch {
      /* retain the card for a retry */
    }
    return failure(503, "SAVE_FAILED", "Could not save. Please try again.");
  }
  if (
    d.albumReview &&
    (d.mode !== "assistant" || (d.images?.length ?? 0) < 2 || d.research || d.imagePrompt)
  )
    return failure(400, "INVALID_INPUT", "Select two to four photos to compare.");
  if (d.research && (!d.custom?.trim() || d.mode !== "assistant" || d.quick))
    return failure(400, "INVALID_INPUT", "Type a public research question.");
  if (d.imagePrompt && !d.images?.length)
    return failure(400, "INVALID_INPUT", "Add a screenshot to make an image prompt.");
  if (!d.reference.startsWith(userId + ":"))
    return failure(400, "INVALID_REFERENCE", "Account changed. Reopen Riff.");
  let reservation;
  try {
    reservation = await reserveCredit(supabase, userId, d.reference);
  } catch (e) {
    const message = typeof e === "object" && e && "message" in e ? String(e.message) : String(e);
    return message.includes("NO_CREDITS")
      ? failure(402, "NO_CREDITS", "Your Riffli balance is empty. Open your wallet.")
      : failure(503, "WALLET", "Could not check your Riffli wallet.");
  }
  let error = "Cloud AI could not finish the request.";
  try {
    const r = await generateReplies({
      ...d,
      length: d.mode === "assistant" ? "Detailed" : d.length,
      emoji: "Match conversation",
      formality: 2,
      playfulness: 3,
      directness: 3,
    });
    if (!r.error && r.suggestions.length) {
      return Response.json(
        { ...r, creditsRemaining: reservation.balance },
        { headers: { "Cache-Control": "no-store" } },
      );
    }
    if (r.error) error = r.error;
  } catch {
    /* Always release the reservation when inference throws. */
  }
  try {
    await refundCredit(supabase, userId, d.reference);
  } catch {
    return failure(
      503,
      "REFUND_PENDING",
      "Could not confirm the refund. Check your wallet before retrying.",
    );
  }
  return failure(502, "GENERATION_FAILED", error);
}
