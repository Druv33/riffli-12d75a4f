import { it, expect, vi, afterEach } from "vitest";
import { structuredAnswer, transcribeAudio } from "@/lib/gemini.server";
import { verifyWithGooglePlayApi } from "@/lib/play-billing.server";
afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});
it("keeps the key in a server header and separates instructions from screenshots", async () => {
  const fetcher = vi.fn().mockResolvedValue(
    Response.json({
      candidates: [{ content: { parts: [{ thought: true, text: "hidden" }, { text: "{}" }] } }],
    }),
  );
  vi.stubGlobal("fetch", fetcher);
  vi.stubEnv("GEMINI_API_KEY", "unit-test-only");
  expect(
    await structuredAnswer({
      images: ["data:image/png;base64,aGk="],
      brief: "user",
      instructions: "system",
      schema: { type: "object" },
      assistant: false,
    }),
  ).toBe("{}");
  const [url, params] = fetcher.mock.calls[0]!;
  expect(url).toContain("generativelanguage.googleapis.com");
  expect(url).not.toContain("unit-test-only");
  expect(params.headers["x-goog-api-key"]).toBe("unit-test-only");
  const body = JSON.parse(params.body);
  expect(body.systemInstruction.parts[0].text).toBe("system");
  expect(body.contents[0].parts[1].inlineData.mimeType).toBe("image/png");
  expect(body.generationConfig.responseMimeType).toBe("application/json");
});
it("fails closed without provider credentials", async () => {
  vi.stubEnv("GEMINI_API_KEY", "");
  vi.stubEnv("GOOGLE_PLAY_SERVICE_ACCOUNT_JSON", "");
  const fetcher = vi.fn();
  vi.stubGlobal("fetch", fetcher);
  await expect(transcribeAudio("test")).rejects.toThrow();
  expect(
    (
      await verifyWithGooglePlayApi({
        userId: "example",
        packageName: "test",
        productId: "test",
        purchaseToken: "test",
      })
    ).verified,
  ).toBe(false);
  expect(fetcher).not.toHaveBeenCalled();
});
