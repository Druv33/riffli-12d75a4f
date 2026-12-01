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
      {step > 0 && (
        <div className="flex items-center gap-3">
          <div className="h-2.5 flex-1 overflow-hidden rounded-full bg-muted">
            <div className="h-full rounded-full bg-peach transition-all duration-500" style={{ width: `${(step / 2) * 100}%` }} />
          </div>
          <button onClick={finish} className="text-sm font-bold text-muted-foreground">Skip</button>
        </div>
      )}

      {step === 0 ? (
        <div key="w" className="anim-pop flex flex-1 flex-col items-center justify-center text-center">
          <div className="relative">
            <div className="absolute inset-0 -z-10 scale-125 rounded-full bg-butter blur-2xl" />
            <Riff size={200} mood="happy" />
          </div>
          <h1 className="mt-8 text-[34px] font-black leading-tight tracking-tight">Never get stuck<br />for words.</h1>
          <p className="mt-3 text-lg font-semibold text-muted-foreground">Your little companion for better conversations.</p>
        </div>
      ) : (
        <div key={step} className="anim-pop mt-8 flex-1">
          <div className="flex items-start gap-3">
            <div className="shrink-0 rounded-full border border-border bg-card p-1"><Riff size={64} mood={moods[step] ?? "happy"} /></div>
            <div className="card-soft relative rounded-3xl rounded-tl-md px-5 py-4 text-xl font-extrabold leading-snug">
              {step === 1 ? <>Where do you need a <span className="text-[oklch(0.62_0.14_50)]">little help</span>?</> : <>How do you <span className="text-[oklch(0.62_0.14_50)]">like to text</span>?</>}
            </div>
          </div>
          {step === 1 ? (
            <div className="mt-8 space-y-3">
              {FOCUS.map((f, i) => (
                <Option key={f} label={f} active={focus === f} delay={i * 50} onClick={() => { haptic(); setFocus(f); }} />
              ))}
            </div>
          ) : (
            <div className="mt-8">
              <p className="mb-3 text-sm font-extrabold uppercase tracking-wider text-muted-foreground">Language</p>
              <div className="flex flex-wrap gap-2">
                {LANGS.map((l) => (
                  <Pill key={l} active={lang === l} onClick={() => setLang(l)}>{l === "Auto" ? "Auto detect" : l}</Pill>
                ))}
              </div>
              <p className="mb-3 mt-7 text-sm font-extrabold uppercase tracking-wider text-muted-foreground">Style</p>
              <div className="space-y-3">
                {STYLES.map((s, i) => <Option key={s} label={s} active={style === s} delay={i * 50} onClick={() => setStyle(s)} />)}
              </div>
            </div>
          )}
        </div>
      )}

      <button
        disabled={step === 1 && !focus}
        onClick={step === 2 ? finish : next}
        className="btn-3d mt-6 h-16 w-full rounded-full text-lg font-black"
      >
        {step === 0 ? "Let's go" : step === 1 ? "Continue" : "Meet your Riff"}
      </button>
    </div>
  );
}

function Option({ label, active, onClick, delay }: { label: string; active: boolean; onClick: () => void; delay: number }) {
  return (
    <button
      onClick={onClick}
      style={{ animationDelay: `${delay}ms` }}
      className={`anim-pop press flex w-full items-center justify-between rounded-3xl border-2 px-5 py-5 text-left text-lg font-bold transition-colors ${active ? "border-peach bg-butter/60" : "border-transparent bg-card card-soft"}`}
    >
      {label}
      <span className={`grid size-7 place-items-center rounded-full border-2 transition-all ${active ? "scale-110 border-peach bg-peach" : "border-border"}`}>
        {active && <Check className="size-4 text-foreground" strokeWidth={3.5} />}
      </span>
    </button>
  );
}

function Pill({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button onClick={onClick} className={`press rounded-full border-2 px-4 py-2.5 font-bold ${active ? "border-peach bg-butter/60" : "border-border bg-card text-muted-foreground"}`}>{children}</button>
  );
}
