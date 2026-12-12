import { Button } from "@/components/ui/button";
import { useState, useEffect, useRef } from "react";
import { BriefcaseBusiness, Check, ChevronLeft, Heart, MessageCircle, Mic, ShieldCheck, Sparkles, TrendingUp, Users, WandSparkles } from "lucide-react";
import { Riff, type Mood } from "./Riff";
import { haptic } from "./Shell";
import { setState } from "@/lib/store";
import { savePersonalisation } from "@/lib/account";
import { toast } from "sonner";

const FOCUS = [
  { label: "Everyday chats", hint: "Friends, family & relationships", Icon: MessageCircle },
  { label: "Clients & business", hint: "Deals, follow-ups & Gmail drafts", Icon: BriefcaseBusiness },
  { label: "Dating & connection", hint: "Hinge, Bumble, Tinder, Yubo & openers", Icon: Heart },
  { label: "Work & professional", hint: "Manager, teams, email & LinkedIn", Icon: Users },
  { label: "Everything", hint: "Reply + Voice + Autonomous Phone Agent", Icon: Sparkles },
];
const LANGS = ["Auto", "English", "Roman Hinglish", "Hindi", "Gujarati", "Spanish", "French"];
const STYLES = ["Auto", "Natural", "Friendly", "Confident", "Professional"];
const CHALLENGES = [
  "I don't know what to say",
  "My replies sound dry",
  "Conversations fade away",
  "I overthink every message",
];
const EMOJIS = ["None", "Minimal", "Match conversation"];
const SAMPLE = [
  {
    prompt: "Client: Could you do this project for $400 instead?",
    replies: [
      "I can keep it at $500 and include priority delivery. Would that work?",
      "I appreciate the budget! At $400 I can offer a lighter scope to keep quality high.",
    ],
  },
  {
    prompt: "Friend: Long time no see! What's been new with you?",
    replies: [
      "Life's been moving fast 😄 Good things happening—how's everything on your end?",
      "So good to hear from you! Way too long—we need to catch up properly soon.",
    ],
  },
  {
    prompt: "Match: Okay you have one shot to impress me 👀",
    replies: [
      "Bold move putting me on the spot—coffee this week and I'll let you judge in person.",
      "Fair enough. Tell me your go-to late-night food and I'll tell you if we're compatible.",
    ],
  },
];

const SUPPORTED_APPS = [
  { name: "WhatsApp", badge: "WA", color: "bg-emerald-500/15 text-emerald-700" },
  { name: "Instagram", badge: "IG", color: "bg-pink-500/15 text-pink-700" },
  { name: "Gmail", badge: "GM", color: "bg-red-500/15 text-red-700" },
  { name: "Tinder", badge: "TD", color: "bg-rose-500/15 text-rose-700" },
  { name: "Bumble", badge: "BM", color: "bg-amber-500/15 text-amber-800" },
  { name: "Hinge", badge: "HG", color: "bg-slate-800/12 text-slate-800" },
  { name: "Yubo", badge: "YB", color: "bg-yellow-400/25 text-amber-900" },
  { name: "YouTube", badge: "YT", color: "bg-red-600/15 text-red-700" },
  { name: "Gallery", badge: "GL", color: "bg-blue-500/15 text-blue-700" },
  { name: "Telegram", badge: "TG", color: "bg-sky-500/15 text-sky-700" },
  { name: "Snapchat", badge: "SC", color: "bg-yellow-500/20 text-yellow-800" },
  { name: "+ Any App", badge: "ALL", color: "bg-primary/15 text-primary" },
];

const CALIBRATION_TARGET = 2;

