// @vitest-environment node
import { describe, expect, it, vi, beforeEach, afterEach } from "vitest";
import { generateReplies, type ReplyInput } from "@/lib/reply.server";
import { workFor } from "@/lib/skills.server";
import { nativeControls } from "@/lib/app-routing";
import { isAssistantGoal } from "@/lib/task-mode";

// Exercise the installed server SDK, including its SSE decoder. Block actual network calls.
const transport = vi.fn();
const request: ReplyInput = {
  text: "PRIVATE_SCREEN",
  mode: "assistant",
  goal: "Answer the user",
  language: "Auto",
  tone: "Auto",
  platform: "com.example.private",
  length: "Detailed",
  emoji: "None",
  formality: 2,
  playfulness: 3,
  directness: 3,
  previous: "PRIVATE_HISTORY",
  interests: "PRIVATE_INTERESTS",
  contactContext: "PRIVATE_CONTACT",
};
const image = "data:image/jpeg;base64,AA==";
function stream(...events: object[]) {
  const body = [...events, { type: "response.completed", response: { status: "completed" } }]
    .map((event) => "data: " + JSON.stringify(event) + "\n\n")
    .join("");
  return new Response(body, { status: 200, headers: { "Content-Type": "text/event-stream" } });
}
const delta = (delta: string) => ({ type: "response.output_text.delta", delta });
const card = (label: string, text: string) =>
  stream(
    delta(
      JSON.stringify({
        suggestions: [{ label, text }],
        actions: [{ type: "back", submit: false }],
      }),
    ),
  );
const packet = (n = 0) => JSON.parse(transport.mock.calls[n]![1].body);
beforeEach(() => {
  vi.stubEnv("LOVABLE_API_KEY", "test-transport-only");
  vi.stubGlobal("fetch", transport);
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
  vi.resetAllMocks();
});
describe("Riffli task routing", () => {
  it("distinguishes Pinterest prompts, profile edits, work mail and WhatsApp", () => {
    expect(workFor("assistant", "es pin ka prompt banao", "")).toBe("visual");
    expect(workFor("assistant", "Write a Pinterest title for this pin image", "")).toBe("social");
    expect(workFor("assistant", "Improve my dating profile photos and prompts", "")).toBe("dating");
    expect(workFor("assistant", "આ ઈમેઇલનો જવાબ આપો", "")).toBe("email");
    expect(workFor("assistant", "WhatsApp pe ek message bhej do", "")).toBe("handoff");
    expect(workFor("reply", "Research Apple", "")).toBe("reply");
    for (const goal of [
      "Research the web",
      "Image to prompt",
      "Write an email",
      "Create a post",
      "Compare dating interests",
    ])
      expect(isAssistantGoal(goal)).toBe(true);
  });
  it("fills missing Android mappings without reviving disabled apps", () => {
    const result = nativeControls([
      { app_name: "Other dating", enabled: false, package_name: null, mode: "reply" },
      { app_name: "Instagram", enabled: false, package_name: null, mode: "assistant" },
    ]);
    expect(result.find((a) => a.app_name === "Instagram")).toMatchObject({
      enabled: false,
      package_name: "com.instagram.android",
    });
    expect(result.find((a) => a.app_name === "Other dating")?.enabled).toBe(false);
    expect(result.find((a) => a.app_name === "WhatsApp")?.package_name).toBe("com.whatsapp");
    expect(new Set(result.map((a) => a.app_name)).size).toBe(result.length);
  });
  it("streams a pin prompt using pixels, with no executable action or dating memory", async () => {
    transport.mockResolvedValueOnce(
      card("Image prompt", "Backlit portrait, tight framing and soft contrast."),
    );
    const out = await generateReplies({
      ...request,
      custom: "Make a prompt from this post",
      images: [image],
    });
    expect(out.error).toBeUndefined();
    expect(out.actions).toEqual([]);
    expect(packet().input[0].content[1]).toMatchObject({ type: "input_image", image_url: image });
    expect(packet().instructions).toContain("art director");
    expect(JSON.stringify(packet())).not.toContain("PRIVATE_INTERESTS");
    expect(packet().text.format.type).toBe("json_schema");
  });
  it("does not invent image descriptions when no capture is available", async () => {
    const out = await generateReplies({
      ...request,
      custom: "Is photo ka prompt",
      imagePrompt: true,
    });
    expect(out.error).toMatch(/image is needed/);
    expect(transport).not.toHaveBeenCalled();
  });
  it("rejects out-of-range picks and uses the actual photo count", async () => {
    transport
      .mockResolvedValueOnce(card("Pick 4", "Test"))
      .mockResolvedValueOnce(card("Pick 2", "Second shot has clearer detail."));
    const out = await generateReplies({
      ...request,
      albumReview: true,
      custom: "Travel post",
      images: [image, image],
    });
    expect(out.bestFrame).toBe(2);
    expect(out.actions).toEqual([]);
    expect(transport).toHaveBeenCalledTimes(2);
  });
  it("cannot choose a nonexistent album image", async () => {
    transport
      .mockResolvedValueOnce(card("Pick 0", "Test"))
      .mockResolvedValueOnce(card("Pick 9", "Test"));
    const out = await generateReplies({ ...request, albumReview: true, images: [image, image] });
    expect(out.suggestions).toEqual([]);
    expect(out.errorCode).toBe("GENERATION_FAILED");
  });
  it("shares only an explicit public query with web search, and uses gateway citation events", async () => {
    transport.mockResolvedValueOnce(
      stream(delta("The published release note covers language support."), {
        type: "response.output_text.annotation.added",
        annotation: { type: "url_citation", url: "https://example.org/release" },
      }),
    );
    const out = await generateReplies({
      ...request,
      custom: "Research phone language support",
      images: [image],
    });
    const input = packet();
    expect(input.tools[0].type).toBe("web_search");
    expect(JSON.stringify(input)).not.toMatch(/PRIVATE_|com\.example\.private|data:image/);
    expect(out.suggestions[0]?.text).toContain("https://example.org/release");
    expect(out.actions).toEqual([]);
  });
  it("does not turn an uncited search into a verified answer", async () => {
    transport.mockResolvedValueOnce(stream(delta("Invented source https://example.org")));
    const out = await generateReplies({ ...request, custom: "Research official guidance" });
    expect(out.suggestions).toEqual([]);
    expect(out.error).toContain("no verified sources");
  });
  it("routes service quota errors without retrying or claiming the wallet is empty", async () => {
    transport.mockResolvedValueOnce(
      new Response('{"error":{"message":"No service quota"}}', {
        status: 402,
        headers: { "Content-Type": "application/json" },
      }),
    );
    const out = await generateReplies({ ...request, custom: "Summarize" });
    expect(out.error).toContain("wallet is separate");
    expect(transport).toHaveBeenCalledTimes(1);
  });
  it("rejects a missing server connector without contacting any external fallback", async () => {
    vi.stubEnv("LOVABLE_API_KEY", "");
    const out = await generateReplies({ ...request, custom: "Summarize" });
    expect(out.error).toContain("connector");
    expect(transport).not.toHaveBeenCalled();
  });
});
