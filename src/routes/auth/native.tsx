import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useState, useCallback } from "react";
import { supabase } from "@/integrations/supabase/client";
import { lovable } from "@/integrations/lovable";
import { Riff } from "@/components/Riff";
import { sealNativeSession, type NativeLoginRequest } from "@/lib/native-auth";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/native")({
  head: () => pageMeta("Signing in · Riffli", "Finishing Google sign-in for the Riffli Android app."),
  component: NativeAuth,
});

const REQ_KEY = "riffli-native-request";
const STARTED_KEY = "riffli-native-started";

function readTemp(key: string): string | null {
  try {
    return sessionStorage.getItem(key) || localStorage.getItem(key);
  } catch {
    return null;
  }
}
function writeTemp(key: string, value: string) {
  try {
    sessionStorage.setItem(key, value);
  } catch {}
  try {
    localStorage.setItem(key, value);
  } catch {}
}
function clearTemp(key: string) {
  try {
    sessionStorage.removeItem(key);
  } catch {}
  try {
    localStorage.removeItem(key);
  } catch {}
}

// Opened in the phone browser by the Android app. Signs in with Google there, then hands the session back to the app.
function NativeAuth() {
  const [msg, setMsg] = useState("Opening Google…");
  const [link, setLink] = useState<string | null>(null);
  const [canRetry, setCanRetry] = useState(false);
  const [attempt, setAttempt] = useState(0);

  const retrySignIn = useCallback(() => {
    clearTemp(STARTED_KEY);
    setCanRetry(false);
    setLink(null);
    setMsg("Opening Google…");
    setAttempt((n) => n + 1);
  }, []);

  useEffect(() => {
    let done = false;
    let cancelled = false;
    const params = new URLSearchParams(window.location.search);
    const hashParams = new URLSearchParams(window.location.hash.replace(/^#/, ""));

    const cached = readTemp(REQ_KEY);
    let parsedCached: NativeLoginRequest | null = null;
    if (cached) {
      try {
        parsedCached = JSON.parse(cached) as NativeLoginRequest;
      } catch {
        parsedCached = null;
      }
    }

    const request: NativeLoginRequest | null =
      params.get("state") && params.get("publicKey")
        ? { state: params.get("state")!, publicKey: params.get("publicKey")! }
        : parsedCached;

    if (!request) {
      setMsg("Open sign-in from the Riffli app to continue.");
      return;
    }
    writeTemp(REQ_KEY, JSON.stringify(request));

    const handOff = async (access_token: string, refresh_token: string) => {
      if (done || cancelled) return;
      done = true;
      try {
        const url = await sealNativeSession(request, { access_token, refresh_token });
        if (cancelled) return;
        setLink(url);
        setCanRetry(false);
        setMsg("Signed in! Returning you to Riffli…");
        clearTemp(REQ_KEY);
        clearTemp(STARTED_KEY);
        window.location.href = url;
      } catch {
        done = false;
        setCanRetry(true);
        setMsg("Sign-in didn't finish. Tap below to try again.");
      }
    };

    const oauthError = params.get("error") || hashParams.get("error");
    if (oauthError) {
      clearTemp(STARTED_KEY);
      setCanRetry(true);
      setMsg("Google sign-in was cancelled or failed. Tap below to try again.");
      return;
    }

    const returning = readTemp(STARTED_KEY) === request.state;
    const { data } = supabase.auth.onAuthStateChange((event, s) => {
      if (s && (returning || event === "SIGNED_IN" || event === "TOKEN_REFRESHED")) {
        void handOff(s.access_token, s.refresh_token);
      }
    });

    const start = async () => {
      // 1. Direct hash tokens returned from OAuth
      const hashAccess = hashParams.get("access_token");
      const hashRefresh = hashParams.get("refresh_token");
      if (hashAccess && hashRefresh) {
        setMsg("Finishing Google sign-in…");
        await supabase.auth.setSession({ access_token: hashAccess, refresh_token: hashRefresh }).catch(() => {});
        await handOff(hashAccess, hashRefresh);
        return;
      }

      // 2. PKCE code returned from OAuth
      const code = params.get("code");
      if (code) {
        setMsg("Finishing Google sign-in…");
        const exchanged = await supabase.auth.exchangeCodeForSession(code).catch(() => null);
        if (exchanged?.data?.session) {
          await handOff(exchanged.data.session.access_token, exchanged.data.session.refresh_token);
          return;
        }
      }

      // 3. Returning from Lovable / Google OAuth redirect — wait up to 6s for session hydration
      if (returning) {
        setMsg("Finishing Google sign-in…");
        for (let i = 0; i < 24 && !done && !cancelled; i++) {
          const { data: d } = await supabase.auth.getSession();
          if (d.session) {
            await handOff(d.session.access_token, d.session.refresh_token);
            return;
          }
          await new Promise((res) => setTimeout(res, 250));
        }
        if (!done && !cancelled) {
          clearTemp(STARTED_KEY);
          setCanRetry(true);
          setMsg("Sign-in didn't finish. Tap below to try again.");
        }
        return;
      }

      // 4. Fresh sign-in launch
      await supabase.auth.signOut({ scope: "local" }).catch(() => {});
      writeTemp(STARTED_KEY, request.state);
      const r = await lovable.auth.signInWithOAuth("google", {
        redirect_uri: `${window.location.origin}/auth/native`,
        extraParams: { prompt: "select_account" },
      });
      if (r.error) {
        clearTemp(STARTED_KEY);
        setCanRetry(true);
        setMsg("Google sign-in could not start. Tap below to try again.");
        return;
      }
      if (!r.redirected) {
        const { data: d } = await supabase.auth.getSession();
        if (d.session) {
          await handOff(d.session.access_token, d.session.refresh_token);
        }
      }
    };

    void start();
    return () => {
      cancelled = true;
      data.subscription.unsubscribe();
    };
  }, [attempt]);

  return (
    <main className="select-none grid min-h-dvh place-items-center bg-background px-6 text-center">
      <div className="max-w-xs">
        <Riff mood={link ? "success" : canRetry ? "curious" : "thinking"} size={104} className="mx-auto" />
        <p className="mt-4 text-lg font-extrabold">{msg}</p>
        {link && (
          <a href={link} className="btn-3d mt-5 inline-flex h-13 w-full items-center justify-center rounded-2xl px-8 font-black">
            Open Riffli
          </a>
        )}
        {canRetry && !link && (
          <button
            type="button"
            onClick={retrySignIn}
            className="btn-3d mt-5 inline-flex h-13 w-full items-center justify-center rounded-2xl px-8 font-black"
          >
            Try Google Sign-In again
          </button>
        )}
      </div>
    </main>
  );
}