export function Onboarding({ onComplete }: { onComplete: () => void }) {
  const [step, setStep] = useState(0);
  const [focus, setFocus] = useState("Everything");
  const [challenge, setChallenge] = useState(CHALLENGES[0]!);
  const [lang, setLang] = useState("Auto");
  const [style, setStyle] = useState("Auto");
  const [emoji, setEmoji] = useState("Minimal");
  const [sample, setSample] = useState(0);
  const [picks, setPicks] = useState<Record<number, number>>({});
  const advanceTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(() => () => { if (advanceTimer.current) clearTimeout(advanceTimer.current); }, []);
  const [saving, setSaving] = useState(false);
  const total = 6;

  const pickedCount = Object.keys(picks).length;
  const calibrationDone = pickedCount >= CALIBRATION_TARGET;
  const currentChoice = picks[sample] ?? null;

  const finish = async () => {
    haptic(20);
    setSaving(true);
    const sampleNotes = Object.entries(picks)
      .map(([idx, replyIdx]) => SAMPLE[Number(idx)]?.replies[replyIdx])
      .filter(Boolean)
      .join(" | ");
    setState({
      onboarded: true,
      focus,
      language: lang,
      style,
      emoji,
      custom: `My main challenge: ${challenge}${sampleNotes ? `\nReplies that sound like me: ${sampleNotes}` : ""}`,
    });
    try {
      const { supabase } = await import("@/integrations/supabase/client");
      if ((await supabase.auth.getSession()).data.session) await savePersonalisation(true);
      onComplete();
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not save your preferences");
    } finally {
      setSaving(false);
    }
  };

  const next = () => {
    if (advanceTimer.current) clearTimeout(advanceTimer.current);
    haptic();
    if (step === total - 1) void finish();
    else setStep((s) => s + 1);
  };

  const advance = () => {
    if (advanceTimer.current) clearTimeout(advanceTimer.current);
    const from = step;
    advanceTimer.current = setTimeout(() => setStep((s) => (s === from ? s + 1 : s)), 360);
  };

  const chooseSampleReply = (replyIndex: number) => {
    haptic();
    if (advanceTimer.current) clearTimeout(advanceTimer.current);
    const nextPicks = { ...picks, [sample]: replyIndex };
    setPicks(nextPicks);
    const count = Object.keys(nextPicks).length;
    if (count < CALIBRATION_TARGET) {
      const nextScenario = (sample + 1) % SAMPLE.length;
      advanceTimer.current = setTimeout(() => setSample(nextScenario), 320);
    }
  };

  const moods: Mood[] = ["happy", "curious", "wink", "thinking", "success", "happy"];

  return (
    <main className="select-none mx-auto flex min-h-dvh max-w-md flex-col bg-background px-5 pb-[max(env(safe-area-inset-bottom),1.25rem)] pt-[max(env(safe-area-inset-top),1rem)]">
      <div className="mb-3 flex h-10 items-center justify-between">
        {step > 0 ? (
          <Button variant="ghost" aria-label="Back" onClick={() => setStep((s) => s - 1)} className="grid size-10 place-items-center rounded-full bg-muted">
            <ChevronLeft className="size-5" />
          </Button>
        ) : (
          <span className="font-display text-2xl font-extrabold text-primary">riffli</span>
        )}
        <span className="rounded-full bg-muted px-3 py-1.5 text-xs font-extrabold text-muted-foreground">{step + 1} of {total}</span>
      </div>

      <div className="flex gap-1.5">
        {Array.from({ length: total }, (_, i) => (
          <div key={i} className={`h-1.5 flex-1 rounded-full transition-colors duration-200 ${i <= step ? "bg-primary" : "bg-muted"}`} />
        ))}
      </div>

      <div key={step} className="anim-pop mt-5 flex-1">
        {step === 0 && (
          <div className="flex flex-col items-center text-center">
            <span className="inline-flex items-center gap-1.5 rounded-full bg-primary/12 px-3 py-1 text-xs font-extrabold text-primary">
              <Sparkles className="size-3.5" />
              Reply + Autonomous Voice AI
            </span>
            <h1 className="mt-3 font-display text-[30px] font-extrabold leading-[1.12]">
              Never get stuck on a chat or task again
            </h1>
            <p className="mt-2 max-w-[30ch] text-sm font-semibold text-muted-foreground">
              Floating replies, on-screen AI agent &amp; hands-free <b className="text-foreground">"Hey Riffli"</b> voice across every app.
            </p>

            {/* Casanova-style live animated phone mockup */}
            <div className="mt-5 w-full rounded-[28px] border-2 border-border bg-card p-3.5 text-left shadow-sm">
              <div className="flex items-center justify-between border-b border-border/60 pb-2.5">
                <div className="flex items-center gap-2">
                  <Riff size={28} mood="happy" />
                  <div>
                    <p className="text-xs font-black">Riffli Copilot</p>
                    <p className="text-[10px] font-bold text-primary">analyzing context…</p>
                  </div>
                </div>
                <span className="inline-flex items-center gap-1 rounded-full bg-butter px-2.5 py-1 text-[10px] font-extrabold text-warm-foreground">
                  <Mic className="size-3" /> "Hey Riffli"
                </span>
              </div>

              <div className="mt-3 space-y-2">
                <div className="w-[82%] rounded-2xl rounded-tl-md bg-muted px-3 py-2 text-xs font-semibold">
                  "Are you actually free this weekend or just saying that? 👀"
                </div>
                <div className="ml-auto w-[86%] rounded-2xl rounded-tr-md bg-primary/12 border border-primary/25 px-3 py-2 text-xs font-bold text-foreground">
                  <span className="block text-[10px] font-black text-primary mb-0.5">PLAYFUL · 1-TAP REPLY</span>
                  "Saturday evening is officially yours—pick coffee or street food and I'm there."
                </div>
              </div>

              <div className="mt-3 flex flex-wrap gap-1.5">
                <span className="rounded-full bg-muted px-2.5 py-1 text-[11px] font-bold">⚡ 3 Smart Replies</span>
                <span className="rounded-full bg-muted px-2.5 py-1 text-[11px] font-bold">📸 Gallery &amp; Profile AI</span>
                <span className="rounded-full bg-muted px-2.5 py-1 text-[11px] font-bold">🎙️ Voice Commands</span>
              </div>
            </div>
          </div>
        )}

        {step > 0 && (
          <div className="flex items-center gap-3">
            <div className="shrink-0"><Riff size={58} mood={moods[step] ?? "happy"} /></div>
            <p className="rounded-2xl rounded-tl-md bg-butter px-4 py-2.5 text-sm font-extrabold leading-snug">
              {[
                "",
                "Tell me what you use your phone for most—I'll tune everything for you.",
                "Let's turn overthinking into effortless confidence.",
                "English, Hinglish, Hindi, Gujarati—any language, your natural voice.",
                calibrationDone ? "Style calibrated! One quick look at where I float." : "Pick 2 replies that sound most like you.",
                "One bubble + hands-free voice across every app you love.",
              ][step]}
            </p>
          </div>
        )}

        {step === 1 && (
          <>
            <Heading title="What should Riff help with?" sub="Choose your main goal. You can use Reply, Assistant & Voice anytime." />
            <div className="mt-4 space-y-2">
              {FOCUS.map((f, i) => (
                <Option key={f.label} label={f.label} hint={f.hint} active={focus === f.label} delay={i * 35} onClick={() => { setFocus(f.label); advance(); }} Icon={f.Icon} />
              ))}
            </div>
          </>
        )}

        {step === 2 && (
          <>
            <Heading title="What's your biggest challenge?" sub="Riff adapts your replies and suggestions around this." />
            <div className="mt-4 space-y-2.5">
              {CHALLENGES.map((c, i) => (
                <Option key={c} label={c} active={challenge === c} delay={i * 40} onClick={() => { setChallenge(c); advance(); }} />
              ))}
            </div>
            <div className="mt-4 flex items-start gap-3 rounded-2xl bg-accent/60 p-4">
              <TrendingUp className="mt-0.5 size-5 shrink-0 text-accent-foreground" />
              <div>
                <p className="text-xs font-black uppercase tracking-wide text-accent-foreground">Did you know?</p>
                <p className="mt-0.5 text-xs font-bold leading-relaxed text-accent-foreground/90">
                  Users who reply naturally in under 2 minutes get 3× warmer responses on dating apps, WhatsApp &amp; client DMs.
                </p>
              </div>
            </div>
          </>
        )}

        {step === 3 && (
          <>
            <Heading title="Which language feels like you?" sub="Auto matches any chat or voice command worldwide." />
            <div className="mt-4 flex flex-wrap gap-2">
              {LANGS.map((l) => (
                <Pill key={l} active={lang === l} onClick={() => setLang(l)}>{l === "Auto" ? "Auto detect" : l}</Pill>
              ))}
            </div>
            <div className="mt-5">
              <p className="section-label">Your default vibe</p>
              <div className="space-y-2">
                {STYLES.map((s) => (
                  <Option
                    key={s}
                    label={s}
                    hint={s === "Auto" ? "Riff picks the best tone for each chat" : undefined}
                    active={style === s}
                    delay={0}
                    onClick={() => setStyle(s)}
                  />
                ))}
              </div>
            </div>
          </>
        )}

        {step === 4 && (
          <>
            <div className="mt-4 flex items-start justify-between gap-2">
              <div>
                <h1 className="font-display text-[26px] font-extrabold leading-tight">Which reply sounds like you?</h1>
                <p className="mt-1 text-xs font-semibold text-muted-foreground">
                  {calibrationDone ? "2 of 2 calibrated — tap Continue below." : "Tap 2 quick picks to calibrate your style."}
                </p>
              </div>
              <span className={`mt-1 shrink-0 rounded-full px-3 py-1 text-xs font-extrabold ${calibrationDone ? "bg-accent text-accent-foreground" : "bg-butter text-warm-foreground"}`}>
                {Math.min(pickedCount, CALIBRATION_TARGET)}/{CALIBRATION_TARGET} {calibrationDone ? "✓" : ""}
              </span>
            </div>
            <div key={sample} className="anim-pop">
              <div className="mt-3 rounded-t-2xl rounded-bl-2xl bg-muted p-3 text-sm font-bold">
                {SAMPLE[sample]!.prompt}
              </div>
              <div className="mt-2.5 space-y-2.5">
                {SAMPLE[sample]!.replies.map((reply, i) => {
                  const selected = currentChoice === i;
                  return (
                    <button
                      key={reply}
                      type="button"
                      aria-pressed={selected}
                      onClick={() => chooseSampleReply(i)}
                      className={`press flex w-full items-start justify-between gap-3 rounded-2xl border-2 p-3.5 text-left text-[14px] font-semibold leading-relaxed transition-colors ${selected ? "border-primary bg-primary/10" : "border-border bg-card"}`}
                    >
                      <span className="min-w-0 flex-1">
                        <span className="mb-1 block text-[11px] font-extrabold text-primary">
                          {i === 0 ? "CLEAR & CONFIDENT" : "WARM & NATURAL"}
                        </span>
                        {reply}
                      </span>
                      <span className={`mt-0.5 grid size-6 shrink-0 place-items-center rounded-full border-2 ${selected ? "border-primary bg-primary text-primary-foreground" : "border-border"}`}>
                        {selected && <Check className="size-3.5" strokeWidth={3.5} />}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
            <div className="mt-4">
              <p className="section-label">Emoji style</p>
              <div className="grid grid-cols-3 gap-1.5">
                {EMOJIS.map((e) => (
                  <button
                    key={e}
                    type="button"
                    onClick={() => { haptic(); setEmoji(e); }}
                    className={`rounded-xl border-2 px-2 py-2 text-xs font-bold transition-colors ${emoji === e ? "border-primary bg-primary/10 text-foreground" : "border-border bg-card text-muted-foreground"}`}
                  >
                    {e === "Match conversation" ? "Auto match" : e}
                  </button>
                ))}
              </div>
            </div>
          </>
        )}

        {step === 5 && (
          <>
            <Heading title="Works in every app" sub="Tap the floating Riff bubble or say &quot;Hey Riffli&quot; from any screen." />
            <div className="mt-4 grid grid-cols-3 gap-2">
              {SUPPORTED_APPS.map((app) => (
                <div key={app.name} className="card-soft flex items-center gap-2 rounded-2xl px-2.5 py-2.5">
                  <span className={`grid size-7 shrink-0 place-items-center rounded-lg text-[10px] font-black ${app.color}`}>{app.badge}</span>
                  <span className="truncate text-xs font-extrabold">{app.name}</span>
                </div>
              ))}
            </div>
            <div className="mt-4 space-y-2 rounded-2xl bg-card p-3.5 border border-border">
              <div className="flex items-center gap-2 text-xs font-extrabold">
                <WandSparkles className="size-4 text-primary" />
                Reply Mode + Autonomous Assistant + Voice
              </div>
              <p className="text-xs font-semibold leading-relaxed text-muted-foreground">
                Summarize Gmail, pick best Gallery photos, generate Image → Prompt, or say <b className="text-foreground">"Riffli, open Instagram Reels"</b>.
              </p>
              <p className="flex items-center gap-1.5 text-[11px] font-bold text-accent-foreground">
                <ShieldCheck className="size-3.5 shrink-0" />
                Private per Google account · never sends without your review.
              </p>
            </div>
          </>
        )}
      </div>

      <Button
        variant="ghost"
        disabled={saving || (step === 4 && !calibrationDone)}
        onClick={next}
        className="btn-3d mt-5 h-14 w-full shrink-0 rounded-2xl text-base font-extrabold"
      >
        {saving
          ? "Saving your Riff…"
          : step === 0
            ? "Get started"
            : step === 4 && !calibrationDone
              ? `Pick ${CALIBRATION_TARGET - pickedCount} more to continue`
              : step === total - 1
                ? "Meet my Riff"
                : "Continue"}
      </Button>
    </main>
  );
}

function Heading({ title, sub }: { title: string; sub: string }) {
  return (
    <div className="mt-4">
      <h1 className="font-display text-[26px] font-extrabold leading-tight">{title}</h1>
      <p className="mt-1 text-sm font-semibold text-muted-foreground">{sub}</p>
    </div>
  );
}

function Option({ label, hint, active, onClick, delay, Icon }: { label: string; hint?: string | undefined; active: boolean; onClick: () => void; delay: number; Icon?: typeof MessageCircle }) {
  return (
    <Button
      variant="ghost"
      onClick={() => { haptic(); onClick(); }}
      style={{ animationDelay: `${Math.min(delay, 60)}ms` }}
      className={`anim-pop press flex h-auto min-h-14 w-full items-center justify-between rounded-2xl border-2 px-4 py-3 text-left ${active ? "border-primary bg-primary/10" : "border-border bg-card"}`}
    >
      <span className="flex items-center gap-3">
        {Icon && <Icon className="size-5 text-primary" />}
        <span>
          <span className="block text-[15px] font-bold">{label}</span>
          {hint && <span className="block text-xs font-medium text-muted-foreground">{hint}</span>}
        </span>
      </span>
      <span className={`grid size-6 shrink-0 place-items-center rounded-full border-2 ${active ? "border-primary bg-primary text-primary-foreground" : "border-border"}`}>
        {active && <Check className="size-3.5" strokeWidth={3.5} />}
      </span>
    </Button>
  );
}

function Pill({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <Button
      variant="ghost"
      onClick={onClick}
      className={`press rounded-full border-2 px-4 py-2 font-bold ${active ? "border-primary bg-primary text-primary-foreground" : "border-border bg-card text-muted-foreground"}`}
    >
      {children}
    </Button>
  );
}
