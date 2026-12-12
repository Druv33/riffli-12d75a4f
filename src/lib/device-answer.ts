import type { Session } from "@supabase/supabase-js";
import { supabase } from "@/integrations/supabase/client";
import { Riff } from "./native";
import type { ReplyResult } from "./reply.server";
import { isAssistantGoal } from "./task-mode";

export async function deviceAnswer(
  session: Session,
  text: string,
  goal: string,
  language: string,
  tone: string,
  instructions: string,
): Promise<ReplyResult & { device: true }> {
  const assistant = isAssistantGoal(goal);
  const custom = [goal === "Ask anything" ? text : goal, instructions].filter(Boolean).join("\n");
  const { suggestions, instant } = await Riff.generateText({
    text: goal === "Ask anything" ? "" : text,
    goal,
    custom,
    language,
    tone,
    quick: assistant && goal !== "Ask anything",
    mode: assistant ? "assistant" : "reply",
  });
  if (suggestions.length !== (assistant ? 1 : 3)) throw new Error("Try a shorter prompt.");
  if (instant)
    return {
      device: true,
      suggestions,
      language,
      script: "",
      meaning: "",
      nextStep: "",
      summary: "",
      detectedMood: "",
      detectedTone: tone,
    };
  const reference = session.user.id + ":" + crypto.randomUUID();
  const check = (token: string) =>
    fetch("/api/reply", {
      method: "POST",
      headers: { Authorization: "Bearer " + token, "Content-Type": "application/json" },
      body: JSON.stringify({ operation: "deviceComplete", reference }),
    });
  let r = await check(session.access_token);
  if (r.status === 401) {
    const { data } = await supabase.auth.refreshSession();
    if (data.session?.user.id === session.user.id) r = await check(data.session.access_token);
  }
  const receipt = await r.json();
  if (!r.ok || !Number.isInteger(receipt.creditsRemaining))
    throw new Error(receipt.error || "Could not verify your wallet.");
  return {
    device: true,
    suggestions,
    creditsRemaining: receipt.creditsRemaining,
    language,
    script: "",
    meaning: "",
    nextStep: "",
    summary: "",
    detectedMood: "",
    detectedTone: tone,
  };
}
