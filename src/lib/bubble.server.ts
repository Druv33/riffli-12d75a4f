import { transcribeAudio } from "./gemini.server";
import { z } from "zod";
import { requireRequestUser, reserveCredits, refundCredits } from "./auth-api";
import { generateReplies, computeAssistantCreditCost } from "./reply.server";
import { analyzeImageRequest, generateAssistantImage } from "./image-gen.server";

const img = z
  .string()
  .max(1_500_000)
  .regex(/^data:image\/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/]+=*$/);
const task = z.object({
  replyContext: z.enum(["chat", "post", "draft", "note", "email"]).default("chat"),
  mode: z.enum(["assistant", "reply"]),
  draftKind: z.enum(["gmail", "whatsapp"]).optional(),
  text: z.string().max(9000).default(""),
  images: z.array(img).max(4).optional(),
  attachment: img.optional(),
  platform: z.string().max(180).default("Android"),
  language: z.string().max(40).default("Auto"),
  replyStyle: z.string().max(800).optional(),
  replyLength: z.string().max(40).optional(),
  emojiStyle: z.string().max(40).optional(),
  tone: z.string().max(40).default("Auto"),
  goal: z.string().max(1200).default("Reply to a message"),
  custom: z.string().max(1600).default(""),
  autoMemory: z.boolean().default(false),
  contactContext: z.string().max(1200).optional(),
  formality: z.number().min(1).max(5).optional(),
  directness: z.number().min(1).max(5).optional(),
  playfulness: z.number().min(1).max(5).optional(),
  previousSteps: z.string().max(1200).optional(),
  stepNumber: z.number().int().min(1).max(15).optional(),
});
const fail = (status: number, error: string, errorCode = "GENERATION_FAILED", extra = {}) =>
  Response.json(
    { error, errorCode, ...extra },
    { status, headers: { "Cache-Control": "no-store" } },
  );
const topUp = (cost: number, balance?: number) =>
  fail(402, "This task needs " + cost + (cost === 1 ? " credit." : " credits."), "NO_CREDITS", {
    requiredCredits: cost,
    creditsRemaining: balance,
  });
