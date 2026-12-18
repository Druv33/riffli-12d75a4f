import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { supabase } from "@/integrations/supabase/client";
import { Riff } from "@/components/Riff";
import { Link } from "@tanstack/react-router";
import { openNativeSession } from "@/lib/native-auth";
import { Riff as RiffNative, isAndroidApp } from "@/lib/native";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/callback")({
  head: () => pageMeta("Welcome back · Riffli", "Finishing sign-in."),
  component: Callback,
});

function Callback() {
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    const fragment = window.location.hash;
    history.replaceState(history.state, "", "/auth/callback");
    openNativeSession(fragment)
      .then(async (session) => {
        const res = await supabase.auth.setSession(session);
        if (res.error || !res.data.session) throw res.error ?? new Error("Session missing");
        const active = res.data.session;
        if (isAndroidApp()) {
          await RiffNative.syncAuthTokens({
            accessToken: active.access_token,
            refreshToken: active.refresh_token,
          }).catch(() => {});
        }
        window.location.replace("/");
      })
      .catch(() => setFailed(true));
  }, []);
  return (
    <main className="grid min-h-dvh place-items-center bg-background px-6 text-center">
      <div>
        <Riff mood={failed ? "curious" : "happy"} size={96} />
        <p className="mt-3 text-lg font-extrabold">
          {failed ? "Sign-in didn't finish. Please try again." : "Signing you in…"}
        </p>
        {failed && (
          <Link
            to="/"
            className="btn-3d mt-5 inline-flex h-12 items-center rounded-2xl px-8 font-black"
          >
            Back
          </Link>
        )}
      </div>
    </main>
  );
}
