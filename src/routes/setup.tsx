import { nativeControls } from "@/lib/app-routing";
import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute, useNavigate } from "@tanstack/react-router";
import { useCallback, useEffect, useState, type ReactNode } from "react";
import { toast } from "sonner";
import { BadgeCheck, Check, ChevronRight, Lock, X } from "lucide-react";
import { Riff } from "@/components/Riff";
import { haptic } from "@/components/Shell";
import {
  Riff as RiffNative,
  getSupabasePublicConfig,
  isAndroidApp,
  type RiffStatus,
} from "@/lib/native";
import { useStore } from "@/lib/store";
import { useAccount } from "@/lib/account";
import { AppGate } from "@/components/AppGate";

export const Route = createFileRoute("/setup")({
  head: () =>
    pageMeta(
      "Floating Riff setup · Riffli",
      "Review and enable Android overlay, background and accessibility permissions for Floating Riff.",
    ),
  component: SetupPage,
});

type Key = "overlay" | "background" | "reader";
const STEPS: { key: Key; title: string; sub: string; setting: string; steps: string[] }[] = [
  {
    key: "overlay",
    title: "Display over other apps",
    sub: "To show Riff on your chats & apps",
    setting: "Display over other apps",
    steps: [
      'Find and tap "Riffli" in the list',
      'Turn on "Allow display over other apps"',
      "Press Back to return to Riffli",
    ],
  },
  {
    key: "background",
    title: "Background",
    sub: "To keep Riff ready anytime",
    setting: "Battery",
    steps: ['Tap "Allow" on the battery pop-up'],
  },
  {
    key: "reader",
    title: "Accessibility",
    sub: "To read chats, scan screens & scroll",
    setting: "Accessibility",
    steps: [
      'Tap "Downloaded apps" (or Installed apps)',
      'Tap "Riffli"',
      "Turn on the toggle",
      'Select "Allow"',
    ],
  },
];

function SetupPage() {
  return (
    <AppGate>
      <Setup />
    </AppGate>
  );
}

