import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { supabase } from "@/integrations/supabase/client";
import { lovable } from "@/integrations/lovable";
import { Riff } from "@/components/Riff";
import { sealNativeSession, type NativeLoginRequest } from "@/lib/native-auth";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/native")({
  head: () => pageMeta("Signing in · Riffli", "Finishing Google sign-in for the Riffli Android app."),
  component: NativeAuth,
});

// Opened in the phone browser by the Android app. Signs in with Google there, then hands the session back to the app.
function NativeAuth() {
  const [msg, setMsg] = useState("Opening Google…");
  const [link, setLink] = useState<string | null>(null);
  useEffect(() => {
    let done = false;
    const params = new URLSearchParams(window.location.search);
    const cached = sessionStorage.getItem("riffli-native-request");
    const request: NativeLoginRequest | null = params.get("state") && params.get("publicKey")
      ? { state: params.get("state")!, publicKey: params.get("publicKey")! }
      : cached ? JSON.parse(cached) : null;
    if (!request) { setMsg("Open sign-in from the Riffli app to continue."); return; }
    sessionStorage.setItem("riffli-native-request", JSON.stringify(request));
    const handOff = async (access_token: string, refresh_token: string) => {
      if (done) return; done = true;
      try {
        const url = await sealNativeSession(request, { access_token, refresh_token });
        setLink(url); setMsg("Signed in! Tap below to return to Riffli.");
        sessionStorage.removeItem("riffli-native-request");
        sessionStorage.removeItem("riffli-native-started");
        window.location.href = url;
      } catch { setMsg("Sign-in didn't finish. Go back to Riffli and try again."); }
    };
    const returning = sessionStorage.getItem("riffli-native-started") === request.state;
    const { data } = supabase.auth.onAuthStateChange((event, s) => { if (s && (returning || event === "SIGNED_IN")) void handOff(s.access_token, s.refresh_token); });
    const start = async () => {
      if (returning) {
        const { data: d } = await supabase.auth.getSession();
        if (d.session) await handOff(d.session.access_token, d.session.refresh_token);
        else setMsg("Sign-in didn't finish. Go back to Riffli and try again.");
        return;
      }
      // Existing browser sessions must not silently choose a different account.
      await supabase.auth.signOut({ scope: "local" });
      sessionStorage.setItem("riffli-native-started", request.state);
      const r = await lovable.auth.signInWithOAuth("google", { redirect_uri: `${window.location.origin}/auth/native`, extraParams: { prompt: "select_account" } });
      if (r.error) { sessionStorage.removeItem("riffli-native-started"); setMsg("Google sign-in could not start. Go back to Riffli and try again."); }
    };
    void start();
    return () => data.subscription.unsubscribe();
  }, []);
  return <main className="grid min-h-dvh place-items-center bg-background px-6 text-center"><div><Riff mood="thinking" size={96} /><p className="mt-3 text-lg font-extrabold">{msg}</p>{link && <a href={link} className="btn-3d mt-5 inline-flex h-12 items-center rounded-2xl px-8 font-black">Open Riffli</a>}</div></main>;
}
