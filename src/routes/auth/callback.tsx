import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { supabase } from "@/integrations/supabase/client";
import { Riff } from "@/components/Riff";
import { authCode, consumeLogin } from "@/lib/native-auth";
import { Riff as Phone, isAndroidApp } from "@/lib/native";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/callback")({
  head: () => pageMeta("Welcome back · Riffli", "Completing Google sign-in."),
  component: Callback,
});

function Callback() {
  const [failed, fail] = useState(false);
  useEffect(() => {
    const finish = async () => {
      const native = isAndroidApp();
      const params = new URLSearchParams(native ? location.hash.slice(1) : location.search);
      history.replaceState(history.state, "", "/auth/callback");
      const code = authCode(params);
      consumeLogin(native);
      const { data, error } = await supabase.auth.exchangeCodeForSession(code);
      if (error || !data.session) throw new Error("Try signing in again");
      if (native)
        await Phone.syncAuthTokens({
          accessToken: data.session.access_token,
          refreshToken: data.session.refresh_token,
        }).catch(() => {});
      location.replace("/");
    };
    const timer = setTimeout(() => void finish().catch(() => fail(true)), 0);
    return () => clearTimeout(timer);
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
            <p className="mt-2">
              Return to the app or browser where you started and choose your Google account again.
            </p>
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
