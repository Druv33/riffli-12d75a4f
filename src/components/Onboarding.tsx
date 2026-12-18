import { Button } from "@/components/ui/button";
import { useState, useEffect, useRef } from "react";
import {
  BriefcaseBusiness,
  Check,
  ChevronLeft,
  Heart,
  Mail,
  MessageCircle,
  Mic,
  Sparkles,
  Zap,
  Instagram,
  Youtube,
  Users,
  Smartphone,
  Globe,
  Bot,
  Share2,
  ArrowRight,
  MousePointerClick,
} from "lucide-react";
import { Riff } from "./Riff";
import { haptic } from "./Shell";
import { setState } from "@/lib/store";
import { savePersonalisation } from "@/lib/account";
import { PLATFORM_ICONS } from "@/lib/platform-icons";
import { toast } from "sonner";

const GOALS = [
  { id: "dating", label: "Get better dating replies & real dates", focus: "Dating & connection", Icon: Heart },
  { id: "clients", label: "Close freelance & business clients", focus: "Clients & business", Icon: BriefcaseBusiness },
  { id: "fast", label: "Reply 3× faster on WhatsApp & IG", focus: "Everyday chats", Icon: Zap },
  { id: "voice", label: "Control my phone hands-free by voice", focus: "Everything", Icon: Mic },
  { id: "work", label: "Write sharper emails & LinkedIn DMs", focus: "Work & professional", Icon: Mail },
  { id: "overthink", label: "Stop overthinking every message", focus: "Everyday chats", Icon: Sparkles },
];

const SOURCES = [
  { id: "instagram", label: "Instagram / Reels", Icon: Instagram },
  { id: "youtube", label: "YouTube", Icon: Youtube },
  { id: "friends", label: "Friends or Family", Icon: Users },
  { id: "playstore", label: "Google Play Store", Icon: Smartphone },
  { id: "x", label: "X / Reddit / Threads", Icon: Globe },
  { id: "ai", label: "AI Assistant or Search", Icon: Bot },
  { id: "other", label: "Somewhere else", Icon: Share2 },
];

const LANGS = ["Auto", "English", "Roman Hinglish", "Hindi", "Spanish", "French"];
const STYLES = ["Auto", "Natural", "Friendly", "Confident", "Professional"];
const EMOJIS = ["None", "Minimal", "Match conversation"];

const SAMPLE = [
  {
    tag: "DATING MATCH",
    prompt: "Your travel photos look amazing! Where was that last one taken?",
    replies: [
      {
        tone: "PLAYFUL & WARM",
        text: "Good eye 😄 Weekend escape—still dreaming about the food there. Where's your favorite spot?",
      },
      {
        tone: "CONFIDENT & CURIOUS",
        text: "Appreciate that! Spontaneous getaway. Tell me your best travel story and I'll share mine.",
      },
    ],
  },
  {
    tag: "CLIENT DM",
    prompt: "Could you do this project for $400 instead of $500?",
    replies: [
      {
        tone: "CLEAR & CONFIDENT",
        text: "I can keep it at $500 and include priority delivery. Would that work for your timeline?",
      },
      {
        tone: "WARM & FLEXIBLE",
        text: "I appreciate the budget! At $400 I can offer a lighter scope so quality stays sharp.",
      },
    ],
  },
  {
    tag: "FRIEND",
    prompt: "Long time no see! What's been new with you?",
    replies: [
      {
        tone: "EASYGOING",
        text: "Life's been moving fast 😄 Good things happening—how's everything on your end?",
      },
      {
        tone: "WARM",
        text: "So good to hear from you! Way too long—we need to catch up properly soon.",
      },
    ],
  },
  {
    tag: "WORK",
    prompt: "Quick check—can you share a status update?",
    replies: [
      {
        tone: "SHARP & DIRECT",
        text: "On it—wrapping up the final section now and will send it over by 4 PM.",
      },
      {
        tone: "FRIENDLY PRO",
        text: "Sure thing! The core work is done and I'll share a quick summary shortly.",
      },
    ],
  },
];

const SHOWCASE_APPS = [
  "WhatsApp",
  "Instagram",
  "Bumble",
  "Hinge",
  "Gmail",
  "LinkedIn",
  "YouTube",
  "Gemini",
];

const CALIBRATION_TARGET = 2;
const TOTAL_STEPS = 8;

