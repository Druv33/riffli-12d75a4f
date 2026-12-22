// @vitest-environment node
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
const auth = vi.hoisted(() => vi.fn());
vi.mock("@/lib/auth-api", async (orig) => ({
  ...(await orig<typeof import("@/lib/auth-api")>()),
  requireRequestUser: auth,
}));
import { handleLiveToken } from "@/lib/live-token.server";

const id = "6f55a123-5338-461f-bfa9-c80ce87000b5";
const body = { requestId: id, consent: "live-v1" };
let balance = 5;
const debits = new Set<string>(),
  reversals = new Set<string>();
const provider = vi.fn();
const supabase = {
  from: () => ({
    select: () => ({ eq: () => ({ maybeSingle: async () => ({ data: { balance } }) }) }),
  }),
  rpc: async (method: string, p: { p_reference: string }) => {
    const ref = p.p_reference;
    if (method === "spend_riffli_credit") {
      if (debits.has(ref)) return { error: { code: "23505" } };
      if (balance === 0) return { error: { message: "NO_CREDITS" } };
      debits.add(ref);
      balance--;
    } else if (method === "refund_riffli_credit" && debits.has(ref) && !reversals.has(ref)) {
      reversals.add(ref);
      balance++;
    }
    return { data: balance, error: null };
  },
};
const request = (b: unknown = body, signal?: AbortSignal) =>
  handleLiveToken(
    new Request("https://riffli.vercel.app/api/live-token", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(b),
      signal: signal ?? null,
    }),
  );
beforeEach(() => {
  balance = 5;
  debits.clear();
  reversals.clear();
  auth.mockReset().mockResolvedValue({ userId: "real-user", supabase });
  provider
    .mockReset()
    .mockImplementation(async () => Response.json({ name: "auth_tokens/synthetic-grant" }));
  vi.stubGlobal("fetch", provider);
  vi.stubEnv("GEMINI_API_KEY", "synthetic-test-secret");
});
afterEach(() => {
  vi.unstubAllGlobals();
  vi.unstubAllEnvs();
});
describe("prepaid live grants", () => {
  it("requires Google identity before checking the wallet", async () => {
    auth.mockRejectedValue(new Error("unauthenticated"));
    expect((await request()).status).toBe(401);
    expect(debits.size).toBe(0);
    expect(provider).not.toHaveBeenCalled();
  });
  for (const payload of [
    {},
    { ...body, consent: false },
    { ...body, userId: "other" },
    { ...body, seconds: 500 },
    { ...body, tools: [] },
    { ...body, credits: 0 },
    { ...body, requestId: "x" },
  ]) {
    it("rejects " + JSON.stringify(payload) + " without spending", async () => {
      expect((await request(payload)).status).toBe(400);
      expect(balance).toBe(5);
      expect(provider).not.toHaveBeenCalled();
    });
  }
  for (const available of [0, 1])
    it("blocks live at " + available + " and restores any partial debit", async () => {
      balance = available;
      const r = await request();
      expect(r.status).toBe(402);
      expect((await r.json()).requiredCredits).toBe(2);
      expect(balance).toBe(available);
      expect(reversals.size).toBe(available);
      expect(provider).not.toHaveBeenCalled();
    });
  it("reserves exactly two credits for one 30 second connection with a locked model", async () => {
    balance = 2;
    const before = Date.now();
    const r = await request();
    expect(r.status).toBe(200);
    expect(r.headers.get("cache-control")).toContain("no-store");
    const result = await r.json();
    expect(result).toMatchObject({
      creditsRemaining: 0,
      creditsUsed: 2,
      seconds: 30,
      version: "v1beta",
      model: "models/gemini-live-1",
    });
    expect(JSON.stringify(result)).not.toMatch(
      /synthetic-test-secret|systemInstruction|tools|real-user/,
    );
    const [url, init] = provider.mock.calls[0]!;
    expect(url).toBe("https://generativelanguage.googleapis.com/v1beta/auth_tokens");
    const req = JSON.parse(init.body);
    expect(req.uses).toBe(1);
    expect(init.redirect).toBe("error");
    expect(Date.parse(req.newSessionExpireTime) - before).toBeLessThanOrEqual(17000);
    expect(Date.parse(req.expireTime) - before).toBeLessThanOrEqual(49000);
    expect(req.bidiGenerateContentSetup.model).toEqual(result.model);
    expect(req.bidiGenerateContentSetup.sessionResumption).toBeUndefined();
    const names = req.bidiGenerateContentSetup.tools[0].functionDeclarations.map(
      (d: { name: string }) => d.name,
    );
    expect(names).toEqual([
      "inspect_screen",
      "open_app",
      "click_text",
      "tap",
      "swipe",
      "draw_path",
      "type_text",
      "long_press",
      "drag",
      "press_system",
      "set_volume",
      "wait",
      "ask_user",
      "task_done",
      "stop_session",
    ]);
    expect(balance).toBe(0);
    expect(reversals.size).toBe(0);
    for (const ref of debits) {
      expect(ref).toMatch(/^real-user:live:[0-9a-f]{64}#[12]$/);
      expect(ref).not.toContain(id);
    }
  });
  it("refuses replay even when the wallet can pay twice", async () => {
    const outcomes = await Promise.all([request(), request()]);
    expect(outcomes.map((r) => r.status).sort()).toEqual([200, 409]);
    expect(balance).toBe(3);
    expect(provider).toHaveBeenCalledOnce();
  });
  it("stops when server credentials are unavailable", async () => {
    vi.stubEnv("GEMINI_API_KEY", "");
    expect((await request()).status).toBe(503);
    expect(balance).toBe(5);
  });
  for (const status of [200, 400, 403, 429, 500])
    it("refunds bad provider payload or status " + status, async () => {
      provider.mockResolvedValueOnce(
        Response.json({ name: "not-a-live-grant", reason: "internal" }, { status }),
      );
      const result = await request();
      expect(result.status).toBe(503);
      expect(await result.text()).not.toContain("internal");
      expect(reversals).toEqual(debits);
      expect(balance).toBe(5);
    });
  it("refunds when a live start is aborted before delivery", async () => {
    const controller = new AbortController();
    provider.mockImplementation(async () => {
      controller.abort();
      return Response.json({ name: "auth_tokens/synthetic-grant" });
    });
    expect((await request(body, controller.signal)).status).toBe(503);
    expect(balance).toBe(5);
  });
});
