import { describe, it, expect, vi, beforeEach } from "vitest";
import { handleNativeRequest } from "@/lib/native-api.server";
import { SessionError } from "@/lib/auth-api";

const m = vi.hoisted(() => ({
  auth: vi.fn(),
  spend: vi.fn(),
  refund: vi.fn(),
  generate: vi.fn(),
  insert: vi.fn(),
}));
vi.mock("@/lib/auth-api", () => ({
  SessionError: class extends Error {},
  requireRequestUser: m.auth,
  reserveCredit: m.spend,
  refundCredit: m.refund,
}));
vi.mock("@/lib/reply.server", () => ({ generateReplies: m.generate }));
const call = (payload: object) =>
  handleNativeRequest(
    new Request("https://example.org/api/reply", { method: "POST", body: JSON.stringify(payload) }),
  );
const info = { mode: "assistant", custom: "a".repeat(650), reference: "account:reference" };
beforeEach(() => {
  vi.resetAllMocks();
  m.auth.mockResolvedValue({ userId: "account", supabase: { from: () => ({ insert: m.insert }) } });
  m.spend.mockResolvedValue({ balance: 11406 });
  m.generate.mockResolvedValue({ suggestions: [{ label: "Summary", text: "Summary of data" }] });
  m.insert.mockResolvedValue({ error: null });
});
describe("native wallet, auth and save", () => {
  it("accepts long prompts and returns the verified wallet balance", async () => {
    const r = await call({ ...info, creditsRemaining: 9999, customApiKey: "discard" });
    expect((await r.json()).creditsRemaining).toBe(11406);
    expect(m.generate.mock.calls[0]?.[0]).not.toHaveProperty("customApiKey");
    expect(m.spend).toHaveBeenCalledOnce();
  });
  it("only treats a rejected session as 401", async () => {
    m.auth
      .mockRejectedValueOnce(new SessionError("invalid"))
      .mockRejectedValueOnce(new Error("offline"));
    expect((await call(info)).status).toBe(401);
    expect((await call(info)).status).toBe(503);
    expect(m.spend).not.toHaveBeenCalled();
  });
  it("distinguishes an empty wallet from provider failure", async () => {
    m.spend.mockRejectedValueOnce({ message: "NO_CREDITS" });
    const r = await call(info);
    expect(r.status).toBe(402);
    expect((await r.json()).errorCode).toBe("NO_CREDITS");
    expect(m.generate).not.toHaveBeenCalled();
    expect(m.refund).not.toHaveBeenCalled();
  });
  it("refunds provider failures and thrown exceptions once per request", async () => {
    m.generate
      .mockResolvedValueOnce({ suggestions: [], error: "Cloud AI unavailable" })
      .mockRejectedValueOnce(new Error("timeout"));
    expect((await call(info)).status).toBe(502);
    expect((await call({ ...info, reference: "account:other" })).status).toBe(502);
    expect(m.refund).toHaveBeenCalledTimes(2);
  });
  it("does not authorize a second generation if the refund failed", async () => {
    m.generate.mockRejectedValueOnce(new Error("timeout"));
    m.refund.mockRejectedValueOnce(new Error("db unavailable"));
    expect((await (await call(info)).json()).errorCode).toBe("REFUND_PENDING");
  });
  it("saves to the signed-in user without generation or wallet charges", async () => {
    expect(
      (await call({ operation: "save", text: "Thank you", label: "Natural", user_id: "someone" }))
        .status,
    ).toBe(200);
    expect(m.insert).toHaveBeenCalledWith({
      user_id: "account",
      text: "Thank you",
      label: "Natural",
    });
    expect(m.spend).not.toHaveBeenCalled();
    expect(m.generate).not.toHaveBeenCalled();
  });
  it("validates wallet references and limits oversized requests", async () => {
    expect((await call({ ...info, reference: "other:reference" })).status).toBe(400);
    expect((await call({ ...info, custom: "x".repeat(2401) })).status).toBe(400);
    expect(m.spend).not.toHaveBeenCalled();
  });
  it("checks image input and supported album sizes before charging", async () => {
    const img = "data:image/jpeg;base64,AA==";
    expect((await call({ ...info, imagePrompt: true })).status).toBe(400);
    expect((await call({ ...info, albumReview: true, images: [img] })).status).toBe(400);
    expect((await call({ ...info, albumReview: true, images: Array(5).fill(img) })).status).toBe(
      400,
    );
    expect(m.spend).not.toHaveBeenCalled();
    expect((await call({ ...info, albumReview: true, images: [img, img] })).status).toBe(200);
    expect(m.spend).toHaveBeenCalledOnce();
  });
  it("does not bill saves from previously installed builds", async () => {
    expect((await call({ action: "save", text: "Saved draft", label: "Natural" })).status).toBe(
      200,
    );
    expect(m.spend).not.toHaveBeenCalled();
    expect(m.insert).toHaveBeenCalledOnce();
  });
  it("rejects obsolete device receipts before billing", async () => {
    const r = await call({ operation: "deviceComplete", reference: info.reference });
    expect(r.status).toBe(400);
    expect(m.spend).not.toHaveBeenCalled();
  });
});
