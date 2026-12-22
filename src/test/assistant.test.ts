import { describe, it, expect, vi, beforeEach } from "vitest";

const gateway = vi.hoisted(() => ({
  generateImage: vi.fn(),
  structuredAnswer: vi.fn(),
  transcribeAudio: vi.fn(),
}));
const database = vi.hoisted(() => ({ requireRequestUser: vi.fn() }));
vi.mock("@/lib/gemini.server", () => gateway);
vi.mock("@/lib/auth-api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/auth-api")>()),
  ...database,
}));
import { bubbleProtocol, handleBubble } from "@/lib/bubble.server";
import { normalizeParsedResult } from "@/lib/reply.server";
import { analyzeImageRequest } from "@/lib/image-gen.server";

let balance = 0;
const charges = new Set<string>();
const refunded = new Set<string>();
const supabase = {
  from: () => ({
    select: () => ({
      eq: () => ({ maybeSingle: async () => ({ data: { balance }, error: null }) }),
    }),
  }),
  rpc: vi.fn(async (name: string, args: { p_reference: string }) => {
    const ref = args.p_reference;
    if (name === "spend_riffli_credit") {
      if (!balance) return { data: null, error: { message: "NO_CREDITS" } };
      if (!charges.has(ref)) {
        charges.add(ref);
        balance--;
      }
    } else if (name === "refund_riffli_credit" && charges.has(ref) && !refunded.has(ref)) {
      refunded.add(ref);
      balance++;
    }
    return { data: balance, error: null };
  }),
};
const request = (input: unknown) =>
  handleBubble(
    new Request("https://example.com/api/reply", { method: "POST", body: JSON.stringify(input) }),
  );
const output = (...texts: string[]) =>
  JSON.stringify({
    actions: [{ type: "tap" }],
    continueLoop: true,
    suggestions: texts.map((text) => ({ label: "Idea", text })),
  });
