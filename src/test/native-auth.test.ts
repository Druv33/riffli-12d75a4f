import { beforeEach, describe, expect, it, vi } from "vitest";
import { authCode, nativeReturn, beginLogin, consumeLogin } from "@/lib/native-auth";
const code = "644cdbf7-157c-44cc-9d59-e3bc7e8c37aa";
beforeEach(() => {
  localStorage.clear();
  vi.useRealTimers();
});
describe("PKCE code handoff", () => {
  it("forwards only a one-time code", () =>
    expect(nativeReturn("?code=" + code + "&next=https://bad.invalid")).toBe(
      "riffli://auth#code=" + code,
    ));
  it("rejects token fragments, provider errors and duplicate codes", () => {
    for (const text of [
      "error=denied",
      "refresh_token=secret",
      "access_token=secret",
      "code=" + code,
      "code=%26token",
    ])
      expect(() => nativeReturn("?code=" + code + "&" + text)).toThrow();
  });
  it("binds redemption to the right client and prevents replay", () => {
    beginLogin(true);
    expect(() => consumeLogin(false)).toThrow();
    consumeLogin(true);
    expect(() => consumeLogin(true)).toThrow();
  });
  it("expires pending sign-ins", () => {
    vi.useFakeTimers();
    beginLogin(false);
    vi.advanceTimersByTime(901000);
    expect(() => consumeLogin(false)).toThrow();
    vi.useRealTimers();
  });
  it("rejects an empty callback", () => expect(() => authCode(new URLSearchParams())).toThrow());
});
