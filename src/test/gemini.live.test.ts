import { expect, it } from "vitest";
import { generateReplies } from "@/lib/reply.server";

// Explicit opt-in only. These synthetic checks contact Gemini and use its quota.
// Keep model output, credentials and private application data out of the build log.
it.runIf(process.env["RIFFLI_CHECK_AI"] === "1")(
  "production Gemini returns three distinct replies and one answer",
  async () => {
    const defaults = {
      language: "English",
      tone: "Friendly",
      platform: "Riffli",
      length: "Short",
      emoji: "Minimal",
      formality: 2,
      playfulness: 2,
      directness: 3,
    };
    for (const mode of ["reply", "assistant"] as const) {
      const res = await generateReplies({
        ...defaults,
        mode,
        text: mode === "reply" ? "Can we move our design review from Monday to Tuesday?" : "",
        goal: mode === "reply" ? "Offer Tuesday afternoon" : "Answer a question",
        custom:
          mode === "reply"
            ? "Offer a time without inventing a meeting link."
            : "How many minutes are in two hours? Give just the number.",
      });
      if (res.error) throw new Error(res.error);
      expect(res.blocked).toBeFalsy();
      const texts = res.suggestions.map((s) => s.text.trim().toLowerCase());
      expect(new Set(texts).size).toBe(mode === "reply" ? 3 : 1);
      expect(texts.every((t) => t.length > 0)).toBe(true);
      if (mode === "assistant") expect(texts[0]?.includes("120")).toBe(true);
      console.log("Riffli Gemini verified", mode, texts.length);
    }
  },
  95000,
);

it.runIf(process.env["RIFFLI_CHECK_AI"] === "1")(
  "composers and the latest Gujarati chat work with synthetic text",
  async () => {
    const base = {
      language: "English",
      tone: "Friendly",
      length: "Short",
      emoji: "Minimal",
      formality: 2,
      playfulness: 2,
      directness: 3,
    };
    for (const draftKind of ["gmail", "whatsapp"] as const) {
      const result = await generateReplies({
        ...base,
        mode: "assistant",
        draftKind,
        platform: draftKind,
        goal: "Compose an unsent draft",
        text: "",
        custom:
          draftKind === "gmail"
            ? "Write a polite email asking to move our review to Friday."
            : "Kal ki meeting confirm karne ke liye ek chhota Hinglish WhatsApp message draft karo.",
      });
      const body = result.suggestions[0]?.text ?? "";
      if (
        result.error ||
        result.blocked ||
        body.length < 6 ||
        result.suggestions.length !== 1 ||
        (draftKind === "gmail" ? !/^Subject:.+\n[\s\S]+/i.test(body) : /^Subject:/i.test(body))
      )
        throw new Error("Incomplete composer response");
      console.log("Riffli composer verified", draftKind);
    }
    const result = await generateReplies({
      ...base,
      mode: "reply",
      replyContext: "chat",
      platform: "WhatsApp",
      goal: "Reply to the latest message",
      text: "VISIBLE_CHAT_ONLY\nME: Hello!\nTHEM: કાલે આપણે કેટલા વાગ્યે મળીએ?\nLAST_INCOMING_MESSAGE: કાલે આપણે કેટલા વાગ્યે મળીએ?",
    });
    if (
      result.error ||
      result.blocked ||
      result.suggestions.length !== 3 ||
      !result.suggestions.every((s) => /[઀-૿]/u.test(s.text))
    )
      throw new Error("Language mismatch");
    console.log("Riffli Gujarati verified", result.suggestions.length);
  },
  120000,
);
