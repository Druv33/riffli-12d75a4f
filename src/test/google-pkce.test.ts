import { createHash, webcrypto } from "node:crypto";
import { createClient } from "@supabase/supabase-js";
import { afterEach, expect, it, vi } from "vitest";
import { authCode, beginLogin, consumeLogin, nativeReturn } from "@/lib/native-auth";

afterEach(() => {
  vi.unstubAllGlobals();
  localStorage.clear();
});

for (const native of [false, true]) {
  it(`exchanges an S256 code inside the initiating ${native ? "Android WebView" : "browser"}`, async () => {
    // Use the pinned SDK and a synthetic response. No real account or network access.
    vi.stubGlobal("crypto", webcrypto);
    const origin = "https://riffli.vercel.app";
    const issuer = "https://fixture.supabase.co";
    const redirectTo = origin + (native ? "/auth/native" : "/auth/callback");
    const code = "test-issued-once-1234567890";
    let receivedChallenge = "";
    const transport = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
      const endpoint = new URL(String(url));
      expect(endpoint.origin + endpoint.pathname).toBe(issuer + "/auth/v1/token");
      expect(endpoint.searchParams.get("grant_type")).toBe("pkce");
      const payload = JSON.parse(String(init?.body));
      expect(payload.auth_code).toBe(code);
      receivedChallenge = createHash("sha256").update(payload.code_verifier).digest("base64url");
      return Response.json({
        user: { id: "user-test", app_metadata: { provider: "google" } },
        token_type: "bearer",
        access_token: "fake-access",
        refresh_token: "fake-refresh",
        expires_in: 3600,
      });
    });
    const sb = createClient(issuer, "fixture", {
      auth: {
        storage: localStorage,
        storageKey: "test-pkce-" + String(native),
        flowType: "pkce",
        autoRefreshToken: false,
        persistSession: true,
        detectSessionInUrl: false,
      },
      global: { fetch: transport },
    });
    beginLogin(native);
    const start = await sb.auth.signInWithOAuth({
      provider: "google",
      options: { redirectTo, skipBrowserRedirect: true, queryParams: { prompt: "select_account" } },
    });
    expect(start.error).toBeNull();
    const auth = new URL(start.data.url!);
    expect(auth.searchParams.get("redirect_to")).toBe(redirectTo);
    expect(auth.searchParams.get("code_challenge_method")?.toLowerCase()).toBe("s256");
    expect(auth.searchParams.get("prompt")).toBe("select_account");
    const response = "?code=" + code;
    const part = native ? new URL(nativeReturn(response)).hash.slice(1) : response;
    const received = authCode(new URLSearchParams(part));
    consumeLogin(native);
    const result = await sb.auth.exchangeCodeForSession(received);
    expect(result.error).toBeNull();
    expect(result.data.session?.user.id).toEqual("user-test");
    expect(receivedChallenge).toBe(auth.searchParams.get("code_challenge"));
    expect(transport).toHaveBeenCalledTimes(1);
    expect(() => consumeLogin(native)).toThrow();
    sb.auth.stopAutoRefresh();
  });
}
