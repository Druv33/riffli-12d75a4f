import { GatewayError } from "@lovable.dev/ai-gateway";
import { describe, it, expect, vi, beforeEach } from "vitest";
import { generateReplies, normalizeParsedResult, type ReplyInput } from "@/lib/reply.server";
import { isAssistantGoal } from "@/lib/task-mode";

const fake = vi.hoisted(() => ({ stream: vi.fn() }));
vi.mock("@lovable.dev/ai-gateway", () => ({
  streamResponse: fake.stream,
  GatewayError: class extends Error {},
}));
const input: ReplyInput = {
  text: "MacBook Pro · MRP ₹281900",
  goal: "Summarize this screen",
  tone: "Auto",
  language: "Auto",
  platform: "Chrome",
  length: "Short",
  emoji: "None",
  formality: 3,
  playfulness: 2,
  directness: 3,
};
const answer = (text: string) => ({ label: "Summary", text });
const raw = (...texts: string[]) => JSON.stringify({ suggestions: texts.map(answer) });
beforeEach(() => {
  fake.stream.mockReset();
});

describe("Reply and Assistant contract", () => {
  it("rejects missing or duplicate replies", () => {
    for (const value of [raw("ok"), raw("Sure!", "sure", "ok")])
      expect(() => normalizeParsedResult(value, false)).toThrow();
    expect(
      normalizeParsedResult(raw("One", "Two", "Three"), false).suggestions.map((s) => s.label),
    ).toEqual(["Natural", "Smart", "Custom"]);
  });
  it("rejects filler and recovers real summary content", () => {
    const teaser = "Here is the summary of the MacBook Pro purchase page.";
    expect(() => normalizeParsedResult(raw(teaser), true)).toThrow();
    const summary = "MRP ₹281900. EMI starts at ₹44483 per month.";
    expect(
      normalizeParsedResult(JSON.stringify({ suggestions: [answer(teaser)], summary }), true)
        .suggestions,
    ).toEqual([answer(summary)]);
  });
  it("does not turn the reply or screenshot into a phone command", () => {
    const suggestions = ["A", "B", "C"].map(answer);
    const actions = [{ type: "tap", x: 1, y: 1, submit: true }];
    expect(normalizeParsedResult(JSON.stringify({ suggestions, actions }), false).actions).toEqual(
      [],
    );
    expect(
      normalizeParsedResult(JSON.stringify({ suggestions: [answer("Hi")], actions }), true).actions,
    ).toEqual([]);
  });
  it("retries an incomplete answer and strips actions from quick summaries", async () => {
    fake.stream
      .mockResolvedValueOnce([
        { type: "response.output_text.delta", delta: raw("Here is the summary.") },
      ])
      .mockResolvedValueOnce([
        {
          type: "response.output_text.delta",
          delta: JSON.stringify({
            suggestions: [answer("Price ₹281900")],
            actions: [{ type: "home" }],
          }),
        },
      ]);
    const result = await generateReplies({ ...input, mode: "assistant", quick: true });
    expect(result.suggestions).toEqual([answer("Price ₹281900")]);
    expect(result.actions).toEqual([]);
    expect(fake.stream).toHaveBeenCalledTimes(2);
  });
  it("keeps a provider limit separate from an empty wallet and skips the second model", async () => {
    fake.stream.mockRejectedValueOnce(
      Object.assign(Object.create(GatewayError.prototype), { httpStatus: 402 }),
    );
    const r = await generateReplies(input);
    expect(r.errorCode).toBe("GENERATION_FAILED");
    expect(r.error).toContain("wallet is separate");
    expect(fake.stream).toHaveBeenCalledTimes(1);
  });
  it("classifies in-app tasks using the selected goal", () => {
    expect(isAssistantGoal("Ask anything")).toBe(true);
    expect(isAssistantGoal("Summarize this screen")).toBe(true);
    expect(isAssistantGoal("Reply to a message")).toBe(false);
  });
});