beforeEach(() => {
  vi.clearAllMocks();
  charges.clear();
  refunded.clear();
  balance = 0;
  database.requireRequestUser.mockResolvedValue({ supabase, userId: "test" });
  gateway.generateImage.mockResolvedValue("/9j/" + "A".repeat(570));
  gateway.structuredAnswer.mockResolvedValue(output("One", "Two", "Three"));
});
describe("credit checks and trusted execution", () => {
  for (const payload of [
    { action: "balance" },
    { action: "charge" },
    { action: "device.reserve" },
    { mode: "reply", replyContext: "email", platform: "com.google.android.gm", text: "Subject: Bug fix" },
    { action: "transcribe", wav: "invalid" },
    { mode: "reply", text: "Hey" },
    { mode: "assistant", custom: "hello", stepNumber: 5, isContinuation: true },
    { mode: "assistant", custom: "/image simple cat" },
  ]) {
    it("blocks zero credits for " + JSON.stringify(payload), async () => {
      const result = await request(payload);
      expect(result.status).toBe(402);
      expect((await result.json()).creditsRemaining).toBe(0);
      for (const call of Object.values(gateway)) expect(call).not.toHaveBeenCalled();
    });
  }
  it("rejects unknown balances before spending", async () => {
    balance = Number.NaN;
    expect((await request({ mode: "assistant", custom: "hello" })).status).toBe(503);
    expect(supabase.rpc).not.toHaveBeenCalled();
  });
  it("rejects malformed clips and accepts 16 kHz mono command audio", async () => {
    balance = 1;
    expect((await request({ action: "transcribe", wav: "UklGRjunk" })).status).toBe(400);
    const buf = new ArrayBuffer(6400 + 44),
      view = new DataView(buf);
    view.setUint32(0, 0x52494646);
    view.setUint32(4, buf.byteLength - 8, true);
    view.setUint32(8, 0x57415645);
    view.setUint32(12, 0x666d7420);
    view.setUint32(16, 16, true);
    view.setUint16(20, 1, true);
    view.setUint16(22, 1, true);
    view.setUint32(24, 16000, true);
    view.setUint32(28, 32000, true);
    view.setUint16(32, 2, true);
    view.setUint16(34, 16, true);
    view.setUint32(36, 0x64617461);
    view.setUint32(40, 6400, true);
    gateway.transcribeAudio.mockResolvedValueOnce("open Instagram");
    const result = await request({
      action: "transcribe",
      wav: btoa(String.fromCharCode(...new Uint8Array(buf))),
    });
    expect((await result.json()).text).toBe("open Instagram");
    const cmd = { action: "transcribe", wav: btoa(String.fromCharCode(...new Uint8Array(buf))) };
    gateway.transcribeAudio
      .mockRejectedValueOnce({ status: 500 })
      .mockResolvedValueOnce("Blinkit kholo");
    expect((await (await request(cmd)).json()).text).toBe("Blinkit kholo");
    expect(gateway.transcribeAudio).toHaveBeenCalledTimes(3);
    gateway.transcribeAudio.mockRejectedValueOnce({ status: 402 });
    const funding = await request(cmd);
    expect(funding.status).toBe(503);
    expect((await funding.json()).errorCode).toBe("VOICE_PROVIDER");
    expect(balance).toBe(1);
  });
  it("checks the active wallet without consuming a local action credit", async () => {
    balance = 1;
    expect(await (await request({ action: "balance" })).json()).toEqual({
      verified: true,
      creditsRemaining: 1,
    });
    expect(balance).toBe(1);
  });
  it("reports a public version without a session or wallet details", async () => {
    const probe = bubbleProtocol();
    expect(probe.headers.get("Cache-Control")).toBe("no-store");
    const v = await probe.json();
    expect(v.product).toBe("riffli");
    expect(v.protocol).toBe(27);
    expect(v.version).toBe("3.0.12");
    expect(v.features).toContain("transcribe");
    expect(database.requireRequestUser).not.toHaveBeenCalled();
  });
  it("accepts old and new question shapes with no client-supplied credit authority", async () => {
    balance = 4;
    for (const extra of [{ reference: "android-421111998" }, {}]) {
      const res = await request({
        mode: "assistant",
        text: "",
        custom: "How do I edit the first cut?",
        ...extra,
      });
      expect(res.status).toBe(200);
      expect((await res.json()).creditsUsed).toBe(2);
    }
    expect(balance).toBe(0);
  });
  it("prioritizes a requested translation over the command language", async () => {
    balance = 3;
    const res = await request({
      mode: "assistant",
      custom: "Yeh kya hai bhai? Translate in English please.",
      language: "Auto",
    });
    expect(res.status).toBe(200);
    const input = gateway.structuredAnswer.mock.calls[0]?.[0];
    expect(input.schema.properties.suggestions).toMatchObject({ minItems: 1, maxItems: 1 });
    expect(input.instructions).toContain("suggestions[0].text");
    expect(input.brief).toContain("Honor the user's explicit target translation language first");
  });
  it("distinguishes a public feed from a personal message", async () => {
    balance = 1;
    const res = await request({
      mode: "reply",
      replyContext: "post",
      text: "Reels • Ocean waves",
      platform: "com.instagram.android",
    });
    expect((await res.json()).suggestions).toHaveLength(3);
    expect(gateway.structuredAnswer.mock.calls[0]?.[0].instructions).toContain("public post");
    expect(balance).toBe(0);
  });
  it("returns three copy-only suggestions for a note without inventing a sender", async () => {
    balance = 1;
    expect((await request({ mode: "reply", replyContext: "note", text: "" })).status).toBe(422);
    expect(balance).toBe(1);
    const res = await request({ mode: "reply", replyContext: "note", text: "Kal milte hain?" });
    expect((await res.json()).suggestions).toHaveLength(3);
    expect(gateway.structuredAnswer.mock.calls[0]?.[0].instructions).toContain(
      "unknown authorship",
    );
    expect(balance).toBe(0);
  });
  it("checks empty drafts and supports a topic on Home", async () => {
    balance = 1;
    expect((await request({ mode: "reply", replyContext: "draft", text: "" })).status).toBe(422);
    expect((await request({ mode: "reply", replyContext: "post", text: "" })).status).toBe(422);
    expect(balance).toBe(1);
    const res = await request({
      mode: "reply",
      replyContext: "draft",
      custom: "Birthday wish for my colleague",
    });
    expect(res.status).toBe(200);
    expect(balance).toBe(0);
  });
  it("identifies incompatible requests before charging", async () => {
    balance = 3;
    expect((await (await request({ action: "older" })).json()).errorCode).toBe(
      "UNSUPPORTED_ACTION",
    );
    expect((await (await request({ mode: "reply", images: ["broken"] })).json()).errorCode).toBe(
      "BAD_INPUT",
    );
    expect(balance).toBe(3);
  });
  it("requires authentication", async () => {
    database.requireRequestUser.mockRejectedValueOnce(new Error("expired"));
    expect((await request({ action: "balance" })).status).toBe(401);
  });
  it("cannot reuse charge IDs or inject model actions", async () => {
    balance = 2;
    const args = { mode: "assistant", custom: "hello", stepNumber: 8, reference: "copied" };
    for (let i = 1; i >= 0; i--) {
      const r = await request(args);
      const data = await r.json();
      expect(r.status).toBe(200);
      expect(data.actions).toEqual([]);
      expect(data.continueLoop).toBe(false);
      expect(data.creditsRemaining).toBe(i);
    }
    expect(charges.size).toBe(2);
    expect((await request(args)).status).toBe(402);
  });
  it("reserves exactly one unit for a native local task with the authenticated account", async () => {
    balance = 3;
    const response = await request({ action: "charge", userId: "untrusted", cost: 0 });
    expect(response.status).toBe(200);
    expect(balance).toBe(2);
    expect([...charges][0]).toMatch(/^test:/);
  });
  it("reserves the last device credit once and scopes idempotent cancellation to it", async () => {
    balance = 1;
    const hold = await (await request({action: "device.reserve", cost: 0, userId: "spoof"})).json();
    expect(hold).toMatchObject({creditsUsed: 1, creditsRemaining: 0});
    expect(charges.has("test:device:" + hold.ticket)).toBe(true);
    expect((await request({action: "device.reserve"})).status).toBe(402);
    expect((await request({action: "device.release", ticket: "test:other"})).status).toBe(400);
    for (let n = 0; n < 2; n++) {
      const result = await (await request({action: "device.release", ticket: hold.ticket})).json();
      expect(result.creditsRemaining).toBe(1);
    }
    expect(refunded.size).toBe(1);
    expect((await request({action: "charge"})).status).toBe(200);
    await request({action:"device.release", ticket:[...charges][1]!.slice(5)});
    expect(balance).toBe(0);
  });
  it("accepts subject-only Gmail requests without accepting an arbitrary app as Gmail", async () => {
    balance = 1;
    const email = { mode: "reply", replyContext: "email", text: "Subject: Review app fixes" };
    expect((await request(email)).status).toBe(422);
    const res = await request({...email, platform: "com.google.android.gm"});
    expect(res.status).toBe(200);
    const response = await res.json();
    expect(response.creditsRemaining).toBe(0);
    expect(response.suggestions).toHaveLength(3);
    expect(response.actions).toEqual([]);
  });
  it("refunds partial reservations on insufficient credits", async () => {
    balance = 2;
    expect((await request({ mode: "assistant", custom: "/image cinematic poster" })).status).toBe(
      402,
    );
    expect(balance).toBe(2);
    expect(refunded.size).toBe(2);
    expect(gateway.generateImage).not.toHaveBeenCalled();
  });
  it("refunds the exact failed image units", async () => {
    balance = 5;
    gateway.generateImage.mockRejectedValueOnce(new Error("provider failed"));
    expect((await request({ mode: "assistant", custom: "/image cinematic poster" })).status).toBe(
      502,
    );
    expect(refunded.size).toBe(3);
    expect(balance).toBe(5);
  });
  it("sends an attachment to edit rather than generation", async () => {
    balance = 3;
    const result = await request({
      mode: "assistant",
      custom: "/edit warm colors",
      attachment: "data:image/jpeg;base64,/9j/AA==",
    });
    expect(result.status).toBe(200);
    expect(balance).toBe(1);
    expect(gateway.generateImage).toHaveBeenCalledWith(
      expect.any(String),
      expect.any(String),
      "data:image/jpeg;base64,/9j/AA==",
    );
  });
  it("returns a real last-credit reply, no free continuation", async () => {
    balance = 1;
    const q = { mode: "reply", text: "How are you?" };
    const r = await request(q);
    expect((await r.json()).suggestions.length).toBe(3);
    expect(balance).toBe(0);
    expect((await request(q)).status).toBe(402);
  });
  it("rejects edits without photos before charging", async () => {
    balance = 1;
    expect((await request({ mode: "assistant", custom: "/edit change colors" })).status).toBe(400);
    expect(balance).toBe(1);
  });
  it("keeps memory and instructions out of automatic action output", () => {
    expect(normalizeParsedResult(output("Hello"), true).actions).toEqual([]);
    expect(() =>
      normalizeParsedResult(
        output("Resend the screenshot please", "Hi", "Hello"),
        false,
        "you free?",
      ),
    ).toThrow();
    expect(() => normalizeParsedResult(output("Hi", "Hi", "Hello"), false, "you free?")).toThrow();
  });
  it("preserves a request for an image prompt as text", () => {
    expect(analyzeImageRequest("write a prompt to create a photo").isImageRequest).toBe(false);
    expect(analyzeImageRequest("/image simple sketch").credits).toBe(1);
    expect(analyzeImageRequest("Draw a red panda").isImageRequest).toBe(true);
    expect(analyzeImageRequest("Draw a conclusion from my notes").isImageRequest).toBe(false);
    expect(analyzeImageRequest("/image moonlight").credits).toBe(2);
    expect(analyzeImageRequest("/image detailed logo").credits).toBe(3);
  });
  it("delivers three distinct English replies and one assistant answer", async () => {
    balance = 4;
    const replies = await request({
      mode: "reply",
      text: "Kaise ho?",
      language: "English",
      tone: "Friendly",
    });
    expect(replies.status).toBe(200);
    expect((await replies.json()).suggestions).toHaveLength(3);
    expect(gateway.structuredAnswer).toHaveBeenCalledWith(
      expect.objectContaining({
        instructions: expect.stringContaining("requested text in English"),
        assistant: false,
        brief: expect.stringContaining("Friendly"),
      }),
    );
    const answer = await request({
      mode: "assistant",
      custom: "Write a hook",
      language: "English",
    });
    expect(answer.status).toBe(200);
    expect((await answer.json()).suggestions).toHaveLength(1);
    expect(gateway.structuredAnswer).toHaveBeenLastCalledWith(
      expect.objectContaining({
        instructions: expect.stringContaining("requested text in English"),
        assistant: true,
      }),
    );
  });
  for (const mode of ["reply", "assistant"]) {
    for (const status of [429, 50301]) {
      it("refunds " + mode + " after Gemini status " + status, async () => {
        balance = 4;
        gateway.structuredAnswer.mockRejectedValueOnce({ status });
        const response = await request({
          mode,
          text: "Can we meet tomorrow?",
          custom: "Write one line",
        });
        expect(response.status).toBe(502);
        expect(gateway.structuredAnswer).toHaveBeenCalledTimes(1);
        expect(balance).toBe(4);
        expect(charges.size).toBeGreaterThan(0);
        expect(charges).toEqual(refunded);
      });
    }
  }
});

