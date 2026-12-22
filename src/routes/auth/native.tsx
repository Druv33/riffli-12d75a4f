import { createFileRoute } from "@tanstack/react-router";
import { createClient } from "@supabase/supabase-js";
import { useEffect, useRef, useState } from "react";
import { publicConfig } from "@/integrations/supabase/client";
import { Riff } from "@/components/Riff";
import { nativeReturn, authCode } from "@/lib/native-auth";
import { acceptPair, getPair, clearPair, sealNativeSession, oauthDetail } from "@/lib/handshake";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/native")({
  head: () => pageMeta("Signing in · Riffli", "Return to the Riffli Android app."),
  component: NativeAuth,
});
function NativeAuth() {
  const [link, setLink] = useState(""),
    [error, setError] = useState(""),
    [canRetry, retryable] = useState(false);
  const busy = useRef(false);
  async function run(retry = false) {
    if (busy.current) return;
    busy.current = true;
    setError("");
    const query = new URLSearchParams(location.search),
      hash = new URLSearchParams(location.hash.slice(1));
    try {
      const pair = query.has("publicKey") ? await acceptPair(query) : getPair();
      retryable(!!pair);
      for (const params of [query, hash])
        if (params.has("error") || params.has("error_code") || params.has("error_description")) {
          setError(oauthDetail(params));
          return;
        }
      let dest = "";
      if (!pair) {
        // Android 3.0.2 still holds its own PKCE verifier. No token fragments.
        if (hash.size) throw new Error();
        if (!query.has("code")) {
          location.replace("riffli://auth#retry=1");
          return;
        }
        dest = nativeReturn(query.toString());
      } else {
        const { url, key } = publicConfig();
        const storageKey = "riffli-native-" + pair.state;
        const supabase = createClient(url, key, {
          auth: {
            storageKey,
            storage: localStorage,
            flowType: "pkce",
            detectSessionInUrl: false,
            autoRefreshToken: false,
            persistSession: true,
          },
        });
        if (retry || query.has("publicKey")) {
          if (hash.size) throw new Error();
          const { data, error } = await supabase.auth.signInWithOAuth({
            provider: "google",
            options: {
              redirectTo: location.origin + "/auth/native",
              skipBrowserRedirect: true,
              queryParams: { prompt: "select_account" },
            },
          });
          if (error || !data.url || new URL(data.url).origin !== url) throw new Error();
          location.replace(data.url);
          return;
        }
        let tokens;
        if (query.has("code") && !hash.size) {
          const { data, error } = await supabase.auth.exchangeCodeForSession(authCode(query));
          if (error || !data.session) throw new Error();
          tokens = data.session;
        } else if (
          !query.size &&
          hash.has("access_token") &&
          hash.has("refresh_token") &&
          hash.getAll("access_token").length === 1 &&
          hash.getAll("refresh_token").length === 1 &&
          hash.get("state") === pair.state
        ) {
          // Accept only a state-bound legacy fragment from a pending native flow.
          tokens = {
            access_token: hash.get("access_token")!,
            refresh_token: hash.get("refresh_token")!,
          };
          const { data, error } = await supabase.auth.getUser(tokens.access_token);
          if (error || data.user?.app_metadata.provider !== "google") throw new Error();
        } else throw new Error();
        try {
          dest = await sealNativeSession(pair, tokens);
        } finally {
          localStorage.removeItem(storageKey);
          localStorage.removeItem(storageKey + "-code-verifier");
        }
        clearPair();
      }
      try {
        history.replaceState(history.state, "", "/auth/native");
      } catch {}
      setLink(dest);
      location.replace(dest);
    } catch {
      setError("The sign-in link is incomplete or expired. Try again from Riffli.");
    } finally {
      busy.current = false;
    }
  }
  const startedRef = useRef(false);
  useEffect(() => {
    if (startedRef.current) return;
    startedRef.current = true;
    void run();
  }, []);
  return (
    <main className="grid min-h-dvh place-items-center bg-background px-6 text-center">
      <div className="max-w-xs">
        <Riff mood={error ? "curious" : "happy"} size={104} className="mx-auto" />
        <h1 className="mt-4 text-2xl font-bold">
          {error ? "Sign-in paused" : link ? "Back to Riffli" : "Signing in…"}
        </h1>
        <p role="status" className="mt-2">
          {error ||
            (link ? "Tap below if Riffli doesn’t open automatically." : "Keep this tab open.")}
        </p>
        {error && (
          <button
            className="btn-3d mt-5 h-12 rounded-full px-7 font-bold"
            onClick={() => (canRetry ? void run(true) : location.replace("riffli://auth#retry=1"))}
          >
            Try again
          </button>
        )}
        {link && (
          <a
            href={link}
            rel="noreferrer"
            className="btn-3d mt-5 inline-flex h-14 items-center rounded-full px-8 font-bold"
          >
            Open Riffli
          </a>
        )}
      </div>
    </main>
  );
}
