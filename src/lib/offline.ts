import type { ReplyResult } from "./reply.server";

const isHinglish = (t: string) =>
  /\b(kya|hai|nahi|kab|kaise|haan|acha|accha|yaar|kar|tum|aap)\b/i.test(t);

/** Clearly-labelled template fallback when the AI can't be reached. */
export function offlineReplies(text: string, goal: string): ReplyResult {
  const h = isHinglish(text);
  const map: Record<string, [string, string, string]> = h
    ? {
        default: [
          "Haan bilkul, batao!",
          "Sahi hai 😄 aur tumhara kya scene hai?",
          "Thoda busy hoon abhi, baad mein baat karte hain?",
        ],
        "Say no politely": [
          "Is baar mushkil hai yaar, sorry!",
          "Mann toh hai par abhi ho nahi paayega",
          "Next time pakka, promise",
        ],
      }
    : {
        default: [
          "Sounds good, tell me more!",
          "Haha nice — what about you?",
          "A bit busy right now, can we talk later?",
        ],
        "Say no politely": [
          "I can't make it this time, sorry!",
          "I'd love to, but I'll have to pass",
          "Rain check? Next time for sure",
        ],
      };
  const r = map[goal] ?? map["default"]!;
  return {
    language: h ? "Hinglish" : "English",
    script: "Latin",
    meaning: "",
    summary: "Offline quick replies",
    detectedTone: "Offline",
    detectedMood: "Unknown",
    nextStep: "Reconnect for a smart answer",
    suggestions: r.map((t, i) => ({ label: ["Natural", "Smart", "Custom"][i]!, text: t })),
  };
}
