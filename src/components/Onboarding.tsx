import { BloomIntro } from "./BloomIntro";
import { useState, useRef, useEffect, type ReactNode } from "react";
import {
  ArrowRight,
  ArrowLeft,
  Check,
  ChevronRight,
  Languages,
  SlidersHorizontal,
  X,
  ShieldCheck,
  RotateCcw,
} from "lucide-react";
import { haptic } from "./Shell";
import { SheetPicker } from "./SheetPicker";
import { setState, useStore, type State } from "@/lib/store";
import { LANGUAGES, TONES } from "@/lib/catalog";
import { savePersonalisation } from "@/lib/account";
import { toast } from "sonner";
import {
  findScene,
  heroScenes,
  photo,
  previewLines,
  scenes,
  tourPreferences,
  type Scene,
} from "@/lib/tour";
import { Character, CoverPhone, TryReply, TryAssistant, Wordmark, VoiceSample } from "./PhoneStory";

type Props = { onComplete: () => void; onExit?: () => void; signedIn?: boolean };
const steps = [
  "Goals",
  "Your focus",
  "Reply",
  "Assistant",
  "Language",
  "Style",
  "Your Riff",
] as const;

function Welcome({
  start,
  skip,
  replay,
}: {
  start: () => void;
  skip: () => void;
  replay: boolean;
}) {
  const [hero, setHero] = useState(0);
  const scene = heroScenes[hero]!;
  const swipe = useRef<number | null>(null);
  return (
    <main className="rt-shell rt-welcome">
      <div
        className="rt-cover-scroll"
        onTouchStart={(e) => {
          swipe.current = e.touches[0]!.clientX;
        }}
        onTouchEnd={(e) => {
          const dx = e.changedTouches[0]!.clientX - (swipe.current ?? 0);
          if (swipe.current !== null && Math.abs(dx) > 48)
            setHero((i) => (i + (dx < 0 ? 1 : 2)) % 3);
          swipe.current = null;
        }}
      >
        <div className="rt-hero" key={scene.key}>
          <img className="rt-hero-bg" fetchPriority="high" src={photo(scene)} alt="" />
          <div className="rt-brand-line">
            <Wordmark />
            <button type="button" onClick={skip}>
              {replay ? "Close" : "Skip"}
            </button>
          </div>
          <CoverPhone scene={scene} />
        </div>
        <div className="rt-cover-caption" aria-live="polite">
          <h1>
            {scene.hook[0]}
            <br />
            <em>{scene.hook[1]}</em>
          </h1>
          <p>{scene.caption}</p>
        </div>
      </div>
      <footer className="rt-welcome-bottom">
        <div className="rt-dots" aria-label="Stories">
          {heroScenes.map((s, i) => (
            <button
              key={s.key}
              type="button"
              aria-current={i === hero ? "step" : undefined}
              aria-label={s.label}
              onClick={() => setHero(i)}
            >
              <i />
            </button>
          ))}
        </div>
        <button className="rt-next" type="button" onClick={start}>
          Make Riff mine <ArrowRight />
        </button>
        {replay ? (
          <button type="button" className="rt-skip" onClick={skip}>
            Keep my current settings
          </button>
        ) : (
          <button type="button" className="rt-skip" onClick={skip}>
            Already use Riffli? <strong>Sign in</strong>
          </button>
        )}
      </footer>
    </main>
  );
}

export function TourHead({ scene }: { scene: Scene }) {
  return (
    <div className="rt-mast">
      <img alt="" src={photo(scene)} />
      <Wordmark />
    </div>
  );
}
function Heading({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="rt-heading">
      <h1 tabIndex={-1}>{title}</h1>
      <p>{children}</p>
    </div>
  );
}
function RadioGroup({
  items,
  value,
  onChange,
  label,
}: {
  items: readonly string[];
  value: string;
  onChange: (value: string) => void;
  label: string;
}) {
  return (
    <fieldset className="rt-group">
      <legend>{label}</legend>
      <div>
        {items.map((choice) => (
          <button
            type="button"
            key={choice}
            aria-pressed={value === choice}
            onClick={() => {
              haptic();
              onChange(choice);
            }}
          >
            {choice === "Match conversation" ? "Match chat" : choice}
          </button>
        ))}
      </div>
    </fieldset>
  );
}