function Setup() {
  const native = isAndroidApp();
  const s = useStore();
  const account = useAccount();
  const nav = useNavigate();
  const [st, setSt] = useState<RiffStatus>({
    overlay: false,
    reader: false,
    running: false,
    background: false,
  });
  const [busy, setBusy] = useState<Key | null>(null);
  const [guide, setGuide] = useState<Key | null>(null);
  const [disclosure, setDisclosure] = useState(false);
  const [why, setWhy] = useState(false);

  const refresh = useCallback(() => {
    if (!native) return;
    RiffNative.status()
      .then((next) => {
        setSt(next);
        setBusy((prev) => {
          if (!prev) return null;
          if (
            (prev === "overlay" && next.overlay) ||
            (prev === "background" && next.background) ||
            (prev === "reader" && next.reader)
          )
            return null;
          return prev;
        });
      })
      .catch(() => {});
  }, [native]);

  useEffect(() => {
    refresh();
    const on = () => {
      if (document.visibilityState === "visible") {
        refresh();
        setTimeout(refresh, 250);
      }
    };
    document.addEventListener("visibilitychange", on);
    window.addEventListener("focus", on);
    let listenerRemove: (() => void) | null = null;
    if (native) {
      RiffNative.addListener("appResumed", () => {
        refresh();
        setTimeout(refresh, 200);
        setTimeout(refresh, 600);
      })
        .then((h) => {
          listenerRemove = () => {
            void h.remove();
          };
        })
        .catch(() => {});
    }
    const poll = window.setInterval(() => {
      if (document.visibilityState === "visible") refresh();
    }, 500);
    return () => {
      document.removeEventListener("visibilitychange", on);
      window.removeEventListener("focus", on);
      clearInterval(poll);
      listenerRemove?.();
    };
  }, [native, refresh]);

  const done = { overlay: st.overlay, background: !!st.background, reader: st.reader };
  const current = STEPS.find((x) => !done[x.key])?.key ?? null;

  const allow = (k: Key) => {
    haptic();
    if (!native) {
      toast("Install the Riffli Android app to allow this");
      return;
    }
    if (k === "overlay") {
      // Show animated visual guide first since Android cannot draw a floating guide before Overlay permission is granted
      setGuide("overlay");
      return;
    }
    if (k === "reader") {
      setDisclosure(true);
      return;
    }
    setBusy(k);
    window.setTimeout(() => setBusy((prev) => (prev === k ? null : prev)), 2500);
    if (k === "background") {
      void RiffNative.showSetupGuide({
        title: "Step 2 · Allow Background",
        body: 'Tap "Allow" on the popup so Riffli stays active and never gets paused by battery saver.',
      }).catch(() => {});
      RiffNative.requestBackground()
        .then(() => {
          setTimeout(refresh, 300);
          setTimeout(refresh, 900);
          setTimeout(refresh, 1600);
        })
        .catch(() => setBusy(null));
    }
  };

  const openSettings = (k: Key) => {
    setGuide(null);
    setBusy(k);
    window.setTimeout(() => setBusy((prev) => (prev === k ? null : prev)), 2500);
    if (k === "overlay") {
      RiffNative.openOverlaySettings().catch(() => setBusy(null));
      toast('Find "Riffli", turn on "Allow display over other apps", then press Back.');
    }
    if (k === "reader") {
      void RiffNative.showSetupGuide({
        title: "Step 3 · Enable Accessibility",
        body: 'Tap "Downloaded apps" → "Riffli" → Turn ON → "Allow".\nGreyed out? Open App Info → ⋮ → Allow restricted settings.',
      }).catch(() => {});
      RiffNative.openReaderSettings().catch(() => setBusy(null));
    }
  };

  const start = async () => {
    haptic(30);
    if (!account.session?.access_token) {
      toast.error("Sign in with Google again");
      return;
    }
    const supa = getSupabasePublicConfig();
    await RiffNative.start({
      apiBase: location.origin,
      tone: s.style,
      language: s.language,
      accessToken: account.session.access_token,
      refreshToken: account.session.refresh_token || "",
      supabaseUrl: supa.supabaseUrl,
      supabaseKey: supa.supabaseKey,
      profiles: s.profiles,
      userId: account.session.user.id,
      apps: nativeControls(account.data?.apps ?? []),
    });
    localStorage.setItem(`riffli-setup:${account.session.user.id}`, "1");
    toast.success("Riff is floating! Open WhatsApp, Instagram or any enabled app and tap Riff.");
    nav({ to: "/" });
  };

  return (
    <div className="select-none mx-auto flex min-h-dvh max-w-md flex-col bg-background px-6 pb-[max(env(safe-area-inset-bottom),1.25rem)] pt-[max(env(safe-area-inset-top),1rem)]">
      <Button
        variant="ghost"
        onClick={() => nav({ to: "/" })}
        aria-label="Close"
        className="press grid size-10 place-items-center self-end rounded-full bg-muted"
      >
        <X className="size-5" />
      </Button>
      <div className="flex flex-1 flex-col justify-center">
        <div className="mx-auto">
          <Riff mood={current ? "curious" : "success"} size={130} />
        </div>
        <h1 className="mt-2 text-center text-[30px] font-extrabold leading-[1.1]">
          {current ? (
            <>
              Enable permissions to
              <br />
              float Riff on your apps
            </>
          ) : (
            <>
              All set!
              <br />
              Riff is ready to help
            </>
          )}
        </h1>
        <div className="mt-8 space-y-1">
          {STEPS.map((x, i) => {
            const ok = done[x.key];
            const locked = !ok && current !== x.key;
            const checking = busy === x.key;
            return (
              <div
                key={x.key}
                style={{ animationDelay: `${i * 80}ms` }}
                className={`anim-pop flex items-center gap-3 py-3 transition-opacity ${locked ? "opacity-35" : ""}`}
              >
                <div className="min-w-0 flex-1">
                  <p className="text-[17px] font-extrabold">{x.title}</p>
                  <p className="text-sm font-semibold text-muted-foreground">{x.sub}</p>
                </div>
                {ok ? (
                  <span className="grid size-9 place-items-center rounded-full bg-accent">
                    <Check className="size-5" strokeWidth={3} />
                  </span>
                ) : (
                  <Button
                    variant="ghost"
                    disabled={locked || checking}
                    onClick={() => allow(x.key)}
                    className="btn-3d h-11 rounded-full px-6 text-[15px] font-black"
                  >
                    {checking ? "Checking…" : "Allow"}
                  </Button>
                )}
              </div>
            );
          })}
        </div>
        {!current && native && (
          <Button
            variant="ghost"
            onClick={start}
            className="btn-3d mt-8 h-16 w-full rounded-2xl text-base font-bold"
          >
            Start Floating Riff
          </Button>
        )}
        {!native && (
          <p className="mt-6 rounded-2xl bg-butter/60 p-4 text-center text-sm font-bold">
            This setup works in the Riffli Android app. On the web, copy a message and paste it on
            the Reply screen.
          </p>
        )}
      </div>
      <Button
        variant="ghost"
        onClick={() => setWhy(true)}
        className="press card-soft mt-6 flex w-full items-center gap-3 rounded-full px-4 py-3.5 text-left"
      >
        <BadgeCheck className="size-6 shrink-0 fill-butter text-warm-foreground" />
        <span className="flex-1 font-bold">Why should I give this permission?</span>
        <ChevronRight className="size-5 text-muted-foreground" />
      </Button>

      {guide && (
        <Sheet onClose={() => setGuide(null)}>
          <PhoneGuide k={guide} />
          <ol className="mt-5 space-y-2.5">
            {(STEPS.find((x) => x.key === guide)?.steps ?? []).map((t, i) => (
              <li key={t} className="flex items-center gap-3 font-bold">
                <span className="grid size-6 shrink-0 place-items-center rounded-full bg-foreground text-xs font-black text-background">
                  {i + 1}
                </span>
                {t}
              </li>
            ))}
          </ol>
          {guide === "reader" && (
            <div className="mt-4 rounded-2xl bg-butter/70 p-3.5 text-xs font-bold leading-relaxed text-foreground">
              <p>
                If <b>Riffli</b> looks greyed out in Downloaded apps (Android 13+ APK security):
                open App Info → tap <b>⋮ (top right)</b> → <b>Allow restricted settings</b>, then
                return here.
              </p>
              <Button
                variant="ghost"
                onClick={() => RiffNative.openAppInfo()}
                className="press mt-2.5 h-9 rounded-full bg-card px-4 text-xs font-black shadow-xs"
              >
                Open App Info
              </Button>
            </div>
          )}
          <Button
            variant="ghost"
            onClick={() => openSettings(guide)}
            className="btn-3d mt-6 h-14 w-full rounded-2xl text-base font-bold"
          >
            Open Settings
          </Button>
        </Sheet>
      )}
      {disclosure && (
        <Sheet onClose={() => setDisclosure(false)}>
          <h2 className="text-2xl font-extrabold leading-tight">
            Allow Accessibility so Riff can assist you
          </h2>
          <p className="mt-3 font-semibold text-muted-foreground">
            Accessibility detects enabled apps. Tapping Riff or requesting help can send visible
            text and up to four screenshots for cloud AI. Other dating can recognize new apps
            locally by name. Commands can scroll, open apps or media, like posts and insert drafts.
            You confirm dating swipes individually. Riff never sends messages on its own and never
            reads passwords.
          </p>
          <p className="mt-4 flex items-center gap-2 rounded-2xl bg-muted px-4 py-3 text-sm font-bold">
            <Lock className="size-4" />
            Screen content is sent to AI only when you tap Riff.
          </p>
          <div className="mt-6 grid grid-cols-2 gap-3">
            <Button
              variant="ghost"
              onClick={() => setDisclosure(false)}
              className="press h-14 rounded-full bg-muted font-black"
            >
              Deny
            </Button>
            <Button
              variant="ghost"
              onClick={() => {
                setDisclosure(false);
                openSettings("reader");
              }}
              className="btn-3d h-14 rounded-full font-black"
            >
              Accept
            </Button>
          </div>
        </Sheet>
      )}
      {why && (
        <Sheet onClose={() => setWhy(false)}>
          <h2 className="text-2xl font-extrabold">Why Riff needs these</h2>
          <ul className="mt-4 space-y-3 font-semibold text-muted-foreground">
            <li>
              <b className="text-foreground">Display over other apps</b> — shows the floating Riff
              bubble on WhatsApp, Instagram, Gallery, and other apps you enable.
            </li>
            <li>
              <b className="text-foreground">Background</b> — keeps Riff from being closed by
              battery saver.
            </li>
            <li>
              <b className="text-foreground">Accessibility</b> — when you tap Riff, it reads the
              visible chat, inserts your chosen reply, or analyzes/scrolls your screen on command.
              You always stay in control.
            </li>
          </ul>
          <Button
            variant="ghost"
            onClick={() => setWhy(false)}
            className="btn-3d mt-6 h-14 w-full rounded-full font-black"
          >
            Got it
          </Button>
        </Sheet>
      )}
    </div>
  );
}

