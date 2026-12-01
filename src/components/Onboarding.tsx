import { Button } from "@/components/ui/button";
import { useState } from "react";
import { Check } from "lucide-react";
import { Riff, type Mood } from "./Riff";
import { haptic } from "./Shell";
import { setState } from "@/lib/store";
import { isAndroidApp } from "@/lib/native";

const FOCUS = ["Everyday chats", "Dating and flirting", "Social media", "Professional conversations", "Everything"];
const LANGS = ["Auto", "English", "Roman Hinglish", "Hindi", "Gujarati"];
const STYLES = ["Natural", "Friendly", "Confident", "Professional"];

export function Onboarding() {
  const [step, setStep] = useState(0);
  const [focus, setFocus] = useState("");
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
  const moods: Mood[] = ["happy", "curious", "wink"];

  return (
    <div className="mx-auto flex min-h-dvh max-w-md flex-col bg-background px-6 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-[max(env(safe-area-inset-top),1.5rem)]">
      <div className="mb-3 flex items-center justify-between"><span className="font-display text-xl font-bold">riffli</span><span className="text-xs font-semibold text-muted-foreground">{step + 1} / 3</span></div>
      {step > 0 && (
        <div className="flex items-center gap-3">
          <div className="h-2.5 flex-1 overflow-hidden rounded-full bg-muted">
            <div className="h-full rounded-full bg-peach transition-all duration-500" style={{ width: `${(step / 2) * 100}%` }} />
          </div>
          <Button variant="ghost" onClick={finish} className="text-sm font-bold text-muted-foreground">Skip</Button>
        </div>
      )}

      {step === 0 ? (
        <div key="w" className="anim-pop flex flex-1 flex-col items-center justify-center text-center">
          <div className="relative">
            
            <Riff size={180} mood="happy" />
          </div>
          <h1 className="mt-6 text-[34px] font-bold leading-tight">Meet Riff.<br />Find your words.</h1>
          <p className="mt-3 max-w-[260px] text-base font-medium text-muted-foreground">Your little companion for better conversations.</p>
        </div>
      ) : (
        <div key={step} className="anim-pop mt-5 flex-1">
          <div className="flex items-start gap-3">
            <div className="shrink-0 rounded-full border border-border bg-card p-1"><Riff size={64} mood={moods[step] ?? "happy"} /></div>
            <div className="relative rounded-2xl rounded-tl-md bg-accent px-4 py-3 text-lg font-bold leading-snug">
              {step === 1 ? <>Where do you need a <span className="text-accent-foreground">little help</span>?</> : <>How do you <span className="text-accent-foreground">like to text</span>?</>}
            </div>
          </div>
          {step === 1 ? (
            <div className="mt-5 space-y-2">
              {FOCUS.map((f, i) => (
                <Option key={f} label={f} active={focus === f} delay={i * 50} onClick={() => { haptic(); setFocus(f); }} />
              ))}
            </div>
          ) : (
            <div className="mt-5">
              <p className="mb-3 text-sm font-extrabold uppercase tracking-wider text-muted-foreground">Language</p>
              <div className="flex flex-wrap gap-2">
                {LANGS.map((l) => (
                  <Pill key={l} active={lang === l} onClick={() => setLang(l)}>{l === "Auto" ? "Auto detect" : l}</Pill>
                ))}
              </div>
              <p className="mb-3 mt-5 text-sm font-extrabold uppercase tracking-wider text-muted-foreground">Style</p>
              <div className="space-y-3">
                {STYLES.map((s, i) => <Option key={s} label={s} active={style === s} delay={i * 50} onClick={() => setStyle(s)} />)}
              </div>
            </div>
          )}
        </div>
      )}

      <Button variant="ghost"
        disabled={step === 1 && !focus}
        onClick={step === 2 ? finish : next}
        className="btn-3d mt-5 h-14 w-full rounded-2xl text-base font-bold"
      >
        {step === 0 ? "Let's go" : step === 1 ? "Continue" : "Meet your Riff"}
      </Button>
    </div>
  );
}

function Option({ label, active, onClick, delay }: { label: string; active: boolean; onClick: () => void; delay: number }) {
  return (
    <Button variant="ghost"
      onClick={onClick}
      style={{ animationDelay: `${delay}ms` }}
      className={`anim-pop press flex w-full items-center justify-between h-auto rounded-2xl border px-4 py-3.5 text-left text-base font-semibold transition-colors ${active ? "border-accent-foreground/30 bg-accent" : "border-border bg-card"}`}
    >
      {label}
      <span className={`grid size-7 place-items-center rounded-full border-2 transition-all ${active ? "scale-110 border-peach bg-peach" : "border-border"}`}>
        {active && <Check className="size-4 text-foreground" strokeWidth={3.5} />}
      </span>
    </Button>
  );
}

function Pill({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <Button variant="ghost" onClick={onClick} className={`press rounded-full border-2 px-4 py-2.5 font-bold ${active ? "border-accent-foreground/30 bg-accent" : "border-border bg-card text-muted-foreground"}`}>{children}</Button>
  );
}