export function Onboarding({ onComplete, onExit, signedIn = false }: Props) {
  const existing = useStore();
  const [intro, setIntro] = useState(true);
  const [step, go] = useState(0);
  const [goals, setGoals] = useState<string[]>(() =>
    onExit ? scenes.filter((s) => s.title === existing.focus).map((s) => s.key) : [],
  );
  const [challenge, chooseChallenge] = useState(0);
  const [mode, setMode] = useState<string | null>(null);
  const [pick, setPick] = useState<number | null>(null);
  const [answered, setAnswered] = useState(false);
  const [language, setLanguage] = useState(onExit ? existing.language : "Auto");
  const [style, setStyle] = useState(onExit ? existing.style : "Auto");
  const [emoji, setEmoji] = useState(onExit ? existing.emoji : "Minimal");
  const [length, setLength] = useState(onExit ? existing.length : "Short");
  const [saving, setSaving] = useState(false);
  const inFlight = useRef(false);
  const page = useRef<HTMLDivElement>(null);
  const scene = findScene(goals[0] ?? "dating");
  const previewScene = mode ? findScene(mode) : scene;
  const assistantScene = goals.length > 1 ? findScene(goals[1]!) : scene;
  const stepsComplete = Number(pick !== null) + Number(answered);
  const chooseGoal = (id: string) => {
    haptic();
    const next = goals.includes(id) ? goals.filter((n) => n !== id) : [...goals, id];
    if (next[0] !== goals[0]) {
      chooseChallenge(0);
      setPick(null);
    }
    if (next[1] !== goals[1] || next[0] !== goals[0]) {
      setAnswered(false);
      setMode(null);
    }
    setGoals(next);
  };
  function move(n: number) {
    if (saving) return;
    haptic();
    go(n);
  }
  useEffect(() => {
    if (step > 0) page.current?.querySelector("h1")?.focus({ preventScroll: true });
  }, [step]);

  async function finish(skip = false) {
    if (inFlight.current) return;
    if (skip && onExit) {
      onExit();
      return;
    }
    inFlight.current = true;
    setSaving(true);
    try {
      const prefs: Partial<State> =
        skip || goals.length === 0
          ? { onboarded: true }
          : tourPreferences(goals, scene, challenge, pick, language, style, emoji, length);
      // Retain any hand-written instructions when re-running the tour.
      if (
        onExit &&
        prefs.custom &&
        existing.custom &&
        !existing.custom.startsWith("When relevant, help with ")
      ) {
        prefs.custom = (existing.custom + "\n" + prefs.custom).slice(0, 800);
      }
      if (signedIn || onExit) await savePersonalisation(true, prefs);
      setState(prefs);
      haptic(22);
      onComplete();
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not save. Try again.");
    } finally {
      inFlight.current = false;
      setSaving(false);
    }
  }
  if (intro) return <BloomIntro onDone={() => setIntro(false)} />;
  if (step === 0)
    return <Welcome replay={!!onExit} start={() => move(1)} skip={() => void finish(true)} />;
  const inline = step === 3 || step === 4;
  const nextLabel = [
    "",
    "Continue",
    "Try it in a chat",
    pick === null ? "Skip practice" : "Try Assistant",
    answered ? "Choose my language" : "Skip this demo",
    "Choose my style",
    "Review my choices",
    onExit ? "Save preferences" : "Finish setup",
  ][step];
  return (
    <main className={"rt-shell rt-tour " + (inline ? "rt-demo" : "")}>
      {!inline && <TourHead scene={step === 1 ? scenes[4] : scene} />}
      <div className="rt-body">
        <div className="rt-progress">
          <button type="button" aria-label="Back" onClick={() => move(step - 1)}>
            <ArrowLeft size={21} />
          </button>
          <div
            role="progressbar"
            aria-label={steps[step - 1]}
            aria-valuemin={0}
            aria-valuenow={step}
            aria-valuemax={steps.length}
          >
            <i style={{ width: (100 * step) / steps.length + "%" }} />
          </div>
          <span>
            {step} / {steps.length}
          </span>
          {onExit ? (
            <button type="button" aria-label="Close tour" onClick={onExit}>
              <X size={20} />
            </button>
          ) : (
            step !== 7 && (
              <button type="button" onClick={() => void finish(true)}>
                Skip
              </button>
            )
          )}
        </div>
        <div className="rt-page" key={step} ref={page}>
          {step === 1 && (
            <>
              <Heading title="Where could you use a hand?">
                Pick as many as you like. We’ll try your first choice together.
              </Heading>
              <div className="rt-options">
                {scenes.map(({ key, title, Icon, hint }) => {
                  const at = goals.indexOf(key);
                  return (
                    <button
                      type="button"
                      key={key}
                      data-kind={key}
                      aria-pressed={at !== -1}
                      onClick={() => chooseGoal(key)}
                    >
                      <i>
                        <Icon size={21} />
                      </i>
                      <span>
                        {title}
                        <small>{hint}</small>
                      </span>
                      <b>{at !== -1 ? at + 1 : null}</b>
                    </button>
                  );
                })}
              </div>
            </>
          )}
          {step === 2 && (
            <>
              <Heading title="What’s the tricky part?">
                Choose the one thing you want this reply to do.
              </Heading>
              <div className="rt-message">
                <img alt="" src={photo(scene)} />
                <div>
                  <strong>{scene.person}</strong> · {scene.channel}
                  <p>{scene.line}</p>
                </div>
              </div>
              <div className="rt-options rt-compact">
                {scene.challenge.map((value, i) => (
                  <button
                    key={value}
                    type="button"
                    aria-pressed={challenge === i}
                    onClick={() => {
                      haptic();
                      chooseChallenge(i);
                      setPick(null);
                    }}
                  >
                    <span>{value}</span>
                    <b>{challenge === i && <Check size={16} />}</b>
                  </button>
                ))}
              </div>
              <div className="rt-insight">
                <Character size={44} />
                <p key={challenge}>{scene.examples[challenge]![1]}</p>
              </div>
            </>
          )}
          {step === 3 && (
            <>
              <Heading title={pick === null ? "Which reply is you?" : "Your draft, your call."}>
                {pick === null
                  ? "Tap the peach flower. Swipe through three replies and pick one."
                  : "Edit the draft in the box. Only you can send it in a real chat."}
              </Heading>
              <TryReply scene={scene} startAt={challenge} selected={pick} onPick={setPick} />
              <PracticeMark count={stepsComplete} />
            </>
          )}
          {step === 4 && (
            <>
              <Heading title="Ask about your screen.">
                Tap the coral arrow and try the question. You can also switch modes in the panel.
              </Heading>
              <div className="rt-switch-scene">
                {[...new Set([assistantScene, scenes[2], scenes[1], scenes[3]])]
                  .slice(0, 3)
                  .map((x) => (
                    <button
                      key={x.key}
                      type="button"
                      aria-pressed={x.key === (mode ?? assistantScene.key)}
                      onClick={() => {
                        setMode(x.key);
                        setAnswered(false);
                      }}
                    >
                      {x.key === "creator"
                        ? "Reel"
                        : x.key === "client"
                          ? "Client brief"
                          : x.key === "work"
                            ? "Job post"
                            : x.key === "friends"
                              ? "Plans"
                              : "Date idea"}
                    </button>
                  ))}
              </div>
              <TryAssistant
                scene={mode ? previewScene : assistantScene}
                key={mode ?? assistantScene.key}
                done={answered}
                onDone={() => setAnswered(true)}
              />
              <PracticeMark count={stepsComplete} />
            </>
          )}
          {step === 5 && (
            <>
              <Heading title="Which language feels right?">
                Auto follows the chat. Choose a language to make it your default.
              </Heading>
              <div className="rt-language-options">
                {["Auto", "English", "Roman Hinglish", "Hindi", "Gujarati", "Spanish"].map(
                  (value) => (
                    <button
                      key={value}
                      type="button"
                      aria-pressed={value === language}
                      onClick={() => {
                        haptic();
                        setLanguage(value);
                      }}
                    >
                      {value === "Auto" ? "Auto-detect" : value}
                      {value === language && <Check size={15} />}
                    </button>
                  ),
                )}
              </div>
              <div className="flex items-center gap-2.5">
                <Languages size={19} className="shrink-0 text-[#714134]" />
                <div className="min-w-0 flex-1">
                  <SheetPicker
                    title="Reply language"
                    description="Choose the language Riff writes in by default."
                    ariaLabel="All languages"
                    value={language}
                    options={LANGUAGES.map((name) => ({
                      value: name,
                      label: name === "Auto" ? "All languages · Auto" : name,
                    }))}
                    onChange={setLanguage}
                    triggerClassName="w-full h-12"
                  />
                </div>
              </div>
              <div className="rt-local-sample">
                <span>Example · {language === "Auto" ? "matching English" : language}</span>
                <div>When should we meet?</div>
                <div dir="auto" key={language}>
                  {previewLines[language] ?? previewLines["English"]}
                </div>
              </div>
            </>
          )}
          {step === 6 && (
            <>
              <Heading title="Make it sound like you.">
                Set a starting style. You can change it for each app later.
              </Heading>
              <div className="flex items-center gap-2.5">
                <SlidersHorizontal size={19} className="shrink-0 text-[#714134]" />
                <div className="min-w-0 flex-1">
                  <SheetPicker
                    title="Default tone"
                    description="Pick how your replies should feel. You can customize per app later."
                    ariaLabel="Default tone"
                    value={style}
                    options={TONES.map((name) => ({
                      value: name,
                      label: name === "Auto" ? "Auto · Match the conversation" : name,
                    }))}
                    onChange={setStyle}
                    triggerClassName="w-full h-12"
                  />
                </div>
              </div>
              <RadioGroup
                label="Reply length"
                items={["Short", "Medium", "Detailed"]}
                value={length}
                onChange={setLength}
              />
              <RadioGroup
                label="Emoji style"
                items={["None", "Minimal", "Match conversation"]}
                value={emoji}
                onChange={setEmoji}
              />
              <div className="rt-voice-note">
                <VoiceSample />
                <p>
                  On Android, open Assistant to opt into hands-free voice. This preview doesn’t use
                  your mic.
                </p>
              </div>
            </>
          )}
          {step === 7 && (
            <>
              <Heading title="Meet your Riff.">
                {stepsComplete === 2
                  ? "You’ve tried both modes. Here’s how they work on your phone."
                  : "One bubble, two modes. You choose where Riff appears."}
              </Heading>
              <div className="rt-pair">
                <div>
                  <Character size={56} />
                  <div>
                    <strong>Reply</strong>
                    <p>Open a chat and tap Riff. Swipe, pick a draft and edit before you send.</p>
                  </div>
                </div>
                <div>
                  <Character red size={56} />
                  <div>
                    <strong>Assistant</strong>
                    <p>
                      Tap the coral arrow or choose Assistant. Type a question, or say “Hey Riff”
                      after voice setup.
                    </p>
                  </div>
                </div>
              </div>
              <button className="rt-summary" type="button" onClick={() => move(5)}>
                <div>
                  <small>YOUR DEFAULTS</small>
                  {language === "Auto" ? "Auto language" : language} ·{" "}
                  {style === "Auto" ? "Auto tone" : style} · {length}
                </div>
                <ChevronRight size={19} />
              </button>
              <p className="rt-footnote">
                <ShieldCheck size={18} />
                {onExit
                  ? "Save to update your preferences, or close to keep the old ones."
                  : "The practice was free. Live AI requests use credits. You can set up the Android bubble after sign-in."}
              </p>
              <button type="button" className="rt-replay" onClick={() => move(3)}>
                <RotateCcw size={15} /> Replay the examples
              </button>
            </>
          )}
        </div>
        <footer className="rt-footer">
          <button
            type="button"
            className={
              "rt-next " +
              (inline && ((step === 3 && pick === null) || (step === 4 && !answered))
                ? "rt-muted-next"
                : "")
            }
            disabled={saving || (step === 1 && !goals.length)}
            onClick={() => (step === steps.length ? void finish() : move(step + 1))}
          >
            {saving ? "Saving…" : nextLabel}
            <ArrowRight />
          </button>
        </footer>
      </div>
    </main>
  );
}

function PracticeMark({ count }: { count: number }) {
  return (
    <div aria-live="polite" className="rt-practice">
      <i className={count > 0 ? "complete" : ""} />
      <i className={count > 1 ? "complete" : ""} />
      {count === 2 ? "Both modes tried" : count + " of 2 tried"} · Practice only · No credits used
    </div>
  );
}
