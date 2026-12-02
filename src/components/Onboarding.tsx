import { Button } from "@/components/ui/button";
import { useState } from "react";
import { Check } from "lucide-react";
import { Riff, type Mood } from "./Riff";
import { haptic } from "./Shell";
import { setState } from "@/lib/store";
import { isAndroidApp } from "@/lib/native";

const FOCUS = [
  { label: "Everyday chats", hint: "WhatsApp, family & friends" },
  { label: "Dating and flirting", hint: "Tinder, Bumble, Hinge" },
  { label: "Social media", hint: "Instagram DMs & comments" },
  { label: "Professional", hint: "LinkedIn, Slack, Email" },
  { label: "Everything", hint: "All chats in one place" },
];
const LANGS = ["Auto", "English", "Roman Hinglish", "Hindi", "Gujarati"];
const STYLES = ["Natural", "Friendly", "Confident", "Professional"];

export function Onboarding() {
  const [step, setStep] = useState(0);
  const [focus, setFocus] = useState("Everything");
  const [lang, setLang] = useState("Auto");
  const [style, setStyle] = useState("Natural");
  const finish = () => {
    haptic(20);
    setState({ onboarded: true, focus: focus || "Everything", language: lang, style });
    if (isAndroidApp()) location.assign("/setup");
  };
  const next = () => {
    haptic();
    setStep((s) => s + 1);
  };
  const moods: Mood[] = ["curious", "wink"];

  return (
    <div className="mx-auto flex min-h-dvh max-w-md flex-col bg-background px-6 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-[max(env(safe-area-inset-top),1.5rem)]">
      <div className="mb-3 flex items-center justify-between">
        <span className="font-display text-2xl font-extrabold text-primary">riffli</span>
        <Button variant="ghost" onClick={finish} className="h-8 px-2 text-sm font-bold text-muted-foreground">Skip</Button>
      </div>
      <div className="flex items-center gap-3">
        <div className="h-2.5 flex-1 overflow-hidden rounded-full bg-muted">
          <div className="h-full rounded-full bg-primary transition-all duration-500" style={{ width: `${((step + 1) / 2) * 100}%` }} />
        </div>
        <span className="text-xs font-extrabold text-muted-foreground">{step + 1} / 2</span>
      </div>

      <div key={step} className="anim-pop mt-5 flex-1">
        <div className="flex items-center gap-3">
          <div className="shrink-0 rounded-full border-2 border-primary/25 bg-card p-1 shadow-sm"><Riff size={64} mood={moods[step] ?? "happy"} /></div>
          <div className="relative rounded-2xl rounded-tl-md bg-butter px-4 py-3 font-display text-lg font-extrabold leading-snug text-foreground">
            {step === 0 ? <>Where do you want <span className="text-primary">better replies</span>?</> : <>Pick your <span className="text-primary">vibe & language</span></>}
          </div>
        </div>
        {step === 0 ? (
          <div className="mt-5 space-y-2.5">
            {FOCUS.map((f, i) => (
              <Option key={f.label} label={f.label} hint={f.hint} active={focus === f.label} delay={i * 45} onClick={() => { haptic(); setFocus(f.label); }} />
            ))}
          </div>
        ) : (
          <div className="mt-5">
            <p className="mb-3 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">Language</p>
            <div className="flex flex-wrap gap-2">
              {LANGS.map((l) => (
                <Pill key={l} active={lang === l} onClick={() => { haptic(); setLang(l); }}>{l === "Auto" ? "Auto detect" : l}</Pill>
              ))}
            </div>
            <p className="mb-3 mt-5 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">Style</p>
            <div className="space-y-2.5">
              {STYLES.map((s, i) => <Option key={s} label={s} active={style === s} delay={i * 45} onClick={() => { haptic(); setStyle(s); }} />)}
            </div>
          </div>
        )}
      </div>

      <Button
        variant="ghost"
        onClick={step === 1 ? finish : next}
        className="btn-3d mt-5 h-14 w-full rounded-2xl text-base font-extrabold"
      >
        {step === 0 ? "Continue" : "Start replying"}
      </Button>
    </div>
  );
}

function Option({ label, hint, active, onClick, delay }: { label: string; hint?: string; active: boolean; onClick: () => void; delay: number }) {
  return (
    <Button
      variant="ghost"
      onClick={onClick}
      style={{ animationDelay: `${delay}ms` }}
      className={`anim-pop press flex h-auto w-full items-center justify-between rounded-2xl border-2 px-4 py-3.5 text-left transition-all ${active ? "border-primary bg-primary/12 shadow-sm" : "border-border bg-card"}`}
    >
      <span>
        <span className="block text-base font-bold">{label}</span>
        {hint && <span className="block text-xs font-medium text-muted-foreground">{hint}</span>}
      </span>
      <span className={`grid size-7 shrink-0 place-items-center rounded-full border-2 transition-all ${active ? "scale-110 border-primary bg-primary text-primary-foreground" : "border-border"}`}>
        {active && <Check className="size-4" strokeWidth={3.5} />}
      </span>
    </Button>
  );
}

function Pill({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <Button variant="ghost" onClick={onClick} className={`press rounded-full border-2 px-4 py-2.5 font-bold transition-all ${active ? "border-primary bg-primary text-primary-foreground" : "border-border bg-card text-muted-foreground"}`}>{children}</Button>
  );
}
