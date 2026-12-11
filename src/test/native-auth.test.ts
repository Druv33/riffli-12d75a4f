import { webcrypto } from "node:crypto";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { beginNativeLogin, openNativeSession, sealNativeSession } from "@/lib/native-auth";

beforeEach(() => { vi.stubGlobal("crypto", webcrypto); sessionStorage.clear(); localStorage.clear(); });
describe("phone login handoff", () => {
  it("returns only to the launching app, once, without plaintext credentials", async () => {
    const request = await beginNativeLogin();
    const session = { access_token: "private-access", refresh_token: "private-refresh" };
    const url = await sealNativeSession(request, session);
    expect(url).not.toContain(session.access_token);
    expect(url).not.toContain(session.refresh_token);
    expect(await openNativeSession(url.slice(url.indexOf("#")))).toEqual(session);
    await expect(openNativeSession(url.slice(url.indexOf("#")))).rejects.toThrow();
  });
  it("rejects another login request", async () => {
    const request = await beginNativeLogin();
    const url = await sealNativeSession(request, { access_token: "a", refresh_token: "r" });
    await beginNativeLogin();
    await expect(openNativeSession(url.slice(url.indexOf("#")))).rejects.toThrow();
  });
  it("rejects changed ciphertext", async () => {
    const request = await beginNativeLogin();
    const url = await sealNativeSession(request, { access_token: "a", refresh_token: "r" });
    const p = new URLSearchParams(url.slice(url.indexOf("#") + 1));
    p.set("payload", "AAAA");
    await expect(openNativeSession(p.toString())).rejects.toThrow();
  });
});