export function Onboarding({ onComplete }: { onComplete: () => void }) {
  const [step, setStep] = useState(0);
  const [selectedGoals, setSelectedGoals] = useState<string[]>(["dating", "fast"]);
  const [discovery, setDiscovery] = useState<string>("");
  const [lang, setLang] = useState("Auto");
  const [style, setStyle] = useState("Auto");
  const [emoji, setEmoji] = useState("Minimal");
  const [sample, setSample] = useState(0);
  const [picks, setPicks] = useState<Record<number, number>>({});
  const [saving, setSaving] = useState(false);

  const advanceTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(() => () => { if (advanceTimer.current) clearTimeout(advanceTimer.current); }, []);

  const pickedCount = Object.keys(picks).length;
  const calibrationDone = pickedCount >= CALIBRATION_TARGET;
  const currentChoice = picks[sample] ?? null;

  const toggleGoal = (id: string) => {
    haptic();
    setSelectedGoals((prev) =>
      prev.includes(id) ? (prev.length > 1 ? prev.filter((x) => x !== id) : prev) : [...prev, id],
    );
  };

  const finish = async () => {
    haptic(25);
    setSaving(true);
    const primaryGoal = GOALS.find((g) => g.id === selectedGoals[0]);
    const focus = selectedGoals.length >= 3 ? "Everything" : (primaryGoal?.focus ?? "Everything");
    const goalLabels = GOALS.filter((g) => selectedGoals.includes(g.id)).map((g) => g.label).join(", ");
    const sampleNotes = Object.entries(picks)
      .map(([idx, replyIdx]) => SAMPLE[Number(idx)]?.replies[replyIdx]?.text)
      .filter(Boolean)
      .join(" | ");
    const customParts = [
      goalLabels ? `My goals: ${goalLabels}` : "",
      discovery ? `Found via: ${discovery}` : "",
      sampleNotes ? `Replies that sound like me: ${sampleNotes}` : "",
    ].filter(Boolean);

    setState({
      onboarded: true,
      focus,
      language: lang,
      style,
      emoji,
      custom: customParts.join("\n"),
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
    if (step === TOTAL_STEPS - 1) void finish();
    else setStep((s) => s + 1);
  };

  const chooseSampleReply = (replyIndex: number) => {
    haptic();
    if (advanceTimer.current) clearTimeout(advanceTimer.current);
    const nextPicks = { ...picks, [sample]: replyIndex };
    setPicks(nextPicks);
    const count = Object.keys(nextPicks).length;
    if (count < CALIBRATION_TARGET) {
      const nextScenario = (sample + 1) % SAMPLE.length;
      advanceTimer.current = setTimeout(() => setSample(nextScenario), 160);
    }
  };

  const isShowcase = step <= 2;
  const canContinue = step === 6 ? calibrationDone : true;

  return (
    <main className="select-none mx-auto flex h-dvh max-w-md flex-col overflow-hidden bg-background pt-[max(env(safe-area-inset-top),0.85rem)]">
      {/* Top Bar */}
      <div className="shrink-0 px-5">
        <div className="mb-2.5 flex h-10 items-center justify-between">
          {step > 0 ? (
            <Button
              variant="ghost"
              aria-label="Back"
              onClick={() => { haptic(); setStep((s) => s - 1); }}
              className="grid size-10 place-items-center rounded-full bg-muted/80"
            >
              <ChevronLeft className="size-5" />
            </Button>
          ) : (
            <div className="flex items-center gap-2">
              <Riff size={28} mood="happy" />
              <span className="font-display text-2xl font-extrabold tracking-tight text-primary">riffli</span>
            </div>
          )}

          {isShowcase ? (
            <button
              type="button"
              onClick={() => { haptic(); setStep(3); }}
              className="rounded-full px-3 py-1.5 text-xs font-extrabold text-muted-foreground hover:text-foreground"
            >
              Skip
            </button>
          ) : (
            <span className="rounded-full bg-muted px-3 py-1 text-[11px] font-extrabold text-muted-foreground">
              {step - 2} of {TOTAL_STEPS - 3}
            </span>
          )}
        </div>

        {/* Segmented Progress Bar (only on personalisation steps 3..7) */}
        {!isShowcase && (
          <div className="flex gap-1.5">
            {Array.from({ length: TOTAL_STEPS - 3 }, (_, i) => (
              <div
                key={i}
                className={`h-1.5 flex-1 rounded-full transition-colors duration-200 ${
                  i <= step - 3 ? "bg-primary" : "bg-muted"
                }`}
              />
            ))}
          </div>
        )}
      </div>

      {/* Main Content Area */}
      <div className="min-h-0 flex-1 overflow-y-auto px-5 pb-3 pt-3">
        {/* SLIDE 0: Dating & Chemistry Hero */}
        {step === 0 && (
          <div key="s0" className="anim-pop flex h-full flex-col justify-between">
            <div className="relative mx-auto mt-1 w-full max-w-[300px] rounded-[32px] border-[6px] border-[#19171F] bg-[#FFFDF9] p-3.5 shadow-[0_20px_50px_-15px_rgba(25,23,31,0.22)]">
              {/* Status Notch */}
              <div className="mx-auto mb-3 h-1.5 w-16 rounded-full bg-[#19171F]/15" />
              {/* Mock Dating Header */}
              <div className="flex items-center justify-between border-b border-border/60 pb-2.5">
                <div className="flex items-center gap-2">
                  <span className="grid size-8 place-items-center rounded-full bg-[#FFE2D6] text-xs font-black text-[#D94A27]">A</span>
                  <div>
                    <p className="text-xs font-black leading-tight">Ananya · 24</p>
                    <p className="text-[10px] font-bold text-emerald-600">Online now</p>
                  </div>
                </div>
                <span className="rounded-full bg-[#FFF2B2] px-2 py-0.5 text-[10px] font-black text-[#6D4C00]">Match</span>
              </div>

              {/* Incoming Bubble */}
              <div className="mt-3 max-w-[85%] rounded-2xl rounded-tl-sm bg-muted px-3 py-2 text-[11.5px] font-semibold leading-snug text-foreground">
                Your Goa photos look unreal 😍 when are you planning the next trip?
              </div>

              {/* Floating Riffli Bubble + Reply Cards */}
              <div className="mt-3 rounded-2xl border border-[#F6B8A6]/70 bg-white p-2.5 shadow-sm">
                <div className="mb-2 flex items-center justify-between">
                  <div className="flex items-center gap-1.5">
                    <Riff size={20} mood="wink" />
                    <span className="text-[10px] font-black uppercase tracking-wider text-primary">Riff Replies</span>
                  </div>
                  <span className="rounded-full bg-[#FFF0EA] px-2 py-0.5 text-[9px] font-extrabold text-[#D94A27]">
                    1-Tap Insert
                  </span>
                </div>
                <div className="space-y-1.5">
                  <div className="rounded-xl border border-primary/40 bg-[#FFF7F3] px-2.5 py-2">
                    <p className="text-[9px] font-black uppercase tracking-wide text-primary">Playful</p>
                    <p className="mt-0.5 text-[11px] font-bold leading-snug text-foreground">
                      Depends—are you nominating yourself as co-planner over coffee this week? 😄
                    </p>
                  </div>
                  <div className="rounded-xl bg-muted/60 px-2.5 py-1.5 opacity-80">
                    <p className="text-[9px] font-black uppercase tracking-wide text-muted-foreground">Warm</p>
                    <p className="mt-0.5 truncate text-[10.5px] font-semibold text-foreground">
                      Thanks! Thinking hills next—any favorite spots?
                    </p>
                  </div>
                </div>
              </div>
            </div>

            <div className="mt-5 text-center">
              <p className="text-[11px] font-black uppercase tracking-[0.14em] text-primary">Dating &amp; Everyday Chats</p>
              <h1 className="mt-1.5 text-[27px] font-black leading-[1.12] tracking-tight text-foreground">
                Turn dry matches into real dates
              </h1>
              <p className="mx-auto mt-2 max-w-[300px] text-[13.5px] font-semibold leading-snug text-muted-foreground">
                One tap reads the chat and writes replies that sound effortlessly like you—never robotic.
              </p>
            </div>
          </div>
        )}

        {/* SLIDE 1: Clients & Business Deals Hero */}
        {step === 1 && (
          <div key="s1" className="anim-pop flex h-full flex-col justify-between">
            <div className="relative mx-auto mt-1 w-full max-w-[300px] rounded-[32px] border-[6px] border-[#19171F] bg-[#FFFDF9] p-3.5 shadow-[0_20px_50px_-15px_rgba(25,23,31,0.22)]">
              <div className="mx-auto mb-3 h-1.5 w-16 rounded-full bg-[#19171F]/15" />
              <div className="flex items-center justify-between border-b border-border/60 pb-2.5">
                <div className="flex items-center gap-2">
                  <span className="grid size-8 place-items-center rounded-full bg-[#E5F0FF] text-xs font-black text-[#1D4ED8]">M</span>
                  <div>
                    <p className="text-xs font-black leading-tight">Marcus · Agency Lead</p>
                    <p className="text-[10px] font-bold text-muted-foreground">WhatsApp Business</p>
                  </div>
                </div>
                <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-black text-emerald-700">Client</span>
              </div>

              <div className="mt-3 max-w-[88%] rounded-2xl rounded-tl-sm bg-muted px-3 py-2 text-[11.5px] font-semibold leading-snug">
                Love the portfolio! Can you deliver the landing page for $400 instead of $650?
              </div>

              {/* Callout Badge with Curved Arrow */}
              <div className="mt-2.5 flex items-center justify-end gap-1.5 pr-1">
                <span className="rounded-full bg-[#19171F] px-2.5 py-1 text-[10px] font-extrabold text-white shadow-xs">
                  Hold your rate politely
                </span>
                <svg width="22" height="22" viewBox="0 0 24 24" fill="none" className="text-primary">
                  <path d="M4 5C13 5 18 9 18 19M18 19L13 14.5M18 19L22 14.5" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
              </div>

              <div className="mt-1 rounded-2xl border border-primary/50 bg-[#FFF7F3] p-3 shadow-sm">
                <div className="flex items-center justify-between">
                  <span className="text-[9.5px] font-black uppercase tracking-wide text-primary">Confident Close</span>
                  <MousePointerClick className="size-3.5 text-primary" />
                </div>
                <p className="mt-1 text-[11.5px] font-bold leading-snug text-foreground">
                  Glad you liked it! I can hold $650 with 48h priority delivery + mobile polish, or do a lean 1-page sprint at $450. Which fits better?
                </p>
              </div>
            </div>

            <div className="mt-5 text-center">
              <p className="text-[11px] font-black uppercase tracking-[0.14em] text-primary">Clients, Work &amp; Emails</p>
              <h1 className="mt-1.5 text-[27px] font-black leading-[1.12] tracking-tight text-foreground">
                Reply sharper &amp; close deals faster
              </h1>
              <p className="mx-auto mt-2 max-w-[300px] text-[13.5px] font-semibold leading-snug text-muted-foreground">
                Negotiate rates, follow up on LinkedIn, and answer emails in seconds without second-guessing.
              </p>
            </div>
          </div>
        )}

        {/* SLIDE 2: How Riffli Works Everywhere */}
        {step === 2 && (
          <div key="s2" className="anim-pop flex h-full flex-col justify-between">
            <div className="mt-1">
              {/* App Icons Ribbon */}
              <div className="mx-auto grid max-w-[310px] grid-cols-4 gap-2.5">
                {SHOWCASE_APPS.map((name) => (
                  <div
                    key={name}
                    className="flex flex-col items-center gap-1 rounded-2xl border border-border/60 bg-card py-2.5 shadow-2xs"
                  >
                    <img
                      src={PLATFORM_ICONS[name]}
                      alt={name}
                      className="size-8 rounded-xl object-cover shadow-2xs"
                    />
                    <span className="max-w-[66px] truncate text-[10px] font-extrabold text-muted-foreground">{name}</span>
                  </div>
                ))}
              </div>

              {/* 3 Real Gestures Card */}
              <div className="mx-auto mt-4 max-w-[320px] rounded-[24px] border border-border/70 bg-card p-3.5 shadow-sm">
                <p className="mb-2.5 text-center text-[10.5px] font-black uppercase tracking-[0.12em] text-muted-foreground">
                  How the floating bubble works
                </p>
                <div className="space-y-2">
                  <div className="flex items-center gap-3 rounded-2xl bg-[#FFF7F3] px-3 py-2">
                    <span className="grid size-8 shrink-0 place-items-center rounded-xl bg-primary text-xs font-black text-white">1×</span>
                    <div className="min-w-0">
                      <p className="text-xs font-black text-foreground">Single Tap → 3 Instant Replies</p>
                      <p className="text-[11px] font-semibold text-muted-foreground">Reads the chat &amp; inserts with 1 tap</p>
                    </div>
                  </div>
                  <div className="flex items-center gap-3 rounded-2xl bg-[#FFF9E6] px-3 py-2">
                    <span className="grid size-8 shrink-0 place-items-center rounded-xl bg-[#19171F] text-xs font-black text-white">2×</span>
                    <div className="min-w-0">
                      <p className="text-xs font-black text-foreground">Double Tap → AI Assistant</p>
                      <p className="text-[11px] font-semibold text-muted-foreground">Analyze screen, summarize, scroll &amp; act</p>
                    </div>
                  </div>
                  <div className="flex items-center gap-3 rounded-2xl bg-muted/70 px-3 py-2">
                    <span className="grid size-8 shrink-0 place-items-center rounded-xl bg-white text-primary shadow-2xs">
                      <Mic className="size-4" />
                    </span>
                    <div className="min-w-0">
                      <p className="text-xs font-black text-foreground">Say &ldquo;Hey Riff&rdquo; → Hands-Free</p>
                      <p className="text-[11px] font-semibold text-muted-foreground">Open apps, ask anything, control screens</p>
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <div className="mt-4 text-center">
              <h1 className="text-[26px] font-black leading-[1.12] tracking-tight text-foreground">
                One floating buddy across every app
              </h1>
              <p className="mx-auto mt-1.5 max-w-[300px] text-[13.5px] font-semibold leading-snug text-muted-foreground">
                No screenshots. No app-switching. Riff floats quietly until you need it.
              </p>
            </div>
          </div>
        )}

        {/* SLIDE 3: Multi-Select Goals */}
        {step === 3 && (
          <div key="s3" className="anim-pop">
            <h1 className="text-[28px] font-black leading-[1.1] tracking-tight">What are your goals?</h1>
            <p className="mt-1.5 text-sm font-semibold text-muted-foreground">
              Select all that apply so Riff tunes its tone for you.
            </p>
            <div className="mt-5 space-y-2.5">
              {GOALS.map(({ id, label, Icon }) => {
                const on = selectedGoals.includes(id);
                return (
                  <button
                    key={id}
                    type="button"
                    onClick={() => toggleGoal(id)}
                    className={`press flex w-full items-center gap-3.5 rounded-[20px] border-2 px-4 py-3.5 text-left transition-all ${
                      on
                        ? "border-primary bg-[#FFF6F2] shadow-xs"
                        : "border-border/70 bg-card hover:border-border"
                    }`}
                  >
                    <span
                      className={`grid size-10 shrink-0 place-items-center rounded-xl ${
                        on ? "bg-primary text-white" : "bg-muted text-foreground"
                      }`}
                    >
                      <Icon className="size-5" />
                    </span>
                    <span className="flex-1 text-[14.5px] font-extrabold leading-snug text-foreground">{label}</span>
                    <span
                      className={`grid size-6 shrink-0 place-items-center rounded-full border-2 transition-colors ${
                        on ? "border-primary bg-primary text-white" : "border-border bg-background"
                      }`}
                    >
                      {on && <Check className="size-3.5" strokeWidth={3} />}
                    </span>
                  </button>
                );
              })}
            </div>
          </div>
        )}

        {/* SLIDE 4: Discovery Source */}
        {step === 4 && (
          <div key="s4" className="anim-pop">
            <h1 className="text-[28px] font-black leading-[1.1] tracking-tight">How did you find Riffli?</h1>
            <p className="mt-1.5 text-sm font-semibold text-muted-foreground">
              Quick tap—helps us build what people love most.
            </p>
            <div className="mt-5 space-y-2">
              {SOURCES.map(({ id, label, Icon }) => {
                const on = discovery === label;
                return (
                  <button
                    key={id}
                    type="button"
                    onClick={() => {
                      haptic();
                      setDiscovery(label);
                      if (advanceTimer.current) clearTimeout(advanceTimer.current);
                      advanceTimer.current = setTimeout(() => setStep((s) => (s === 4 ? 5 : s)), 180);
                    }}
                    className={`press flex w-full items-center gap-3.5 rounded-[18px] border-2 px-4 py-3.5 text-left transition-all ${
                      on ? "border-primary bg-[#FFF6F2]" : "border-border/70 bg-card"
                    }`}
                  >
                    <span className={`grid size-9 shrink-0 place-items-center rounded-xl ${on ? "bg-primary text-white" : "bg-muted text-foreground"}`}>
                      <Icon className="size-4.5" />
                    </span>
                    <span className="flex-1 text-[15px] font-extrabold text-foreground">{label}</span>
                    {on && <Check className="size-5 text-primary" strokeWidth={3} />}
                  </button>
                );
              })}
            </div>
          </div>
        )}

        {/* SLIDE 5: Language, Vibe & Emojis */}
        {step === 5 && (
          <div key="s5" className="anim-pop">
            <h1 className="text-[28px] font-black leading-[1.1] tracking-tight">Set your default vibe</h1>
            <p className="mt-1.5 text-sm font-semibold text-muted-foreground">
              You can switch these anytime from Apps &amp; Style.
            </p>

            <div className="mt-5 space-y-5">
              <div>
                <p className="mb-2 text-xs font-black uppercase tracking-wider text-muted-foreground">Reply Language</p>
                <div className="flex flex-wrap gap-2">
                  {LANGS.map((l) => (
                    <button
                      key={l}
                      type="button"
                      onClick={() => { haptic(); setLang(l); }}
                      className={`press rounded-full border-2 px-4 py-2 text-sm font-extrabold transition-all ${
                        lang === l
                          ? "border-primary bg-primary text-white shadow-xs"
                          : "border-border/70 bg-card text-foreground"
                      }`}
                    >
                      {l}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <p className="mb-2 text-xs font-black uppercase tracking-wider text-muted-foreground">Personality Tone</p>
                <div className="flex flex-wrap gap-2">
                  {STYLES.map((st) => (
                    <button
                      key={st}
                      type="button"
                      onClick={() => { haptic(); setStyle(st); }}
                      className={`press rounded-full border-2 px-4 py-2 text-sm font-extrabold transition-all ${
                        style === st
                          ? "border-[#19171F] bg-[#19171F] text-white shadow-xs"
                          : "border-border/70 bg-card text-foreground"
                      }`}
                    >
                      {st}
                    </button>
                  ))}
                </div>
              </div>

              <div>
                <p className="mb-2 text-xs font-black uppercase tracking-wider text-muted-foreground">Emoji Style</p>
                <div className="grid grid-cols-3 gap-2">
                  {EMOJIS.map((em) => (
                    <button
                      key={em}
                      type="button"
                      onClick={() => { haptic(); setEmoji(em); }}
                      className={`press rounded-2xl border-2 px-2 py-3 text-center text-xs font-extrabold transition-all ${
                        emoji === em
                          ? "border-primary bg-[#FFF6F2] text-primary"
                          : "border-border/70 bg-card text-foreground"
                      }`}
                    >
                      {em}
                    </button>
                  ))}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* SLIDE 6: Interactive Style Calibration (Dating First) */}
        {step === 6 && (
          <div key="s6" className="anim-pop">
            <div className="flex items-start justify-between gap-2">
              <div>
                <h1 className="text-[26px] font-black leading-[1.1] tracking-tight">Which reply sounds like you?</h1>
                <p className="mt-1 text-sm font-semibold text-muted-foreground">
                  Pick 2 quick replies to calibrate your voice.
                </p>
              </div>
              <span className="shrink-0 rounded-full bg-[#FFF2B2] px-3 py-1 text-xs font-black text-[#6D4C00]">
                {Math.min(pickedCount, CALIBRATION_TARGET)}/{CALIBRATION_TARGET}
              </span>
            </div>

            <div className="mt-4 rounded-[20px] bg-muted/80 p-4">
              <span className="text-[10px] font-black uppercase tracking-wider text-primary">
                {SAMPLE[sample]?.tag}
              </span>
              <p className="mt-1 text-[15px] font-extrabold leading-snug text-foreground">
                {SAMPLE[sample]?.prompt}
              </p>
            </div>

            <div className="mt-3.5 space-y-2.5">
              {SAMPLE[sample]?.replies.map((r, idx) => {
                const picked = currentChoice === idx;
                return (
                  <button
                    key={r.tone}
                    type="button"
                    onClick={() => chooseSampleReply(idx)}
                    className={`press flex w-full items-start gap-3 rounded-[20px] border-2 p-4 text-left transition-all ${
                      picked
                        ? "border-primary bg-[#FFF6F2] shadow-xs"
                        : "border-border/70 bg-card"
                    }`}
                  >
                    <div className="min-w-0 flex-1">
                      <p className="text-[10.5px] font-black uppercase tracking-wider text-primary">{r.tone}</p>
                      <p className="mt-1 text-[14.5px] font-bold leading-snug text-foreground">{r.text}</p>
                    </div>
                    <span
                      className={`mt-1 grid size-6 shrink-0 place-items-center rounded-full border-2 ${
                        picked ? "border-primary bg-primary text-white" : "border-border"
                      }`}
                    >
                      {picked && <Check className="size-3.5" strokeWidth={3} />}
                    </span>
                  </button>
                );
              })}
            </div>

            <button
              type="button"
              onClick={() => { haptic(); setSample((s) => (s + 1) % SAMPLE.length); }}
              className="mx-auto mt-4 block text-xs font-extrabold text-muted-foreground underline underline-offset-4 hover:text-foreground"
            >
              Try another scenario
            </button>
          </div>
        )}

        {/* SLIDE 7: All Set Celebration */}
        {step === 7 && (
          <div key="s7" className="anim-pop flex h-full flex-col items-center justify-center text-center">
            <div className="relative">
              <div className="absolute -inset-4 rounded-full bg-primary/10 blur-xl" />
              <Riff size={120} mood="success" />
            </div>

            <h1 className="mt-4 text-[30px] font-black leading-[1.1] tracking-tight">You&apos;re all set!</h1>
            <p className="mt-2 max-w-[300px] text-sm font-semibold leading-relaxed text-muted-foreground">
              Riff is tuned to your <b className="text-foreground">{style}</b> style in <b className="text-foreground">{lang}</b>. Turn on the floating bubble next and try it live.
            </p>

            {/* Selected Goals Chips */}
            <div className="mt-4 flex flex-wrap justify-center gap-1.5">
              {GOALS.filter((g) => selectedGoals.includes(g.id)).slice(0, 3).map((g) => (
                <span
                  key={g.id}
                  className="rounded-full border border-primary/25 bg-[#FFF6F2] px-3 py-1 text-[11.5px] font-extrabold text-primary"
                >
                  ✓ {g.focus}
                </span>
              ))}
            </div>

            {/* Quick Cheat Sheet */}
            <div className="mt-5 w-full rounded-[22px] border border-border/70 bg-card p-4 text-left shadow-xs">
              <p className="text-[10.5px] font-black uppercase tracking-[0.12em] text-muted-foreground">Quick start</p>
              <ul className="mt-2.5 space-y-2 text-[13px] font-bold text-foreground">
                <li className="flex items-center gap-2.5">
                  <MessageCircle className="size-4 shrink-0 text-primary" />
                  <span>Tap Riff once in any chat for 3 tailored replies</span>
                </li>
                <li className="flex items-center gap-2.5">
                  <Sparkles className="size-4 shrink-0 text-primary" />
                  <span>Double-tap for AI Assistant &amp; screen actions</span>
                </li>
                <li className="flex items-center gap-2.5">
                  <Mic className="size-4 shrink-0 text-primary" />
                  <span>Say &ldquo;Hey Riff&rdquo; anytime for hands-free help</span>
                </li>
              </ul>
            </div>
          </div>
        )}
      </div>

      {/* Bottom Action Bar */}
      <div className="shrink-0 px-5 pb-[max(env(safe-area-inset-bottom),1.15rem)] pt-2">
        {isShowcase && (
          <div className="mb-3.5 flex justify-center gap-1.5">
            {[0, 1, 2].map((i) => (
              <span
                key={i}
                className={`h-1.5 rounded-full transition-all duration-200 ${
                  step === i ? "w-6 bg-primary" : "w-1.5 bg-border"
                }`}
              />
            ))}
          </div>
        )}

        <Button
          variant="ghost"
          disabled={saving || !canContinue}
          onClick={next}
          className="btn-3d flex h-14 w-full items-center justify-center gap-2 rounded-full text-[16px] font-black disabled:opacity-45"
        >
          {saving ? (
            "Saving your style…"
          ) : step === 6 && !calibrationDone ? (
            `Pick ${CALIBRATION_TARGET - pickedCount} more to continue`
          ) : step === TOTAL_STEPS - 1 ? (
            <>
              Let&apos;s Go
              <ArrowRight className="size-5" />
            </>
          ) : (
            "Continue"
          )}
        </Button>
      </div>
    </main>
  );
}