describe("user-selected draft composers", () => {
  for (const draftKind of ["gmail", "whatsapp"])
    it("writes a text-only " + draftKind + " draft with no executable action", async () => {
      balance = 4;
      gateway.structuredAnswer.mockResolvedValueOnce(
        output("Subject: Update\n\nPlease confirm the time."),
      );
      const res = await request({
        mode: "assistant",
        draftKind,
        language: "French",
        custom: "Kal ki meeting ka time confirm karo",
        autoMemory: true,
      });
      expect(res.status).toBe(200);
      expect(await res.json()).toMatchObject({
        actions: [],
        continueLoop: false,
        creditsUsed: 2,
        creditsRemaining: 2,
      });
      expect(gateway.structuredAnswer.mock.calls[0]?.[0].instructions).toContain("text-only draft");
      expect(gateway.structuredAnswer.mock.calls[0]?.[0].instructions).not.toContain("in French.");
      expect(gateway.generateImage).not.toHaveBeenCalled();
    });
  it("rejects screen or previous-chat content in a composer without a charge", async () => {
    balance = 4;
    for (const extra of [
      { text: "sensitive screen" },
      { previousSteps: "old chat" },
      { images: ["data:image/jpeg;base64,QQ=="] },
      { draftKind: "bank" },
    ]) {
      expect(
        (
          await request({
            mode: "assistant",
            draftKind: "gmail",
            custom: "write a meeting reminder",
            ...extra,
          })
        ).status,
      ).toBe(400);
    }
    expect(balance).toBe(4);
    expect(gateway.structuredAnswer).not.toHaveBeenCalled();
  });
});
