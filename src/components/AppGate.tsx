import type { ReactNode } from "react";
import { Check, ShieldCheck } from "lucide-react";
import { Link } from "@tanstack/react-router";
import { toast } from "sonner";
import { AuthScreen } from "@/components/AuthScreen";
import { Onboarding } from "@/components/Onboarding";
import { Riff } from "@/components/Riff";
import { Button } from "@/components/ui/button";
import { useAuth } from "@/lib/auth";
import { useEffect, useState } from "react";
import { useStore } from "@/lib/store";
import { Riff as RiffNative, getSupabasePublicConfig, isAndroidApp } from "@/lib/native";
import { acceptTerms, TERMS_VERSION, useAccount, useRefreshAccount } from "@/lib/account";

export function AppGate({ children }: { children: ReactNode }) {
  const { session, loading } = useAuth();
  const account = useAccount();
  const refresh = useRefreshAccount();
  const local = useStore();
  const [checkedUser, setCheckedUser] = useState<string>();
  const ready = !!session && !!account.data?.consent && !!account.data?.onboarded;

  const needsCheck = !!(
    ready &&
    session &&
    isAndroidApp() &&
    window.location.pathname !== "/setup" &&
    checkedUser !== session.user.id
  );
  useEffect(() => {
    if (!needsCheck || !session) return;
    let cancelled = false;
    const id = session.user.id;
    const key = "riffli-setup:" + id;
    if (localStorage.getItem(key)) {
      setCheckedUser(id);
      return;
    }
    RiffNative.status()
      .then((st) => {
        if (cancelled) return;
        if (st.overlay && st.reader) {
          localStorage.setItem(key, "1");
          setCheckedUser(id);
        } else window.location.replace("/setup");
      })
      .catch(() => {
        if (!cancelled) setCheckedUser(id);
      });
    return () => {
      cancelled = true;
    };
  }, [needsCheck, session]);

  useEffect(() => {
    if (!ready || !isAndroidApp() || !session) return;
    let current = true;
    RiffNative.status()
      .then(async (st) => {
        if (
          current &&
          st.overlay &&
          st.reader &&
          (st.running ? st.bubbleEnabled !== false : st.bubbleEnabled === true)
        ) {
          const supa = getSupabasePublicConfig();
          await RiffNative.start({
            apiBase: location.origin,
            tone: local.style,
            language: local.language,
            replyStyle: local.custom,
            replyLength: local.length,
            emojiStyle: local.emoji,
            accessToken: session.access_token,
            refreshToken: session.refresh_token || "",
            supabaseUrl: supa.supabaseUrl,
            supabaseKey: supa.supabaseKey,
            userId: session.user.id,
            autoMemory: local.autoMemory,
            apps: account.data?.apps ?? [],
          });
        }
      })
      .catch(() => {});
    return () => {
      current = false;
    };
  }, [
    ready,
    session,
    local.style,
    local.language,
    local.custom,
    local.length,
    local.emoji,
    local.autoMemory,
    account.data?.apps,
  ]);

  useEffect(() => {
    const balance = account.data?.balance;
    if (
      ready &&
      isAndroidApp() &&
      typeof balance === "number" &&
      Number.isInteger(balance) &&
      !account.isFetching
    ) {
      void RiffNative.syncCredits({ balance }).catch(() => {});
    }
  }, [ready, account.isFetching, account.data?.balance]);

  if ((loading && !session) || needsCheck) return <Loading />;
  let hasSignedInBefore = false;
  try {
    hasSignedInBefore =
      typeof window !== "undefined" && localStorage.getItem("riffli-has-signed-in") === "1";
  } catch {
    // Allow onboarding if browser storage is unavailable.
  }
  if (!local.onboarded && !session && !hasSignedInBefore)
    return <Onboarding onComplete={() => {}} />;
  if (!session) return <AuthScreen />;
  if (account.isPending) return <Loading />;
  if (account.isError)
    return (
      <main className="mx-auto flex min-h-dvh max-w-md flex-col items-center justify-center bg-background px-6 text-center">
        <Riff mood="curious" size={110} />
        <h1 className="mt-4 text-2xl font-black">Couldn't load your account</h1>
        <p className="mt-2 font-semibold text-muted-foreground">
          Your data is safe. Check your connection and try again.
        </p>
        <Button variant="tactile" className="mt-5 h-12 px-8" onClick={() => account.refetch()}>
          Try again
        </Button>
      </main>
    );
  if (!account.data.consent) return <Consent onDone={refresh} />;
  if (!account.data.onboarded) return <Onboarding signedIn onComplete={refresh} />;
  return children;
}

function Loading() {
  return (
    <main className="grid min-h-dvh place-items-center bg-background">
      <div className="text-center">
        <Riff mood="thinking" size={86} />
        <p className="mt-2 text-sm font-extrabold text-muted-foreground">Opening your Riff…</p>
      </div>
    </main>
  );
}

function Consent({ onDone }: { onDone: () => void }) {
  return (
    <main className="select-none mx-auto flex min-h-dvh max-w-md flex-col justify-center bg-background px-6">
      <Riff mood="happy" size={110} className="mx-auto" />
      <h1 className="mt-5 text-center font-display text-3xl font-extrabold">
        Your privacy, in plain words
      </h1>
      <div className="mt-6 space-y-3">
        {[
          "Chats and screenshots are processed only when you ask Riff for help.",
          "Preferences, saved replies, contacts and credits sync privately to your Google account.",
          "Riff never sends messages for you. You always review and tap Send.",
        ].map((t) => (
          <p key={t} className="card-soft flex gap-3 rounded-2xl p-4 text-sm font-semibold">
            <Check className="size-5 shrink-0 text-accent-foreground" />
            {t}
          </p>
        ))}
      </div>
      <p className="mt-4 text-center text-xs text-muted-foreground">
        Read our{" "}
        <Link to="/privacy" className="font-bold underline">
          Privacy Policy
        </Link>{" "}
        and{" "}
        <Link to="/terms" className="font-bold underline">
          Terms
        </Link>
        .
      </p>
      <Button
        variant="ghost"
        className="btn-3d mt-6 h-14 rounded-2xl font-black"
        onClick={async () => {
          try {
            await acceptTerms();
            onDone();
          } catch (e) {
            toast.error(e instanceof Error ? e.message : "Could not save consent");
          }
        }}
      >
        I understand & agree
      </Button>
      <p className="mt-3 flex items-center justify-center gap-1 text-xs font-semibold text-muted-foreground">
        <ShieldCheck className="size-3.5" />
        Consent version {TERMS_VERSION}
      </p>
    </main>
  );
}
