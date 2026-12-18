import { transcribeAudio } from "@lovable.dev/ai-gateway";
import { z } from "zod";
import { requireRequestUser, reserveCredits, refundCredits } from "./auth-api";
import { generateReplies, computeAssistantCreditCost } from "./reply.server";
import { analyzeImageRequest, generateAssistantImage } from "./image-gen.server";

const img = z
  .string()
  .max(1_500_000)
  .regex(/^data:image\/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/]+=*$/);
const task = z.object({
  replyContext: z.enum(["chat", "post", "draft"]).default("chat"),
  mode: z.enum(["assistant", "reply"]),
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
  previousSteps: z.string().max(1200).optional(),
  interactiveElements: z.string().max(6000).optional(),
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
    protocol: 27,
    version: "3.0.0",
    features: ["balance", "transcribe", "attachment", "post", "draft", "charge"],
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
    raw.mode === "assistant" && typeof raw.custom === "string" && !raw.attachment && !raw.action
      ? /^(?:remember that |remember my |remember: |yaad rakho |याद रखो )(.{3,390})$/iu.exec(
          raw.custom.trim(),
        )
      : null;
  if (raw.action === "charge") {
    try {
      const ref = userId + ":" + crypto.randomUUID();
      const { balance } = await reserveCredits(supabase, userId, ref, 1);
      return ok({ ok: true, creditsUsed: 1, creditsRemaining: balance });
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
      const file = new File([bytes], "command.wav", { type: "audio/wav" });
      const geminiKey = (
        process.env["GEMINI_API_KEY"] || process.env["GOOGLE_GENERATIVE_AI_API_KEY"]
      )?.trim();
      const models = ["openai/gpt-4o-mini-transcribe", "openai/gpt-4o-transcribe"] as const;
      for (const model of models) {
        try {
          const res = await transcribeAudio(
            { model, file, response_format: "json" },
            { signal: AbortSignal.timeout(10000) },
          );
          const text = (typeof res === "string" ? res : res.text)?.trim().slice(0, 1050);
          if (!text)
            return fail(422, "No words detected. Speak clearly and try again.", "NO_SPEECH");
          return ok({ text, creditsRemaining: data.balance });
        } catch (e) {
          const code = Number(
            (e as { status?: number; statusCode?: number })?.status ??
              (e as { statusCode?: number })?.statusCode,
          );
          if ([401, 402, 403, 429].includes(code)) {
            if (geminiKey) break;
            return fail(
              503,
              "Voice service unavailable. Short local commands still work.",
              "VOICE_PROVIDER",
            );
          }
          // On a temporary error try the next transcription model.
        }
      }
      if (geminiKey) {
        try {
          const gRes = await fetch(
            `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${encodeURIComponent(geminiKey)}`,
            {
              method: "POST",
              headers: { "Content-Type": "application/json" },
              signal: AbortSignal.timeout(12000),
              body: JSON.stringify({
                contents: [
                  {
                    role: "user",
                    parts: [
                      {
                        text: "Transcribe the exact spoken words in this audio (any language: English, Hindi, Hinglish, Gujarati, etc.). Output ONLY the spoken transcript text with no quotes or extra commentary. If silence, output empty.",
                      },
                      { inlineData: { mimeType: "audio/wav", data: raw.wav } },
                    ],
                  },
                ],
                generationConfig: { temperature: 0 },
              }),
            },
          );
          if (gRes.ok) {
            const gJson = (await gRes.json()) as {
              candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
            };
            const text = gJson.candidates?.[0]?.content?.parts?.[0]?.text?.trim().slice(0, 1050);
            if (!text)
              return fail(422, "No words detected. Speak clearly and try again.", "NO_SPEECH");
            return ok({ text, creditsRemaining: data.balance });
          }
        } catch {
          // fall through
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
  const spec = assistant ? analyzeImageRequest(command) : null;
  if (assistant && /^\/edit\s/i.test(command) && !d.attachment)
    return fail(400, "Attach a reference photo to edit.");
  // Preserve the 2.8 text-first experience. Paid artwork needs an explicit slash command.
  if (assistant && spec?.isImageRequest && !/^\/(?:image|edit)\s/i.test(command)) {
    return fail(
      400,
      "For image generation, type /image followed by a description. This uses 1–3 credits.",
    );
  }
  const cost = computeAssistantCreditCost({ ...d, custom: command, length: "Short" });
  // The client may not grant a continuation, pick an old charge ID or dictate its price.
  const ref = userId + ":" + crypto.randomUUID();
  let balance: number;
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
  let complete = false;
  try {
    if (spec?.isImageRequest) {
      const image = await generateAssistantImage(spec, d.attachment);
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
      images: d.attachment ? [d.attachment] : d.images,
      contactContext: memory,
      previousSteps: assistant ? d.previousSteps : undefined,
      custom: assistant ? d.custom : [d.custom, d.replyStyle].filter(Boolean).join("\n"),
      length: assistant ? "Detailed" : d.replyLength || "Short",
      emoji: (!assistant && d.emojiStyle) || "Match conversation",
      formality: 2,
      playfulness: 3,
      directness: 3,
    });
    if (result.blocked)
      return fail(422, "Paused on a sensitive screen. No result was generated.", "BLOCKED");
    if (result.error || !result.suggestions.length)
      return fail(502, result.error || "No usable result.");
    const response = ok({
      ...result,
      actions: [],
      continueLoop: false,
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
    if (!complete) await refundCredits(supabase, userId, ref, cost);
  }
}
