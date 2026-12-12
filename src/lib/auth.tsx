import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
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

  useEffect(() => {
    let mounted = true;
    const safetyTimer = window.setTimeout(() => {
      if (mounted) setLoading(false);
    }, 1500);

    supabase.auth.getSession().then(({ data }) => {
      if (!mounted) return;
      setSession(data.session);
      setLoading(false);
    }).catch(() => mounted && setLoading(false));

    const { data } = supabase.auth.onAuthStateChange((event, next) => {
      if (!mounted) return;
      if (event === "SIGNED_IN" || event === "SIGNED_OUT" || event === "USER_UPDATED" || event === "INITIAL_SESSION" || event === "TOKEN_REFRESHED") {
        setSession(next);
        setLoading(false);
      }
      if (event === "SIGNED_OUT") queryClient.clear();
    });
    return () => {
      mounted = false;
      clearTimeout(safetyTimer);
      data.subscription.unsubscribe();
    };
  }, [queryClient]);

  const value = useMemo<AuthContextValue>(() => ({
    session,
    loading,
    signIn: async () => {
      // In the Android app, sign in through the phone browser so the user's Google accounts appear (no email/password typing).
      if (isAndroidApp()) { const request = await beginNativeLogin(); await Riff.openBrowser({ url: `${window.location.origin}/auth/native?${new URLSearchParams(request)}` }); return; }
      const result = await lovable.auth.signInWithOAuth("google", {
        redirect_uri: window.location.origin,
        extraParams: { prompt: "select_account" },
      });
      if (result.error) toast.error(result.error.message || "Google sign-in could not start");
    },
    signOut: async () => {
      await queryClient.cancelQueries();
      queryClient.clear();
      await supabase.auth.signOut();
      localStorage.removeItem("riffli-state-v1");
      window.location.replace(window.location.origin);
    },
  }), [loading, queryClient, session]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const value = useContext(AuthContext);
  if (!value) throw new Error("useAuth must be used inside AuthProvider");
  return value;
}
