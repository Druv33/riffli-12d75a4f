import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { supabase } from "@/integrations/supabase/client";
import { lovable } from "@/integrations/lovable";
import { Riff } from "@/components/Riff";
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
    const handOff = (access: string, refresh: string) => {
      if (done) return; done = true;
      const url = `riffli://auth#access_token=${encodeURIComponent(access)}&refresh_token=${encodeURIComponent(refresh)}`;
      setLink(url); setMsg("Signed in! Returning to Riffli…");
      window.location.href = url;
      void supabase.auth.signOut({ scope: "local" });
    };
    const { data } = supabase.auth.onAuthStateChange((_e, s) => { if (s) handOff(s.access_token, s.refresh_token); });
    supabase.auth.getSession().then(async ({ data: d }) => {
      if (d.session) return handOff(d.session.access_token, d.session.refresh_token);
      if (sessionStorage.getItem("riffli-native-started")) return;
      sessionStorage.setItem("riffli-native-started", "1");
      const r = await lovable.auth.signInWithOAuth("google", { redirect_uri: `${window.location.origin}/auth/native`, extraParams: { prompt: "select_account" } });
      if (r.error) { sessionStorage.removeItem("riffli-native-started"); setMsg("Google sign-in could not start. Go back to Riffli and try again."); }
    });
    return () => data.subscription.unsubscribe();
  }, []);
  return <main className="grid min-h-dvh place-items-center bg-background px-6 text-center"><div><Riff mood="thinking" size={96} /><p className="mt-3 text-lg font-extrabold">{msg}</p>{link && <a href={link} className="btn-3d mt-5 inline-flex h-12 items-center rounded-2xl px-8 font-black">Open Riffli</a>}</div></main>;
}
