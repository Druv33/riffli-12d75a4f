import { Button } from "@/components/ui/button";
import { useState, useEffect, useRef } from "react";
import { BriefcaseBusiness, Check, ChevronLeft, Heart, MessageCircle, Sparkles, Users } from "lucide-react";
import { Riff, type Mood } from "./Riff";
import { haptic } from "./Shell";
import { setState } from "@/lib/store";
import { savePersonalisation } from "@/lib/account";
import { toast } from "sonner";

const FOCUS = [
  { label: "Everyday chats", hint: "Friends, family & relationships", Icon: MessageCircle },
  { label: "Clients & business", hint: "Deals, follow-ups & emails", Icon: BriefcaseBusiness },
  { label: "Dating & connection", hint: "Natural, respectful chemistry", Icon: Heart },
  { label: "Work & professional", hint: "Manager, teams, email & LinkedIn", Icon: Users },
  { label: "Everything", hint: "One smart assistant for every screen", Icon: Sparkles },
];
const LANGS = ["Auto", "English", "Spanish", "French", "Hindi", "Roman Hinglish"];
const EXTRA_STYLES = ["Natural", "Friendly", "Confident", "Professional"];
const CHALLENGES = ["I don't know what to say", "My replies sound dry", "Conversations fade away", "I overthink every message"];
const EMOJIS = ["None", "Minimal", "Match conversation"];
const SAMPLE = [
  {
    prompt: "Match (Dating): Your travel photos look amazing! Where was that last one taken?",
    replies: [
      "Good eye 😄 That was from a weekend trip—still dreaming about the food there. Where's your favorite spot?",
      "Appreciate that! It was a spontaneous getaway. Tell me your top travel story and I'll share mine.",
    ],
  },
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
    prompt: "Manager: Quick check—can you share a status update?",
    replies: [
      "On it—wrapping up the final section now and will send it over by 4 PM.",
      "Sure thing! The core work is done and I'll share a quick summary shortly.",
    ],
  },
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
  const total = 5;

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
    advanceTimer.current = setTimeout(() => setStep((s) => (s === from ? s + 1 : s)), 145);
  };

  const chooseSampleReply = (replyIndex: number) => {
    haptic();
    if (advanceTimer.current) clearTimeout(advanceTimer.current);
    const nextPicks = { ...picks, [sample]: replyIndex };
    setPicks(nextPicks);
    const count = Object.keys(nextPicks).length;
    if (count < CALIBRATION_TARGET) {
      const nextScenario = (sample + 1) % SAMPLE.length;
      advanceTimer.current = setTimeout(() => setSample(nextScenario), 140);
    }
  };

  const moods: Mood[] = ["curious", "happy", "wink", "thinking", "success"];

  return (
    <main className="select-none mx-auto flex h-dvh max-w-md flex-col overflow-hidden bg-background pt-[max(env(safe-area-inset-top),0.85rem)]">
      <div className="shrink-0 px-5">
        <div className="mb-2.5 flex h-10 items-center justify-between">
          {step > 0 ? (
            <Button variant="ghost" aria-label="Back" onClick={() => setStep((s) => s - 1)} className="grid size-10 place-items-center rounded-full bg-muted">
              <ChevronLeft className="size-5" />
            </Button>
          ) : (
            <span className="font-display text-2xl font-extrabold text-primary">riffli</span>
          )}
          <span className="rounded-full bg-muted px-3 py-1.5 text-xs font-extrabold text-muted-foreground">{step + 1} of {total + 1}</span>
        </div>
        <div className="flex gap-1.5">
          {Array.from({ length: total }, (_, i) => (
            <div key={i} className={`h-1.5 flex-1 rounded-full transition-colors duration-200 ${i <= step ? "bg-primary" : "bg-muted"}`} />
          ))}
        </div>
      </div>

      <div key={step} className="anim-pop min-h-0 flex-1 overflow-y-auto px-5 pb-4 pt-4">
        <div className="flex items-center gap-3">
          <div className="shrink-0"><Riff size={56} mood={moods[step] ?? "happy"} /></div>
          <p className="rounded-2xl rounded-tl-md bg-butter px-3.5 py-2.5 text-sm font-extrabold leading-snug">
            {[
              "I'll learn what you need—no generic replies.",
              "I'll turn that into your superpower.",
              "Any language. Your natural voice.",
              "Tiny details make replies feel human.",
              calibrationDone ? "Style calibrated! Ready to meet your Riff." : "Pick 2 replies that sound most like you.",
            ][step]}
          </p>
        </div>

        {step === 0 && (
          <>
            <Heading title="What should Riff help with?" sub="Choose your main goal. You can use every mode later." />
            <div className="mt-3.5 space-y-2">
              {FOCUS.map((f, i) => (
                <Option key={f.label} label={f.label} hint={f.hint} active={focus === f.label} delay={i * 35} onClick={() => { setFocus(f.label); advance(); }} Icon={f.Icon} />
              ))}
            </div>
          </>
        )}

        {step === 1 && (
          <>
            <Heading title="What's your biggest challenge?" sub="Riff will prioritize this in every suggestion." />
            <div className="mt-3.5 space-y-2">
              {CHALLENGES.map((c, i) => (
                <Option key={c} label={c} active={challenge === c} delay={i * 40} onClick={() => { setChallenge(c); advance(); }} />
              ))}
            </div>
            <div className="mt-3.5 rounded-2xl bg-accent/60 p-3.5 text-sm font-bold text-accent-foreground">
              Your answers stay private and can be changed anytime.
            </div>
          </>
        )}

        {step === 2 && (
          <>
            <Heading title="Which language feels like you?" sub="Auto matches any conversation's language and script worldwide." />
            <div className="mt-3.5 flex flex-wrap gap-2">
              {LANGS.map((l) => (
                <Pill key={l} active={lang === l} onClick={() => setLang(l)}>{l === "Auto" ? "Auto detect" : l}</Pill>
              ))}
            </div>
            <div className="mt-4">
              <p className="section-label mb-2">Your default style</p>
              <Option
                label="Auto"
                hint="Riff picks the best tone for each chat"
                active={style === "Auto"}
                delay={0}
                onClick={() => setStyle("Auto")}
              />
              <div className="mt-2 grid grid-cols-2 gap-2">
                {EXTRA_STYLES.map((s) => (
                  <CompactOption
                    key={s}
                    label={s}
                    active={style === s}
                    onClick={() => setStyle(s)}
                  />
                ))}
              </div>
            </div>
          </>
        )}

        {step === 3 && (
          <>
            <Heading title="How should Riff write?" sub="These become your defaults—not restrictions." />
            <p className="section-label mt-4">Emoji style</p>
            <div className="space-y-2">
              {EMOJIS.map((e) => (
                <Option key={e} label={e} active={emoji === e} delay={0} onClick={() => setEmoji(e)} />
              ))}
            </div>
            <div className="mt-4 card-soft rounded-2xl p-4">
              <p className="text-sm font-extrabold">Auto-tone is always on</p>
              <p className="mt-1 text-sm font-semibold text-muted-foreground">
                Riff detects client, friend, manager or partner—and adapts the tone automatically.
              </p>
            </div>
          </>
        )}

        {step === 4 && (
          <>
            <div className="mt-4 flex items-start justify-between gap-2">
              <div>
                <h1 className="font-display text-[26px] font-extrabold leading-tight">Which reply sounds like you?</h1>
                <p className="mt-1 text-sm font-semibold text-muted-foreground">
                  {calibrationDone ? "2 of 2 calibrated — tap below to continue." : "Tap 2 quick picks to calibrate your style."}
                </p>
              </div>
              <span className={`mt-1 shrink-0 rounded-full px-3 py-1 text-xs font-extrabold ${calibrationDone ? "bg-accent text-accent-foreground" : "bg-butter text-warm-foreground"}`}>
                {Math.min(pickedCount, CALIBRATION_TARGET)}/{CALIBRATION_TARGET} {calibrationDone ? "✓" : ""}
              </span>
            </div>
            <div key={sample} className="anim-pop">
              <div className="mt-3.5 rounded-t-2xl rounded-bl-2xl bg-muted p-3.5 text-sm font-bold">
                {SAMPLE[sample]!.prompt}
              </div>
              <div className="mt-3 space-y-2.5">
                {SAMPLE[sample]!.replies.map((reply, i) => {
                  const selected = currentChoice === i;
                  return (
                    <button
                      key={reply}
                      type="button"
                      aria-pressed={selected}
                      onClick={() => chooseSampleReply(i)}
                      className={`press flex w-full items-start justify-between gap-3 rounded-2xl border-2 p-3.5 text-left text-[15px] font-semibold leading-relaxed transition-colors ${selected ? "border-primary bg-primary/10" : "border-border bg-card"}`}
                    >
                      <span className="min-w-0 flex-1">
                        <span className="mb-1 block text-xs font-extrabold text-primary">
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
            <button
              type="button"
              onClick={() => setSample((sample + 1) % SAMPLE.length)}
              className="mt-2.5 w-full py-2 text-sm font-extrabold text-muted-foreground"
            >
              Try another scenario
            </button>
          </>
        )}
      </div>

      <div className="shrink-0 border-t border-border/50 bg-background/95 px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3 backdrop-blur-sm">
        <Button
          variant="ghost"
          disabled={saving || (step === 4 && !calibrationDone)}
          onClick={next}
          className="btn-3d h-13 w-full rounded-2xl text-base font-extrabold"
        >
          {saving
            ? "Saving your Riff…"
            : step === total - 1
              ? calibrationDone
                ? "Meet my Riff"
                : `Pick ${CALIBRATION_TARGET - pickedCount} more to continue`
              : "Continue"}
        </Button>
      </div>
    </main>
  );
}

function Heading({ title, sub }: { title: string; sub: string }) {
  return (
    <div className="mt-3.5">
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
      className={`anim-pop press flex h-auto min-h-13 w-full items-center justify-between rounded-2xl border-2 px-4 py-2.5 text-left ${active ? "border-primary bg-primary/10" : "border-border bg-card"}`}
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

function CompactOption({ label, active, onClick }: { label: string; active: boolean; onClick: () => void }) {
  return (
    <Button
      variant="ghost"
      onClick={() => { haptic(); onClick(); }}
      className={`press flex h-12 w-full items-center justify-between rounded-2xl border-2 px-3.5 py-2 text-left ${active ? "border-primary bg-primary/10" : "border-border bg-card"}`}
    >
      <span className="truncate text-[14px] font-bold">{label}</span>
      <span className={`grid size-5 shrink-0 place-items-center rounded-full border-2 ${active ? "border-primary bg-primary text-primary-foreground" : "border-border"}`}>
        {active && <Check className="size-3" strokeWidth={3.5} />}
      </span>
    </Button>
  );
}

function Pill({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <Button
      variant="ghost"
      onClick={() => { haptic(); onClick(); }}
      className={`press h-auto rounded-full border-2 px-3.5 py-2 text-sm font-bold ${active ? "border-primary bg-primary text-primary-foreground" : "border-border bg-card text-muted-foreground"}`}
    >
      {children}
    </Button>
  );
}
