import { createFileRoute } from "@tanstack/react-router";
import { z } from "zod";
import { computeAssistantCreditCost, generateReplies } from "@/lib/reply.server";
import { analyzeImageRequest, generateAssistantImage } from "@/lib/image-gen.server";
import { refundCredits, requireRequestUser, reserveCredits } from "@/lib/auth-api";

// Native bubble: bearer-authenticated, task-based Assistant credit pricing (1–3 credits) & 1 credit for Reply mode.
const body = z
  .object({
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
    autoMemory: z.boolean().default(true),
    isContinuation: z.boolean().optional(),
    stepNumber: z.number().int().min(1).max(8).optional(),
    previousSteps: z.string().max(1200).optional(),
  })
  .refine(
    (d) =>
      d.text.trim().length > 0 ||
      (d.custom && d.custom.trim().length > 0) ||
      (d.images && d.images.length > 0) ||
      (d.interactiveElements && d.interactiveElements.trim().length > 0),
    {
      message: "Provide screen text, a command, or a screenshot",
    },
  );

export const Route = createFileRoute("/api/reply")({
  server: {
    handlers: {
      POST: async ({ request }) => {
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

          let enrichedContactContext = d.contactContext || "";
          try {
            const { data: memRows } = await supabase
              .from("contacts")
              .select("name, role, goal, notes")
              .eq("user_id", userId)
              .order("updated_at", { ascending: false })
              .limit(12);
            if (memRows && memRows.length > 0) {
              const summary = memRows
                .map((m) => `${m.name} (${m.role})${m.goal ? ` · Goal: ${m.goal}` : ""}${m.notes ? ` · ${m.notes}` : ""}`)
                .join("\n");
              enrichedContactContext = enrichedContactContext ? `${enrichedContactContext}\n${summary}` : summary;
            }
          } catch {
            // Non-fatal
          }

          const isContinuation = d.mode === "assistant" && d.isContinuation === true && (d.stepNumber ?? 1) > 1;
          const creditCost = isContinuation
            ? 0
            : d.mode === "assistant"
              ? computeAssistantCreditCost({
                  mode: d.mode,
                  goal: d.goal,
                  custom: d.custom,
                  images: d.images,
                  length: "Detailed",
                })
              : 1;

          let creditsRemaining: number | undefined;
          if (creditCost > 0) {
            try {
              const reservation = await reserveCredits(supabase, userId, d.reference, creditCost);
              creditsRemaining = reservation.balance;
            } catch (error) {
              const errText = (error instanceof Error ? error.message : String(error)).toLowerCase();
              const noCredits = errText.includes("no_credits") || errText.includes("insufficient") || errText.includes("not enough") || errText.includes("zero");
              return Response.json(
                {
                  error: noCredits
                    ? `This task needs ${creditCost} credit${creditCost > 1 ? "s" : ""}. Top up credits to continue.`
                    : "Could not verify credits",
                  errorCode: noCredits ? "NO_CREDITS" : "GENERATION_FAILED",
                  ...(noCredits ? { requiredCredits: creditCost } : {}),
                },
                { status: noCredits ? 402 : 503 },
              );
            }
          }

          const imgSpec = d.mode === "assistant" ? analyzeImageRequest(d.custom || d.text, d.goal) : null;
          if (imgSpec?.isImageRequest) {
            const generated = await generateAssistantImage({
              prompt: imgSpec.cleanPrompt,
              screenContext: d.text,
              customApiKey: d.customApiKey,
              width: imgSpec.width,
              height: imgSpec.height,
            });
            if (!generated) {
              if (creditCost > 0) await refundCredits(supabase, userId, d.reference, creditCost);
              return Response.json(
                { error: "Image generation failed — your credits were refunded.", errorCode: "GENERATION_FAILED" },
                { status: 502 },
              );
            }
            return Response.json({
              language: d.language || "Auto",
              script: "Latin",
              meaning: `Generated ${imgSpec.tierLabel}`,
              summary: generated.finalPrompt,
              detectedTone: "creative",
              detectedMood: "helpful",
              nextStep: "Tap Save to download this image to your gallery.",
              memoryNote: "",
              continueLoop: false,
              blocked: false,
              generatedImageUrl: generated.imageUrl,
              imagePrompt: generated.finalPrompt,
              suggestions: [
                {
                  label: `${imgSpec.tierLabel} · ${creditCost} cr`,
                  text: `Image ready! Tap Save below to keep it in your gallery.

Prompt: ${generated.finalPrompt}`,
                },
              ],
              actions: [],
              creditsUsed: creditCost,
              ...(creditsRemaining !== undefined ? { creditsRemaining } : {}),
            });
          }

          const r = await generateReplies({
            ...d,
            contactContext: enrichedContactContext.slice(0, 1400) || undefined,
            length: d.mode === "assistant" ? "Detailed" : "Short",
            emoji: "Match conversation",
            formality: 2,
            playfulness: 3,
            directness: 3,
          });

          if (r.error || !r.suggestions.length) {
            if (creditCost > 0) await refundCredits(supabase, userId, d.reference, creditCost);
            return Response.json(
              {
                error: r.error || "No result—your credits were refunded",
                errorCode: r.errorCode || "GENERATION_FAILED",
              },
              { status: 502 },
            );
          }

          // Refund exact credits if blocked by 18+ / sensitive screen safety guard
          if (r.blocked && creditCost > 0) {
            await refundCredits(supabase, userId, d.reference, creditCost);
          }

          if (d.autoMemory !== false && !r.blocked && r.memoryNote && r.memoryNote.length >= 6) {
            try {
              const parts = r.memoryNote.split("|").map((s) => s.trim()).filter(Boolean);
              const memName = (parts[0] || "Riff Memory").slice(0, 60);
              const memNotes = (parts.slice(1).join(" · ") || r.memoryNote).slice(0, 500);
              const { data: existing } = await supabase
                .from("contacts")
                .select("id")
                .eq("user_id", userId)
                .eq("name", memName)
                .maybeSingle();
              if (existing?.id) {
                await supabase
                  .from("contacts")
                  .update({ notes: memNotes, updated_at: new Date().toISOString() })
                  .eq("id", existing.id)
                  .eq("user_id", userId);
              } else {
                const isCreatorMem = /creator|instagram|youtube|linkedin|twitter|channel|@/i.test(`${memName} ${memNotes}`);
                await supabase.from("contacts").insert({
                  user_id: userId,
                  name: memName,
                  role: isCreatorMem ? "Creator Memory" : "Memory",
                  notes: memNotes,
                });
              }
            } catch {
              // Non-fatal
            }
          }

          return Response.json({
            ...r,
            creditsUsed: r.blocked ? 0 : creditCost,
            ...(creditsRemaining !== undefined ? { creditsRemaining } : {}),
          });
        } catch (error) {
          const message = error instanceof Error ? error.message : "Sign in inside Riffli first";
          return Response.json({ error: message, errorCode: "AUTH" }, { status: 401 });
        }
      },
    },
  },
});