function Sheet({ children, onClose }: { children: ReactNode; onClose: () => void }) {
  return (
    <div className="fixed inset-0 z-50 flex items-end bg-foreground/30" onClick={onClose}>
      <div
        onClick={(e) => e.stopPropagation()}
        style={{ animation: "sheet-up 380ms cubic-bezier(.32,1.2,.5,1)" }}
        className="mx-auto w-full max-w-md rounded-t-[32px] bg-background px-6 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-3"
      >
        <div className="mx-auto mb-5 h-1.5 w-12 rounded-full bg-border" />
        {children}
      </div>
    </div>
  );
}

/** Animated mock of the Android settings screen the user will see. */
function PhoneGuide({ k }: { k: Key }) {
  const rows =
    k === "overlay"
      ? ["Account Centre", "Calendar", "Chrome", "Riffli", "Calculator", "Camera"]
      : [
          "Accessibility Menu",
          "Accessibility button",
          "Shortcut from Lock screen",
          "Downloaded apps",
          "Riffli",
        ];
  return (
    <div className="mx-auto w-[78%] rounded-[30px] border-[6px] border-foreground bg-card p-3 shadow-xl">
      <p className="px-1 pb-2 text-xs font-black">
        {k === "overlay" ? "← Display over other apps" : "← Accessibility"}
      </p>
      <div className="space-y-1">
        {rows.map((r) => {
          const hit = r === "Riffli" || (k === "reader" && r === "Downloaded apps");
          return (
            <div
              key={r}
              className={`relative flex items-center gap-2 rounded-xl px-2 py-2 text-[11px] font-bold ${hit ? "bg-butter" : ""}`}
            >
              {r === "Riffli" ? (
                <Riff size={18} />
              ) : (
                <span className="size-[18px] rounded-md bg-muted" />
              )}
              <span className="flex-1">{r}</span>
              {r === "Riffli" ? (
                <span className="relative h-5 w-9 rounded-full bg-muted">
                  <span
                    className="absolute top-0.5 size-4 rounded-full"
                    style={{ animation: "toggle-on 2.4s ease-in-out infinite" }}
                  />
                </span>
              ) : (
                <span className="text-[9px] text-muted-foreground">
                  {k === "overlay" ? "Allowed" : ""}
                </span>
              )}
              {r === "Riffli" && (
                <span
                  className="absolute right-6 top-4 text-xl"
                  style={{ animation: "hand-tap 2.4s ease-in-out infinite" }}
                >
                  👆
                </span>
              )}
            </div>
          );
        })}
      </div>
    </div>
  );
}
