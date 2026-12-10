import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { supabase } from "@/integrations/supabase/client";
import { Riff } from "@/components/Riff";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/callback")({
  head: () => pageMeta("Welcome back · Riffli", "Finishing sign-in."),
  component: Callback,
});

function Callback() {
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    const p = new URLSearchParams(window.location.hash.slice(1));
    const access_token = p.get("access_token"), refresh_token = p.get("refresh_token");
    history.replaceState(null, "", "/auth/callback");
    if (!access_token || !refresh_token) { setFailed(true); return; }
    supabase.auth.setSession({ access_token, refresh_token })
      .then(({ error }) => { if (error) setFailed(true); else window.location.replace("/"); })
      .catch(() => setFailed(true));
  }, []);
  return <main className="grid min-h-dvh place-items-center bg-background px-6 text-center"><div><Riff mood={failed ? "curious" : "happy"} size={96} /><p className="mt-3 text-lg font-extrabold">{failed ? "Sign-in didn't finish. Please try again." : "Signing you in…"}</p>{failed && <a href="/" className="btn-3d mt-5 inline-flex h-12 items-center rounded-2xl px-8 font-black">Back</a>}</div></main>;
}
