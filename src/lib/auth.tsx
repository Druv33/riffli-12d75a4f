import { createContext, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import type { Session } from "@supabase/supabase-js";
import { useQueryClient } from "@tanstack/react-query";
import { supabase } from "@/integrations/supabase/client";
import { lovable } from "@/integrations/lovable";
import { toast } from "sonner";
import { beginNativeLogin } from "@/lib/native-auth";
import { Riff, isAndroidApp } from "@/lib/native";

type AuthContextValue = {
  session: Session | null;
  loading: boolean;
  signIn: () => Promise<void>;
  signOut: () => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

function hasStoredAuthToken(): boolean {
  if (typeof window === "undefined") return false;
  try {
    return Object.keys(localStorage).some((k) => k.startsWith("sb-") && k.endsWith("-auth-token"));
  } catch {
    return false;
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null);
  // Show Onboarding instantly (0ms) on fresh installs without waiting for getSession()
  const [loading, setLoading] = useState<boolean>(() => hasStoredAuthToken());
  const queryClient = useQueryClient();
  const signingOutRef = useRef(false);
  const syncingFromNativeRef = useRef(false);

  useEffect(() => {
    let mounted = true;
    const safetyTimer = window.setTimeout(() => {
      if (mounted) setLoading(false);
    }, 1800);

    const syncFromNativeIfNewer = async (currentSession: Session | null) => {
      if (!isAndroidApp() || signingOutRef.current || syncingFromNativeRef.current) return;
      syncingFromNativeRef.current = true;
      try {
        const nativeTokens = await Riff.getAuthTokens();
        if (!nativeTokens.accessToken || !nativeTokens.refreshToken) return;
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

    const forwardNativeOAuthReturn = (hasSession: boolean) => {
      if (typeof window === "undefined" || isAndroidApp()) return false;
      if (window.location.pathname === "/auth/native") return false;
      let pendingReq: string | null = null;
      let pendingStarted: string | null = null;
      try {
        pendingReq = sessionStorage.getItem("riffli-native-request") || localStorage.getItem("riffli-native-request");
        pendingStarted = sessionStorage.getItem("riffli-native-started") || localStorage.getItem("riffli-native-started");
      } catch {}
      if (!pendingReq || !pendingStarted) return false;
      const qs = new URLSearchParams(window.location.search);
      const hs = new URLSearchParams(window.location.hash.replace(/^#/, ""));
      if (qs.get("error") || hs.get("error")) {
        window.location.replace(`/auth/native${window.location.search}${window.location.hash}`);
        return true;
      }
      if (hasSession) {
        window.location.replace("/auth/native");
        return true;
      }
      return false;
    };

    forwardNativeOAuthReturn(false);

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
          if (forwardNativeOAuthReturn(true)) return;
          setSession(data.session);
          setLoading(false);
          // Check if native background service holds a newer rotated refresh token
          await syncFromNativeIfNewer(data.session);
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
      if (event === "SIGNED_IN" || event === "TOKEN_REFRESHED" || event === "USER_UPDATED" || event === "INITIAL_SESSION") {
        if (next) {
          if (forwardNativeOAuthReturn(true)) return;
          setSession(next);
          setLoading(false);
          pushToNative(next);
        } else if (event === "INITIAL_SESSION") {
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
        supabase.auth.getSession().then(({ data: s }) => syncFromNativeIfNewer(s.session)).catch(() => {});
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
        // In the Android app, sign in inside an in-app Chrome Custom Tab so the user's phone Google accounts appear with 1-tap login.
        if (isAndroidApp()) {
          const request = await beginNativeLogin();
          await Riff.openBrowser({ url: `${window.location.origin}/auth/native?${new URLSearchParams(request)}` });
          return;
        }
        const result = await lovable.auth.signInWithOAuth("google", {
          redirect_uri: window.location.origin,
          extraParams: { prompt: "select_account" },
        });
        if (result.error) toast.error(result.error.message || "Google sign-in could not start");
      },
      signOut: async () => {
        signingOutRef.current = true;
        await queryClient.cancelQueries();
        queryClient.clear();
        if (isAndroidApp()) {
          await Riff.clearAuthTokens().catch(() => {});
        }
        await supabase.auth.signOut();
        localStorage.removeItem("riffli-state-v1");
        try {
          for (const k of Object.keys(localStorage)) {
            if (k.startsWith("riffli-account-cache-v1:")) localStorage.removeItem(k);
          }
        } catch {}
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
