import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useRef, useState } from "react";
import { supabase } from "@/integrations/supabase/client";
import { Riff } from "@/components/Riff";
import { openNativeSession, oauthDetail } from "@/lib/handshake";
import { authCode, consumeLogin } from "@/lib/native-auth";
import { Riff as Phone, isAndroidApp } from "@/lib/native";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/callback")({
  head: () => pageMeta("Welcome back · Riffli", "Completing Google sign-in."),
  component: Callback,
});

function Callback() {
  const callbackConsumed = useRef(false);
  const [failed, fail] = useState("");
  useEffect(() => {
    if (callbackConsumed.current) return;
    callbackConsumed.current = true;
    const native = isAndroidApp();
    const rawHash = location.hash.slice(1);
    const rawSearch = location.search;
    const finish = async () => {
      const params = new URLSearchParams(native && rawHash ? rawHash : rawSearch || rawHash);
      if (params.has("error") || params.has("error_description") || params.has("error_code")) {
        fail(oauthDetail(params));
        return;
      }
      const sealed = native && params.has("sealed");
      const directAccess = params.get("access_token") || "";
      const directRefresh = params.get("refresh_token") || "";
      let pair = sealed ? await openNativeSession(params).catch(() => null) : null;
      if (!pair && directAccess && directRefresh) {
        pair = { access_token: directAccess, refresh_token: directRefresh };
      }
      const code = pair ? "" : authCode(params);

      let activeSession = null;
      if (!pair && !code) {
        await new Promise((r) => setTimeout(r, 300));
        const existing = await supabase.auth.getSession();
        if (existing.data.session) {
          activeSession = existing.data.session;
        } else {
          throw new Error("Try signing in again");
        }
      } else {
        consumeLogin(native);
        for (let attempt = 0; attempt < 2 && !activeSession; attempt++) {
          const { data, error } = pair
            ? await supabase.auth.setSession(pair)
            : await supabase.auth.exchangeCodeForSession(code);
          if (!error && data.session) {
            activeSession = data.session;
            break;
          }
          const existing = await supabase.auth.getSession();
          if (existing.data.session) {
            activeSession = existing.data.session;
            break;
          }
          if (attempt === 0) await new Promise((r) => setTimeout(r, 600));
        }
        if (!activeSession) throw new Error("Try signing in again");
      }
      try {
        history.replaceState(history.state, "", "/auth/callback");
      } catch {}
      try {
        localStorage.setItem("riffli-has-signed-in", "1");
      } catch {
        /* optional */
      }
      if (native)
        await Phone.syncAuthTokens({
          accessToken: activeSession.access_token,
          refreshToken: activeSession.refresh_token,
        });
      location.replace("/");
    };
    void finish().catch(async () => {
      try {
        const existing = await supabase.auth.getSession();
        if (existing.data.session) {
          if (native) {
            await Phone.syncAuthTokens({
              accessToken: existing.data.session.access_token,
              refreshToken: existing.data.session.refresh_token,
            });
          }
          location.replace("/");
          return;
        }
      } catch {}
      callbackConsumed.current = false;
      fail("Return to Riffli and choose your Google account again on this device.");
    });
  }, []);
  return (
    <main className="grid min-h-dvh place-items-center bg-background px-6 text-center">
      <div className="max-w-xs">
        <Riff mood={failed ? "curious" : "happy"} size={106} className="mx-auto" />
        <h1 className="mt-4 text-xl font-extrabold">
          {failed ? "Sign-in didn’t finish" : "Signing you in…"}
        </h1>
        {failed && (
          <>
            <p className="mt-2">{failed}</p>
            <a
              href="/"
              className="btn-3d mt-5 inline-flex h-12 items-center rounded-full px-8 font-bold"
            >
              Back to Riffli
            </a>
          </>
        )}
      </div>
    </main>
  );
}
