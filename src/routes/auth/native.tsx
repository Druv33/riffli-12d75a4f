import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { supabase } from "@/integrations/supabase/client";
import { lovable } from "@/integrations/lovable";
import { Riff } from "@/components/Riff";
import { sealNativeSession, type NativeLoginRequest } from "@/lib/native-auth";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/native")({
  head: () =>
    pageMeta("Signing in · Riffli", "Finishing Google sign-in for the Riffli Android app."),
  component: NativeAuth,
});

const REQ_KEY = "riffli.native.v2";
type Pending = NativeLoginRequest & { created: number; started?: boolean };

function NativeAuth() {
  const [msg, setMsg] = useState("Opening Google…");
  const [link, setLink] = useState<string | null>(null);
  const [retry, setRetry] = useState(false);
  const [attempt, restart] = useState(0);
  useEffect(() => {
    let closed = false,
      finished = false;
    let timer: number | undefined;
    let unsub = () => {};
    const fail = (message: string, again = true) => {
      if (closed || finished) return;
      finished = true;
      window.clearTimeout(timer);
      setMsg(message);
      setRetry(again);
    };
    async function run() {
      if (closed) return;
      const params = new URLSearchParams(location.search);
      const fragment = new URLSearchParams(location.hash.slice(1));
      const state = params.get("state"),
        publicKey = params.get("publicKey");
      const fresh = !!(state && publicKey);
      let request: Pending;
      try {
        request = fresh
          ? { state: state!, publicKey: publicKey!, created: Date.now() }
          : JSON.parse(sessionStorage.getItem(REQ_KEY) || "null");
        if (
          !request ||
          !/^[a-f0-9-]{36}$/i.test(request.state) ||
          !/^[a-zA-Z0-9_-]{350,480}$/.test(request.publicKey) ||
          !Number.isFinite(request.created) ||
          Date.now() - request.created > 900000
        ) {
          fail("This sign-in expired. Start again inside Riffli.", false);
          return;
        }
        sessionStorage.setItem(REQ_KEY, JSON.stringify(request));
      } catch {
        fail("Open Riffli and try again in a browser with storage enabled.", false);
        return;
      }
      history.replaceState(history.state, "", "/auth/native");
      if (!fresh && !request.started && !attempt) {
        fail("Start Google sign-in again.");
        return;
      }
      if (fresh || attempt > 0) {
        request.started = false;
        sessionStorage.setItem(REQ_KEY, JSON.stringify(request));
        setMsg("Opening Google…");
        setRetry(false);
        // Only start a new account choice from an explicit launch or retry.
        // Don't pass an existing browser account to a new public key.
        const previous = await supabase.auth.getSession();
        if (closed) return;
        if (previous.data.session) {
          const out = await supabase.auth.signOut({ scope: "local" });
          if (out.error) throw out.error;
        }
        if (closed) return;
        request.started = true;
        sessionStorage.setItem(REQ_KEY, JSON.stringify(request));
        const result = await lovable.auth.signInWithOAuth("google", {
          redirect_uri: location.origin,
          extraParams: { prompt: "select_account" },
        });
        if (result.error) throw result.error;
        if (result.redirected) return;
      }
      if (params.has("error") || fragment.has("error")) {
        fail("Google sign-in was cancelled or declined.");
        return;
      }
      setMsg("Finishing Google sign-in…");
      let sealing = false;
      async function deliver(session: { access_token: string; refresh_token: string }) {
        if (closed || finished || sealing) return;
        sealing = true;
        try {
          const url = await sealNativeSession(request, {
            access_token: session.access_token,
            refresh_token: session.refresh_token,
          });
          if (closed || finished) return;
          window.clearTimeout(timer);
          sessionStorage.removeItem(REQ_KEY);
          finished = true;
          setLink(url);
          setMsg("Signed in. Tap below if Riffli doesn’t open.");
          location.replace(url);
        } catch {
          fail("Couldn’t return to Riffli. Please try Google again.");
        }
      }
      timer = window.setTimeout(
        () => fail("Google hasn’t returned a session. Check your connection and try again."),
        15000,
      );
      const { data } = supabase.auth.onAuthStateChange((event, session) => {
        if (session && (event === "SIGNED_IN" || event === "TOKEN_REFRESHED"))
          void deliver(session);
      });
      unsub = () => data.subscription.unsubscribe();
      const current = await supabase.auth.getSession();
      if (closed || finished || sealing) return;
      if (current.data.session) return deliver(current.data.session);
      // Some custom tabs return only the two tokens, without expires_in or token_type.
      const access_token = fragment.get("access_token"),
        refresh_token = fragment.get("refresh_token");
      if (access_token && refresh_token) {
        const res = await supabase.auth.setSession({ access_token, refresh_token });
        if (res.data.session) return deliver(res.data.session);
        if (res.error) throw res.error;
      } else if (params.get("code")) {
        const result = await supabase.auth.exchangeCodeForSession(params.get("code")!);
        if (result.data.session) return deliver(result.data.session);
        if (result.error) throw result.error;
      }
    }
    const start = window.setTimeout(
      () => void run().catch(() => fail("Google could not connect to Riffli. Try again.")),
      0,
    );
    return () => {
      closed = true;
      window.clearTimeout(start);
      window.clearTimeout(timer);
      unsub();
    };
  }, [attempt]);
  return (
    <main className="select-none grid min-h-dvh place-items-center bg-background px-6 text-center">
      <div className="max-w-xs">
        <Riff mood={link ? "success" : "thinking"} size={104} className="mx-auto" />
        <p className="mt-4 text-lg font-extrabold">{msg}</p>
        {retry && (
          <button
            className="btn-3d mt-5 w-full rounded-2xl py-4 font-bold"
            onClick={() => restart((v) => v + 1)}
          >
            Try Google again
          </button>
        )}
        {link && (
          <a
            href={link}
            className="btn-3d mt-5 inline-flex h-13 w-full items-center justify-center rounded-2xl px-8 font-black"
          >
            Open Riffli
          </a>
        )}
      </div>
    </main>
  );
}
