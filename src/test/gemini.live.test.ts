import { expect, it } from "vitest";
import { generateReplies } from "@/lib/reply.server";

// Explicit opt-in only. These two synthetic checks contact Gemini and use its quota.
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
