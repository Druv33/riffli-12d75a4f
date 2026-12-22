import { pageMeta } from "@/lib/page-meta";
import { createFileRoute, useNavigate } from "@tanstack/react-router";
import { useEffect, useState, useRef } from "react";
import { toast } from "sonner";
import {
  ArrowLeft,
  ArrowRight,
  Check,
  ChevronRight,
  LockKeyhole,
  Pause,
  Play,
  RotateCcw,
  X,
} from "lucide-react";
import { Character, HintHand, PhoneFrame } from "@/components/PhoneStory";
import { haptic } from "@/components/Shell";
import { Riff, getSupabasePublicConfig } from "@/lib/native";
import { usePhoneStatus } from "@/lib/use-phone-status";
import { useStore } from "@/lib/store";
import { useAccount } from "@/lib/account";
import { AppGate } from "@/components/AppGate";

export const Route = createFileRoute("/setup")({
  head: () =>
    pageMeta(
      "Floating Riff setup · Riffli",
      "Learn how the Android bubble works and choose which permissions to allow.",
    ),
  component: SetupPage,
});
const guide = [
  {
    id: "overlay",
    tab: "Bubble",
    title: "Keep Riff in reach.",
    why: "Display over other apps lets the bubble sit on top of the apps you choose.",
    action: "Open display settings",
    frames: [
      ["Display over other apps", "Riffli", "If Android shows an app list, choose Riffli."],
      [
        "Riffli",
        "Allow display over other apps",
        "Turn on display access. Press Back to return to Riffli.",
      ],
    ],
  },
  {
    id: "background",
    tab: "Battery",
    title: "Keep the bubble active.",
    why: "Optional. Unrestricted battery use can help Riff stay available for longer. It can use more battery.",
    action: "Review battery access",
    frames: [
      ["Battery usage", "Riffli", "Select Riffli if your phone shows an app list."],
      [
        "Riffli",
        "Allow background usage",
        "Review the battery prompt. Choose Allow or Unrestricted if you want it.",
      ],
    ],
  },
  {
    id: "reader",
    tab: "Accessibility",
    title: "Help Riff read a chat.",
    why: "Accessibility lets Riff recognise a supported app and insert the draft you pick. You decide when to send.",
    action: "Review Accessibility access",
    frames: [
      [
        "Accessibility",
        "Downloaded apps",
        "Look for Downloaded apps, Installed apps or Downloaded services.",
      ],
      ["Downloaded apps", "Riffli", "Open Riffli in the services list."],
      [
        "Riffli",
        "Use Riffli",
        "Switch on Use Riffli. Read Android’s warning, decide whether to allow, then return.",
      ],
    ],
  },
] as const;
type GuideItem = (typeof guide)[number];
function PhoneGuide({ item }: { item: GuideItem }) {
  const [frame, setFrame] = useState(0);
  const [playing, setPlaying] = useState(
    () =>
      typeof window === "undefined" ||
      !window.matchMedia?.("(prefers-reduced-motion: reduce)").matches,
  );
  const n = item.frames.length;
  useEffect(() => {
    if (!playing) return;
    const tick = window.setInterval(() => {
      if (document.visibilityState !== "hidden") setFrame((v) => (v + 1) % n);
    }, 3500);
    return () => window.clearInterval(tick);
  }, [n, playing]);
  const [title, label] = item.frames[frame]!;
  const last = frame === n - 1;
  return (
    <>
      <div className={"rt-guide-visual " + (!playing ? "rt-still" : "")}>
        <div className="rt-guide-top">
          <span>Android preview</span>
          <button
            type="button"
            onClick={() => setPlaying(!playing)}
            aria-label={playing ? "Pause guide" : "Play guide"}
          >
            {playing ? <Pause size={15} /> : <Play size={15} />}
          </button>
        </div>
        <PhoneFrame kind="rt-guide-phone">
          <div className="rt-mini-screen" key={frame}>
            <h3>
              <ArrowLeft size={16} />
              {title}
            </h3>
            <div className="rt-ghost-row">
              <i />
              <b />
            </div>
            <div className="rt-target">
              {label === "Riffli" && <Character size={25} />}
              <span>{label}</span>
              {last ? (
                <i className="rt-switch">
                  <b />
                </i>
              ) : (
                <ChevronRight size={16} />
              )}
              <HintHand label="" />
            </div>
            <div className="rt-ghost-row">
              <i />
              <b />
            </div>
          </div>
        </PhoneFrame>
      </div>
      <div className="rt-path" aria-label="Preview steps">
        {item.frames.map((f, i) => (
          <button
            type="button"
            key={f[1]}
            aria-pressed={frame === i}
            onClick={() => {
              setFrame(i);
              setPlaying(false);
            }}
          >
            <i>{i + 1}</i>
            <span>{f[2]}</span>
          </button>
        ))}
      </div>
    </>
  );
}

