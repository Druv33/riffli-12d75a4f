import {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import type { Session } from "@supabase/supabase-js";
import { useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { publicConfig } from "@/integrations/supabase/client";
import { toast } from "sonner";
import { beginNativeSession } from "./handshake";
import { beginLogin } from "@/lib/native-auth";
import { Riff, isAndroidApp } from "@/lib/native";

type AuthContextValue = {
  session: Session | null;
  loading: boolean;
  signIn: () => Promise<void>;
  signOut: () => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

// Used only to order already stored credentials. Supabase verifies each restored session.
function tokenTime(token: string, userId: string) {
  try {
    const payload = JSON.parse(atob(token.split(".")[1]!.replace(/-/g, "+").replace(/_/g, "/")));
    return payload.sub === userId && typeof payload.iat === "number" ? payload.iat : -1;
  } catch {
    return -1;
  }
}

function readStoredSession(): Session | null {
  if (typeof window === "undefined") return null;
  try {
    for (const k of Object.keys(localStorage)) {
      if (k.startsWith("sb-") && k.endsWith("-auth-token")) {
        const raw = localStorage.getItem(k);
        if (!raw) continue;
        const parsed = JSON.parse(raw) as Partial<Session> & { currentSession?: Session };
        const candidate = parsed?.access_token ? parsed : parsed?.currentSession;
        if (candidate?.access_token && candidate?.user?.id) {
          return candidate as Session;
        }
      }
    }
  } catch {
    /* ignore storage errors */
  }
  return null;
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(() => readStoredSession());
  const [loading, setLoading] = useState(() => !readStoredSession());
  const queryClient = useQueryClient();
  const signingOutRef = useRef(false);
  const syncingFromNativeRef = useRef(false);

  useEffect(() => {
    // The native OAuth routes own the session transition. Don't restore stale
    // Android credentials while a different Google account is being installed.
    if (["/auth/native", "/auth/callback"].includes(location.pathname.replace(/\/$/, ""))) return;
    let mounted = true;
    const safetyTimer = window.setTimeout(() => {
      if (mounted) setLoading(false);
    }, 10000);

    const syncFromNativeIfNewer = async (currentSession: Session | null) => {
      if (!isAndroidApp() || signingOutRef.current || syncingFromNativeRef.current) return;
      syncingFromNativeRef.current = true;
      try {
        const nativeTokens = await Riff.getAuthTokens();
        if (
          !mounted ||
          signingOutRef.current ||
          !nativeTokens.accessToken ||
          !nativeTokens.refreshToken
        )
          return;
        if (
          currentSession &&
          tokenTime(nativeTokens.accessToken, currentSession.user.id) <=
            tokenTime(currentSession.access_token, currentSession.user.id)
        ) {
          if (currentSession.refresh_token !== nativeTokens.refreshToken)
            pushToNative(currentSession);
          return;
        }
        // If native RiffBubbleService rotated the refresh token in the background,
        // adopt the fresh pair so Supabase never logs the WebView out.
        if (!currentSession || currentSession.refresh_token !== nativeTokens.refreshToken) {
          const { data } = await supabase.auth.setSession({
            access_token: nativeTokens.accessToken,
            refresh_token: nativeTokens.refreshToken,
          });
          if (mounted && data.session) {
            setSession(data.session);
            setLoading(false);
          }
        }
      } catch {
        // Non-fatal: keep existing session
      } finally {
        syncingFromNativeRef.current = false;
      }
    };

    const pushToNative = (next: Session | null) => {
      if (!isAndroidApp() || !next?.access_token || !next?.refresh_token) return;
      Riff.syncAuthTokens({
        accessToken: next.access_token,
        refreshToken: next.refresh_token,
      }).catch(() => {});
    };

    supabase.auth
      .getSession()
      .then(async ({ data }) => {
        if (!mounted) return;
        if (data.session) {
          setSession(data.session);
          await syncFromNativeIfNewer(data.session);
          if (mounted) setLoading(false);
        } else {
          // Try recovering session from native SharedPreferences before showing login
          await syncFromNativeIfNewer(null);
          if (mounted) setLoading(false);
        }
      })
      .catch(async () => {
        await syncFromNativeIfNewer(null);
        if (mounted) setLoading(false);
      });

    const { data } = supabase.auth.onAuthStateChange((event, next) => {
      if (!mounted) return;
      if (
        event === "SIGNED_IN" ||
        event === "TOKEN_REFRESHED" ||
        event === "USER_UPDATED" ||
        event === "INITIAL_SESSION"
      ) {
        if (next) {
          setSession(next);
          setLoading(false);
          try {
            localStorage.setItem("riffli-has-signed-in", "1");
          } catch {}
          pushToNative(next);
        } else if (event === "INITIAL_SESSION" && !isAndroidApp()) {
          setLoading(false);
        }
      } else if (event === "SIGNED_OUT") {
        if (signingOutRef.current) {
          setSession(null);
          setLoading(false);
          queryClient.clear();
        } else if (isAndroidApp()) {
          // Recover automatically if WebView got signed out because native service rotated the refresh token
          syncFromNativeIfNewer(null).then(() => {
            supabase.auth.getSession().then(({ data: check }) => {
              if (!mounted) return;
              if (!check.session) {
                setSession(null);
                setLoading(false);
                queryClient.clear();
              }
            });
          });
        } else {
          setSession(null);
          setLoading(false);
          queryClient.clear();
        }
      }
    });

    let resumeHandle: { remove: () => Promise<void> } | null = null;
    if (isAndroidApp()) {
      Riff.addListener("appResumed", () => {
        supabase.auth
          .getSession()
          .then(({ data: s }) => syncFromNativeIfNewer(s.session))
          .catch(() => {});
      })
        .then((h) => {
          resumeHandle = h;
        })
        .catch(() => {});
    }

    return () => {
      mounted = false;
      clearTimeout(safetyTimer);
      data.subscription.unsubscribe();
      resumeHandle?.remove().catch(() => {});
    };
  }, [queryClient]);

  const value = useMemo<AuthContextValue>(
    () => ({
      session,
      loading,
      signIn: async () => {
        const native = isAndroidApp();
        const { url } = publicConfig();
        beginLogin(native);
        if (native && (await Riff.status()).sealedAuth) {
          await Riff.openBrowser({ url: await beginNativeSession(location.origin) });
          return;
        }
        const redirectTo = location.origin + (native ? "/auth/native" : "/auth/callback");
        const { data, error } = await supabase.auth.signInWithOAuth({
          provider: "google",
          options: {
            redirectTo,
            skipBrowserRedirect: true,
            queryParams: { prompt: "select_account" },
          },
        });
        if (error || !data.url || new URL(data.url).origin !== url)
          throw new Error("Google unavailable");
        if (native) await Riff.openBrowser({ url: data.url });
        else location.assign(data.url);
      },
      signOut: async () => {
        signingOutRef.current = true;
        await queryClient.cancelQueries();
        queryClient.clear();
        if (isAndroidApp()) {
          await Riff.clearAuthTokens().catch(() => {});
        }
        await supabase.auth.signOut();
        try {
          localStorage.removeItem("riffli-state-v1");
          localStorage.removeItem("riffli-has-signed-in");
          for (const k of Object.keys(localStorage)) {
            if (k.startsWith("riffli-account-cache-v1:")) localStorage.removeItem(k);
          }
        } catch {
          /* Always leave the signed-out screen, including private browsing. */
        }
        window.location.replace(window.location.origin);
      },
    }),
    [loading, queryClient, session],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const value = useContext(AuthContext);
  if (!value) throw new Error("useAuth must be used inside AuthProvider");
  return value;
}