const unavailable = () => fail(503, "Could not verify your credits. Check your connection.");
const ok = (v: unknown) => Response.json(v, { headers: { "Cache-Control": "no-store" } });
// A non-personal deployment probe. This intentionally says nothing about provider keys.
export function bubbleProtocol() {
  return ok({
    product: "riffli",
    protocol: 30,
    version: "3.0.14",
    features: ["balance", "transcribe", "attachment", "post", "draft", "charge", "composer", "device-v1", "email", "skydive"],
  });
}
export async function handleBubble(request: Request) {
  let auth: Awaited<ReturnType<typeof requireRequestUser>>;
  try {
    auth = await requireRequestUser(request);
  } catch {
    return fail(401, "Sign in again to continue.", "AUTH");
  }
  const { supabase, userId } = auth;
  if (Number(request.headers.get("content-length")) > 6_600_000)
    return fail(413, "Request too large.");
  const raw = await request.json().catch(() => null);
  if (!raw || typeof raw !== "object" || Array.isArray(raw))
    return fail(400, "Send a JSON command from Riffli.", "BAD_JSON");
  if (raw.action === "save") {
    if (typeof raw.text !== "string" || !raw.text.trim()) return fail(400, "Nothing to save.");
    const { error } = await supabase.from("saved_replies").insert({
      user_id: userId,
      text: raw.text.trim().slice(0, 4000),
      label: String(raw.label || "Saved").slice(0, 60),
    });
    return error ? fail(503, "Could not save.") : ok({ ok: true });
  }
  const memoryCommand =
    raw.mode === "assistant" &&
    !raw.draftKind &&
    typeof raw.custom === "string" &&
    !raw.attachment &&
    !raw.action
      ? /^(?:remember that |remember my |remember: |yaad rakho |याद रखो )(.{3,390})$/iu.exec(
          raw.custom.trim(),
        )
      : null;
  // Device reservations use a separate receipt namespace. A device cancellation can
  // only reverse its own reservation, never an AI request, purchase or another wallet.
  if (raw.action === "device.release") {
    if (typeof raw.ticket !== "string" || !z.string().uuid().safeParse(raw.ticket).success)
      return fail(400, "Invalid device receipt.");
    const { data, error } = await supabase.rpc("refund_riffli_credit", {
      p_reference: userId + ":device:" + raw.ticket,
    });
    if (error || !Number.isSafeInteger(data) || data < 0) return unavailable();
    return ok({ ok: true, creditsRemaining: data });
  }
  if (raw.action === "device.reserve" || raw.action === "charge") {
    try {
      const ticket = raw.action === "device.reserve" ? crypto.randomUUID() : undefined;
      const ref = userId + ":" + (ticket ? "device:" + ticket : crypto.randomUUID());
      const { balance } = await reserveCredits(supabase, userId, ref, 1);
      return ok({ ok: true, ticket, creditsUsed: 1, creditsRemaining: balance });
    } catch (e) {
      return /NO_CREDITS|insufficient|not enough|zero credits|out of credits/i.test(
        String((e as { message?: string })?.message ?? e),
      )
        ? topUp(1, 0)
        : unavailable();
    }
  }
  if (raw.action === "balance" || raw.action === "transcribe" || memoryCommand) {
    const { data, error } = await supabase
      .from("credit_wallets")
      .select("balance")
      .eq("user_id", userId)
      .maybeSingle();
    if (error || !data || !Number.isSafeInteger(data.balance)) return unavailable();
    if (data.balance <= 0) return topUp(1, 0);
    if (memoryCommand) {
      if (!raw.autoMemory)
        return fail(400, "Memory is disabled. Enable it in Riffli to save a preference.");
      const note = memoryCommand[1]!.trim();
      if (
        /(?:password|otp|cvv|secret|bank|credit card|pin code|auth token|@|https?:|\d{5,})/i.test(
          note,
        )
      )
        return fail(400, "Keep passwords, identifiers and payment information out of memory.");
      const { data: existing, error: readError } = await supabase
        .from("contacts")
        .select("id,notes")
        .eq("user_id", userId)
        .eq("name", "Riff Memory")
        .maybeSingle();
      if (readError) return fail(503, "Couldn’t check your saved preferences.");
      const notes = [...new Set([...(existing?.notes ?? "").split("\n").filter(Boolean), note])]
        .join("\n")
        .slice(-900);
      const { error: saveError } = existing
        ? await supabase
            .from("contacts")
            .update({ notes })
            .eq("user_id", userId)
            .eq("id", existing.id)
        : await supabase
            .from("contacts")
            .insert({ user_id: userId, name: "Riff Memory", notes, role: "Other" });
      if (saveError) return fail(503, "Couldn’t save the preference.");
      return ok({
        creditsRemaining: data.balance,
        creditsUsed: 0,
        suggestions: [
          {
            label: "Memory",
            text: "Saved in Saved → People & memory → Riff Memory. Say “use my preferences” to apply it.",
          },
        ],
      });
    }
    if (raw.action === "balance") return ok({ verified: true, creditsRemaining: data.balance });
    if (
      typeof raw.wav !== "string" ||
      raw.wav.length > 700000 ||
      raw.wav.length < 6460 ||
      raw.wav.length % 4 !== 0 ||
      !/^UklGR[A-Za-z0-9+/]+=*$/.test(raw.wav)
    )
      return fail(400, "Invalid audio");
    let decoded: string;
    try {
      decoded = atob(raw.wav);
    } catch {
      return fail(400, "Invalid audio");
    }
    try {
      const bytes = Uint8Array.from(decoded, (ch) => ch.charCodeAt(0));
      const v = new DataView(bytes.buffer);
      if (
        bytes.length < 4844 ||
        v.getUint32(0) !== 0x52494646 ||
        v.getUint32(4, true) !== bytes.length - 8 ||
        v.getUint32(12) !== 0x666d7420 ||
        v.getUint32(36) !== 0x64617461 ||
        v.getUint32(8) !== 0x57415645 ||
        v.getUint32(16, true) !== 16 ||
        v.getUint32(28, true) !== 32000 ||
        v.getUint16(32, true) !== 2 ||
        bytes.length % 2 !== 0 ||
        v.getUint16(20, true) !== 1 ||
        v.getUint16(22, true) !== 1 ||
        v.getUint32(24, true) !== 16000 ||
        v.getUint16(34, true) !== 16 ||
        v.getUint32(40, true) !== bytes.length - 44
      )
        return fail(400, "Bad audio format");
      for (let attempt = 0; attempt < 2; attempt++) {
        try {
          const text = await transcribeAudio(raw.wav);
          if (!text)
            return fail(422, "No words detected. Speak clearly and try again.", "NO_SPEECH");
          return ok({ text, creditsRemaining: data.balance });
        } catch (e) {
          if (
            [400, 401, 402, 403, 404, 422, 429, 50301].includes(
              Number((e as { status?: number }).status),
            )
          ) {
            return fail(
              503,
              "Voice service unavailable. Short local commands still work.",
              "VOICE_PROVIDER",
            );
          }
        }
      }
    } catch {
      return fail(400, "Could not read this command recording.", "BAD_AUDIO");
    }
    return fail(
      502,
      "Voice transcription unavailable. Try a short command or type it.",
      "TRANSCRIBE_FAILED",
    );
  }
  if (raw.action)
    return fail(400, "This action needs a compatible Riffli version.", "UNSUPPORTED_ACTION");
  const body = task.safeParse(raw);
  if (!body.success) {
    const field = body.error.issues[0]?.path[0];
    return fail(
      400,
      field === "images" || field === "attachment"
        ? "Choose a smaller JPEG image."
        : field === "mode"
          ? "Choose Reply or Assistant."
          : "Shorten the prompt and try again.",
      "BAD_INPUT",
    );
  }
  const d = body.data,
    assistant = d.mode === "assistant",
    command = d.custom.trim() || d.goal;
  if (assistant && (!command.trim() || /^\/(image|edit)\s*$/i.test(command)))
    return fail(400, "Describe the result you want.");
  if (assistant && /^\/(image|edit)\s/i.test(command) && d.images?.length)
    return fail(400, "Use the photo picker to attach a reference.");
  if (!assistant) {
    if (d.replyContext === "email") {
      if (d.platform !== "com.google.android.gm" || !d.text.trim() || d.text.length > 3600 ||
          d.images?.length || d.attachment) return fail(422, "Show an email or enter a topic.");
      d.autoMemory = false;
      d.goal = "Write three different email body drafts for the visible email or subject. Use the user's instructions and language. No To, Subject, invented commitments, signature or placeholders. If the subject is all you have, ask for relevant details in the draft.";
    }
    if (d.replyContext === "note") {
      if (!d.text.trim() || d.text.length > 2400 || d.images?.length || d.attachment)
        return fail(422, "Select one visible text message.");
      d.autoMemory = false;
      d.language = "Auto";
      d.goal = "Write three short, copy-ready responses to this note or topic.";
    }
    if (d.replyContext === "draft") {
      if (!d.custom.trim()) return fail(422, "Describe the message you want to write.");
      d.text = d.custom.trim();
      d.images = undefined;
      d.goal =
        "Write three standalone drafts from the user's instructions. No assumed past conversation.";
    } else if (!d.text.trim() && !d.images?.length) {
      return fail(422, "Describe a draft or show the message or post you want to respond to.");
    }
    if (d.replyContext === "post")
      d.goal =
        "Write three public comments about only the supplied post. No imaginary private chat.";
  }
  if (d.draftKind) {
    if (!assistant || !d.custom.trim() || command.startsWith("/")) {
      return fail(400, "Provide one text-only draft instruction.");
    }
    // Strip extra screen captures cleanly instead of failing with HTTP 400
    d.images = undefined;
    d.attachment = undefined;
    d.text = "";
    d.previousSteps = undefined;
    d.autoMemory = false;
    d.platform = d.draftKind === "gmail" ? "Gmail" : "WhatsApp";
    d.goal = "Compose an unsent draft";
  }
  const spec = assistant && !d.draftKind ? analyzeImageRequest(command) : null;
  if (assistant && /^\/edit\s/i.test(command) && !d.attachment)
    return fail(400, "Attach a reference photo to edit.");
  // Preserve the 2.8 text-first experience. Paid artwork needs an explicit slash command.
  if (assistant && spec?.isImageRequest && !/^\/(?:image|edit)\s/i.test(command)) {
    return fail(
      400,
      "For image generation, type /image followed by a description. This uses 1–3 credits.",
    );
  }
  const stepNumber = assistant && !d.draftKind && !spec?.isImageRequest ? (d.stepNumber ?? 1) : 1;
  const baseCost = d.draftKind
    ? 2
    : computeAssistantCreditCost({ ...d, custom: command, length: "Short" });
  // Autonomous Skydive fair metering: charge on step 1, +1 credit on step 6 & step 11; intermediate steps free.
  const cost = stepNumber === 1 ? baseCost : (stepNumber === 6 || stepNumber === 11) ? 1 : 0;
  const ref = userId + ":" + crypto.randomUUID();
  let balance: number;
  if (cost > 0) {
    try {
      balance = (await reserveCredits(supabase, userId, ref, cost)).balance;
    } catch (e) {
      const message = String((e as { message?: string })?.message ?? e);
      if (!/NO_CREDITS|insufficient|not enough|zero credits|out of credits/i.test(message))
        return unavailable();
      const { data } = await supabase
        .from("credit_wallets")
        .select("balance")
        .eq("user_id", userId)
        .maybeSingle();
      return topUp(cost, data?.balance ?? undefined);
    }
  } else {
    const { data, error } = await supabase
      .from("credit_wallets")
      .select("balance")
      .eq("user_id", userId)
      .maybeSingle();
    if (error || !data || !Number.isSafeInteger(data.balance)) return unavailable();
    balance = data.balance;
  }
  let complete = false;
  try {
    if (spec?.isImageRequest) {
      const image = await generateAssistantImage(spec, d.attachment);
      if (request.signal.aborted) return fail(499, "Request cancelled.");
      const response = ok({
        generatedImageUrl: image.imageUrl,
        imagePrompt: image.finalPrompt,
        actions: [],
        creditsRemaining: balance,
        creditsUsed: cost,
        suggestions: [{ label: spec.tierLabel, text: image.finalPrompt }],
      });
      complete = true;
      return response;
    }
    let memory = "";
    if (
      d.autoMemory &&
      assistant &&
      /\b(remember|my preferences|my style|my profile|use memory)\b/i.test(command)
    ) {
      const { data } = await supabase
        .from("contacts")
        .select("name,notes")
        .eq("user_id", userId)
        .eq("name", "Riff Memory")
        .maybeSingle();
      memory = data?.notes?.slice(-900) ?? "";
    }
    const result = await generateReplies({
      ...d,
      stepNumber,
      images: d.attachment ? [d.attachment] : d.images,
      contactContext: assistant ? memory : (d.contactContext ?? ""),
      previousSteps: assistant ? d.previousSteps : undefined,
      custom: assistant ? d.custom : [d.custom, d.replyStyle].filter(Boolean).join("\n"),
      length: assistant ? "Detailed" : d.replyLength || "Short",
      emoji: (!assistant && d.emojiStyle) || "Match conversation",
      formality: d.formality ?? 2,
      playfulness: d.playfulness ?? 3,
      directness: d.directness ?? 3,
    });
    if (result.blocked)
      return fail(422, "Paused on a sensitive screen. No result was generated.", "BLOCKED");
    if (result.error || !result.suggestions.length)
      return fail(502, result.error || "No usable result.");
    if (request.signal.aborted) return fail(499, "Request cancelled.");
    const outActions = Array.isArray(result.actions) ? result.actions.slice(0, 6) : [];
    const response = ok({
      ...result,
      actions: outActions,
      continueLoop:
        assistant &&
        !d.draftKind &&
        Boolean(result.continueLoop) &&
        stepNumber < 15 &&
        outActions.length > 0,
      confirmRequired:
        assistant && !d.draftKind && Boolean(result.confirmRequired) && outActions.length > 0,
      confirmReason: assistant && !d.draftKind ? (result.confirmReason || "") : "",
      creditsUsed: cost,
      creditsRemaining: balance,
    });
    complete = true;
    return response;
  } catch {
    return fail(
      502,
      spec?.isImageRequest
        ? "The image service couldn’t finish this request."
        : "The assistant couldn’t complete that request.",
    );
  } finally {
    if (!complete && cost > 0) await refundCredits(supabase, userId, ref, cost);
  }
}
