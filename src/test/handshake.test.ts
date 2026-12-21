import { webcrypto } from "node:crypto";
import { beforeEach, afterEach, expect, it, vi } from "vitest";
import {
  beginNativeSession,
  openNativeSession,
  acceptPair,
  sealNativeSession,
  oauthDetail,
} from "../lib/handshake";
beforeEach(() => {
  const m = new Map<string, string>();
  vi.stubGlobal("crypto", webcrypto);
  const store = {
    getItem: (k: string) => m.get(k) ?? null,
    setItem: (k: string, v: string) => m.set(k, v),
    removeItem: (k: string) => m.delete(k),
  };
  vi.stubGlobal("sessionStorage", store);
  vi.stubGlobal("localStorage", store);
});
afterEach(() => vi.unstubAllGlobals());
it("delivers a sealed Google session once to the initiating WebView", async () => {
  const start = new URL(await beginNativeSession("https://riffli.vercel.app"));
  const pair = await acceptPair(start.searchParams);
  const tokens = { access_token: "fixture-access", refresh_token: "fixture-refresh" };
  const uri = await sealNativeSession(pair, tokens);
  expect(uri).not.toMatch(/fixture|token/);
  const params = new URLSearchParams(new URL(uri).hash.slice(1));
  const wrong = new URLSearchParams(params);
  wrong.set("state", "a".repeat(43));
  await expect(openNativeSession(wrong)).rejects.toThrow();
  expect(await openNativeSession(params)).toEqual(tokens);
  await expect(openNativeSession(params)).rejects.toThrow();
});
it("rejects invalid pairing and explains errors without rendering credentials", async () => {
  await expect(acceptPair(new URLSearchParams("state=bad&publicKey=bad"))).rejects.toThrow();
  expect(
    oauthDetail(new URLSearchParams("error=access_denied&error_description=private")),
  ).not.toContain("private");
});