function SetupPage() {
  return (
    <AppGate>
      <Setup />
    </AppGate>
  );
}
export function Setup() {
  const { native, status, error, refresh } = usePhoneStatus();
  const s = useStore();
  const account = useAccount();
  const navigate = useNavigate();
  const [at, setAt] = useState<number | null>(null);
  const [batterySkipped, setSkipped] = useState(false);
  const [pending, pendingSet] = useState<GuideItem["id"] | null>(null);
  const [busy, setBusy] = useState(false);
  const [consent, showConsent] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  const locked = useRef(false);
  const ready = !!(status?.reader && status.overlay);
  const suggested = !status?.overlay
    ? 0
    : !status.background && !batterySkipped && !status.reader
      ? 1
      : !status.reader
        ? 2
        : 3;
  const current = at ?? suggested;
  const item = guide[current];
  useEffect(() => {
    if (pending && status?.[pending]) {
      pendingSet(null);
      setAt(null);
    }
  }, [pending, status]);
  useEffect(() => {
    if (consent) dialog.current?.showModal();
    else dialog.current?.close();
  }, [consent]);
  const choose = (i: number) => {
    pendingSet(null);
    setAt(i);
    haptic();
  };
  function exit() {
    if (account.session?.user.id)
      localStorage.setItem("riffli-setup:" + account.session.user.id, "1");
    void navigate({ to: "/" });
  }
  async function launch(id: GuideItem["id"]) {
    if (!native || locked.current) return;
    locked.current = true;
    setBusy(true);
    pendingSet(id);
    try {
      if (id === "overlay") await Riff.openOverlaySettings();
      else if (id === "reader") await Riff.openReaderSettings();
      else await Riff.requestBackground();
      await refresh();
    } catch {
      pendingSet(null);
      toast.error("Couldn’t open Settings. Try Android Settings → Apps → Riffli.");
    } finally {
      locked.current = false;
      setBusy(false);
    }
  }
  async function start() {
    if (locked.current || !native || !ready) return;
    if (!account.session?.access_token) {
      toast.error("Please sign in again.");
      return;
    }
    setBusy(true);
    locked.current = true;
    try {
      const check = await refresh();
      if (!check?.overlay || !check.reader) {
        setAt(null);
        toast.error("Check bubble and Accessibility access first.");
        return;
      }
      if (!check.running)
        await Riff.start({
          apiBase: location.origin,
          tone: s.style,
          language: s.language,
          replyStyle: s.custom,
          replyLength: s.length,
          emojiStyle: s.emoji,
          accessToken: account.session.access_token,
          refreshToken: account.session.refresh_token || "",
          ...getSupabasePublicConfig(),
          userId: account.session.user.id,
          autoMemory: s.autoMemory,
          apps: account.data?.apps ?? [],
        });
      haptic(25);
      toast.success("Open a selected app and tap Riff.");
      exit();
    } catch {
      toast.error("Riff couldn’t start. Check permissions and try again.");
    } finally {
      locked.current = false;
      setBusy(false);
    }
  }
  const advance = () => {
    if (!item) {
      void start();
      return;
    }
    haptic();
    if (!native) {
      if (current === 2) exit();
      else choose(current + 1);
      return;
    }
    if (status?.[item.id]) {
      setAt(ready ? 3 : suggested);
      return;
    }
    if (item.id === "reader") {
      showConsent(true);
      return;
    }
    void launch(item.id);
  };
  return (
    <main className="rt-shell rt-setup">
      <header>
        <b>Floating Riff</b>
        <button type="button" aria-label="Close setup" disabled={busy} onClick={exit}>
          <X size={21} />
        </button>
      </header>
      <nav className="rt-steps" aria-label="Phone setup">
        {guide.map((g, i) => (
          <button
            key={g.id}
            type="button"
            aria-current={current === i ? "step" : undefined}
            onClick={() => choose(i)}
            disabled={busy}
          >
            <span className={status?.[g.id] ? "granted" : ""}>
              {status?.[g.id] ? <Check aria-label="Allowed" size={14} /> : i + 1}
            </span>
            {g.tab}
          </button>
        ))}
      </nav>
      <div key={current} className="rt-page">
        {item ? (
          <>
            <div className="rt-heading">
              <h1>{item.title}</h1>
              <p>{item.why}</p>
            </div>
            <PhoneGuide item={item} />
            <p className="rt-device-note">
              {native
                ? status?.[item.id]
                  ? "Enabled on this phone."
                  : "Android labels can vary by phone."
                : "Preview only. Set up the bubble in the Riffli Android app."}
            </p>
            {native && (pending || error) && (
              <button className="rt-replay" type="button" onClick={() => void refresh()}>
                <RotateCcw size={15} /> Check access again
              </button>
            )}
          </>
        ) : (
          <div className="rt-complete">
            <div>
              <Character size={99} />
              <Character red size={99} />
            </div>
            <div className="rt-heading">
              <h1>Ready for your first chat.</h1>
              <p>
                Open an enabled app. Tap the peach flower to reply or the coral arrow to ask about
                your screen.
              </p>
            </div>
            <p className="rt-device-note">
              Allow the mic in Assistant to speak without a wake word. Short speech clips go to Gemini.
              Listening continues with the panel closed until you stop it or leave enabled apps.
              Say “stop listening” or tap Stop. Voice + screen captures one still. Live asks for separate consent.
            </p>
          </div>
        )}
      </div>
      <footer className="rt-footer">
        <button
          type="button"
          disabled={busy || !!(native && !status && !error)}
          onClick={() => (error ? void refresh() : advance())}
          className="rt-next"
        >
          {busy
            ? "Opening…"
            : error
              ? "Check permissions again"
              : !native
                ? current === 2
                  ? "Finish preview"
                  : "Next preview"
                : !item
                  ? status?.running
                    ? "Done"
                    : "Start Floating Riff"
                  : status?.[item.id]
                    ? "Continue"
                    : item.action}
          <ArrowRight />
        </button>
        {item && native && (
          <button
            type="button"
            disabled={busy}
            className="rt-skip"
            onClick={() => {
              if (current === 1 && !status?.background) {
                setSkipped(true);
                choose(ready ? 3 : status?.overlay ? 2 : 0);
              } else if (ready) choose(3);
              else exit();
            }}
          >
            {current === 1 && !status?.background
              ? "Skip battery access"
              : ready
                ? "Back to summary"
                : "Set up later"}
          </button>
        )}
      </footer>
      <dialog
        ref={dialog}
        className="rt-consent"
        onCancel={() => showConsent(false)}
        aria-labelledby="rt-question"
      >
        <LockKeyhole size={24} />
        <h2 id="rt-question">Allow Riffli to use Accessibility?</h2>
        <p>
          While Floating Riff runs, Accessibility checks which app is visible and whether a chat box
          is open. The optional Reel counter uses scroll events and labels locally.
        </p>
        <p>
          When you tap Riff or give a voice command, Riffli can read visible messages, capture the
          app window and send that content to its AI service to help answer you.
        </p>
        <p>
          Riffli can insert drafts, search, scroll, open a matching result, tap, hold or drag
          labelled controls, and tap Add for an item you select. You review and send messages and
          complete checkout yourself.
        </p>
        <p>
          In optional Live sessions, your mic streams to Google Gemini. During tasks, Accessibility
          shares visible controls and up to one screen image per second. Review each proposed
          action or drawing and tap Allow once or Skip. Tap Stop to end.
        </p>
        <p>
          You can decline and paste text inside Riffli, or turn access off in Android Settings at
          any time.
        </p>
        <div>
          <button type="button" onClick={() => showConsent(false)}>
            Deny
          </button>
          <button
            type="button"
            className="rt-next"
            onClick={() => {
              showConsent(false);
              void launch("reader");
            }}
          >
            Accept
          </button>
        </div>
      </dialog>
    </main>
  );
}
