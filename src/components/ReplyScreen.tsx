import { usePhoneStatus } from "@/lib/use-phone-status";
import { copyText, readClipboard } from "@/lib/clipboard";
import { Button } from "@/components/ui/button";
import { useEffect, useRef, useState } from "react";
import { supabase } from "@/integrations/supabase/client";
import { PlatformPicker } from "./PlatformPicker";
import { SheetPicker } from "./SheetPicker";
import { Riff as RiffNative, isAndroidApp } from "@/lib/native";
import { Link } from "@tanstack/react-router";
import { useMutation } from "@tanstack/react-query";

import { Drawer } from "vaul";
import { toast } from "sonner";
import {
  ClipboardPaste,
  ImagePlus,
  SlidersHorizontal,
  Copy,
  Pencil,
  Bookmark,
  RefreshCw,
  X,
  Coins,
  Lightbulb,
  WifiOff,
  Send,
  Brain,
} from "lucide-react";
import { Riff, type Mood } from "./Riff";
import { Chip, haptic } from "./Shell";

import type { ReplyResult } from "@/lib/reply.server";
import { TONES, LANGUAGES, GOALS, TWEAKS, toneLabel } from "@/lib/catalog";
import { useStore, setState } from "@/lib/store";
import {
  saveCloudReply,
  savePersonalisation,
  useAccount,
  useNativeCreditAlert,
  useRefreshAccount,
} from "@/lib/account";
import { generationReference } from "@/lib/credits";

const PLACEHOLDERS: Record<string, string> = {
  English: 'Paste a chat, article or question… e.g. "What\'s the plan for tonight?"',
  "Roman Hinglish": 'Chat, article ya sawaal paste karo… e.g. "Aaj ka kya plan hai?"',
  Hindi: 'चैट, लेख या सवाल यहाँ डालें… जैसे "आज का क्या प्लान है?"',
  Gujarati: 'ચેટ, લેખ કે સવાલ અહીં લખો… જેમ કે "આજનો શું પ્લાન છે?"',
  Auto: "Paste a chat, screenshot text, article or question…",
};

async function shrink(file: File): Promise<string> {
  const img = await createImageBitmap(file);
  const scale = Math.min(1, 1400 / Math.max(img.width, img.height));
  const c = document.createElement("canvas");
  c.width = img.width * scale;
  c.height = img.height * scale;
  const context = c.getContext("2d");
  if (!context) throw new Error("Could not load this image");
  context.drawImage(img, 0, 0, c.width, c.height);
  img.close();
  let src = c.toDataURL("image/jpeg", 0.8);
  if (src.length > 1500000) src = c.toDataURL("image/jpeg", 0.57);
  return src;
}

export function ReplyScreen() {
  const s = useStore();
  const account = useAccount();
  const refreshAccount = useRefreshAccount();
  const left = account.data?.balance ?? 0;
  useNativeCreditAlert(left);
  const [text, setText] = useState("");
  const [image, setImage] = useState<string>();
  const [messageError, showError] = useState("");
  const [goal, setGoal] = useState("Reply to a message");
  const [result, setResult] = useState<ReplyResult & { offline?: boolean }>();
  const [editing, setEditing] = useState<number | null>(null);
  const [mood, setMood] = useState<Mood>("happy");
  const [contactId, setContactId] = useState<string>("");
  const [topUpOpen, setTopUpOpen] = useState(false);
  const [topUpMessage, setTopUpMessage] = useState(
    "You're out of credits. Top up a pack to keep using Reply & Assistant.",
  );
  const phone = usePhoneStatus();
  const setupHint = !phone.native ? "" : phone.error ? "Check permissions" : !phone.status ? ""
    : !phone.status.overlay ? "Allow display over apps" : !phone.status.reader ? "Enable Accessibility"
    : phone.status.bubbleEnabled === false ? "Start Floating Riff"
    : !phone.status.running ? "Resume Floating Riff" : "";
  const fileRef = useRef<HTMLInputElement>(null);
  const profile = s.profiles[s.platform];

  const contact = account.data?.contacts.find((c) => c.id === contactId);
  useEffect(() => {
    if (isAndroidApp())
      RiffNative.takeSharedText()
        .then((r) => r.text && setText(r.text))
        .catch(() => {});
  }, []);

  const m = useMutation({
    mutationFn: async (tweak?: string) => {
      if (!account.session) throw new Error("Sign in again");
      const contactContext = contact
        ? `Contact: ${contact.name}; Role: ${contact.role}; Goal: ${contact.goal || "None"}; Memory: ${contact.notes || "None"}`
        : undefined;
      const session = (await supabase.auth.getSession()).data.session;
      if (!session || session.user.id !== account.session.user.id)
        throw new Error("Sign in again to generate replies.");
      const response = await fetch("/api/reply", {
        method: "POST",
        signal: AbortSignal.timeout(55000),
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer " + session.access_token,
        },
        body: JSON.stringify({
          mode: "reply",
          text: text.trim(),
          images: image ? [image] : undefined,
          platform: s.platform,
          goal,
          tone: s.style !== "Auto" ? s.style : (profile?.tone ?? "Auto"),
          language: profile?.language ?? s.language ?? "Auto",
          replyLength: profile?.length ?? s.length,
          emojiStyle: profile?.emoji ?? s.emoji,
          formality: s.formality,
          playfulness: s.playfulness,
          directness: s.directness,
          contactContext: contactContext?.slice(0, 1200),
          custom:
            [
              s.custom,
              tweak &&
                `Make all answers: ${tweak}. Previous answers to avoid repeating: ${result?.suggestions.map((x) => x.text).join(" | ")}`,
            ]
              .filter(Boolean)
              .join("\n")
              .slice(0, 1000) || undefined,
          reference: generationReference(account.session.user.id, () => crypto.randomUUID()),
        }),
      });
      const payload = (await response.json().catch(() => null)) as ReplyResult | null;
      if (!payload || (!response.ok && !payload.error))
        throw new Error("Riffli couldn't connect. Check your internet and retry.");
      if (response.ok && payload.suggestions?.length !== 3)
        throw new Error("No complete reply set returned. Refresh and try again.");
      return payload;
    },
    onMutate: () => {
      showError("");
      setResult(undefined);
      setMood("thinking");
      setEditing(null);
    },
    onSuccess: (r) => {
      if (r.error) {
        setMood("curious");
        refreshAccount();
        if (r.errorCode === "NO_CREDITS") {
          setResult(undefined);
          setTopUpMessage(
            r.error || "Not enough credits for this task. Top up a pack to continue.",
          );
          setTopUpOpen(true);
        } else {
          showError(r.error);
          setResult(undefined);
        }
        return;
      }
      setResult(r);
      requestAnimationFrame(() =>
        requestAnimationFrame(() => {
          document.getElementById("riffli-replies")?.scrollIntoView({
            block: "start",
            behavior: window.matchMedia("(prefers-reduced-motion: reduce)").matches
              ? "instant"
              : "smooth",
          });
        }),
      );
      setMood("success");
      haptic(20);
      refreshAccount();
      if (r.creditsRemaining === 3)
        toast("3 credits left", {
          action: { label: "Top up", onClick: () => (location.href = "/pro") },
        });
    },
    onError: (e) => {
      setMood("curious");
      showError(
        e instanceof Error
          ? e.message
          : "Connection interrupted. Check your balance before retrying.",
      );
      refreshAccount();
      setResult(undefined);
    },
  });
  const run = (tweak?: string) => {
    if (!account.session) {
      toast.error("Sign in with Google first");
      return;
    }
    if (text.length > 6000) {
      toast("Shorten the text to 6,000 characters.");
      return;
    }
    if (!text.trim() && !image) {
      toast("Paste text or add a screenshot first");
      return;
    }
    if (left <= 0) {
      setTopUpMessage("You're out of credits. Top up a pack to keep using Reply & Assistant.");
      setTopUpOpen(true);
      return;
    }
    if (!m.isPending) {
      haptic();
      m.mutate(tweak);
    }
  };
  const paste = async () => {
    try {
      const value = await readClipboard();
      if (!value.trim()) {
        toast("Copy a message first");
        return;
      }
      setText(value);
      haptic();
    } catch {
      document.querySelector<HTMLTextAreaElement>(".reply-home textarea")?.focus();
      toast("Hold the text box and choose Paste");
    }
  };
  const copy = async (t: string) => {
    try {
      await copyText(t);
    } catch {
      toast.error("Couldn’t copy. Hold the reply to select it.");
      return;
    }
    haptic(25);
    setMood("wink");
    toast.success("Copied! Make it yours.");
  };
  const save = async (t: string, label: string) => {
    try {
      await saveCloudReply(t, label);
      refreshAccount();
      toast.success("Saved privately to your account");
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not save");
    }
  };
  const updateSuggestion = (i: number, t: string) =>
    setResult(
      (r) =>
        r && { ...r, suggestions: r.suggestions.map((x, j) => (j === i ? { ...x, text: t } : x)) },
    );

  return (
    <div className="reply-home">
      <header className="flex items-center justify-between">
        <span className="font-display text-2xl font-bold">riffli</span>
        <Link
          to="/pro"
          className="press flex items-center gap-1.5 rounded-full bg-butter px-3 py-1.5 text-xs font-extrabold text-warm-foreground"
        >
          <Coins className="size-3.5" />
          {left} credits
        </Link>
      </header>
      <div className="flex items-center gap-3">
        <Riff mood={m.isPending ? "thinking" : mood} size={70} />
        <div>
          <h1 className="text-[25px] font-bold leading-tight">
            {m.isPending ? "Writing your replies…" : "What did they say?"}
          </h1>
          <p className="text-sm font-semibold text-muted-foreground">
            {setupHint ? (
              <Link to="/setup" className="inline-flex items-center gap-1 font-bold text-[#a93d1d] underline decoration-[#eeb68a] underline-offset-4">
                {setupHint} →
              </Link>
            ) : "Three replies that match the conversation."}
          </p>
        </div>
      </div>
      <div className="reply-composer composer-surface rounded-[22px] p-4">
        <div className="mb-2 flex items-center gap-2">
          <PlatformPicker />
          {text && (
            <button
              aria-label="Clear message"
              type="button"
              className="reply-clear ml-auto"
              onClick={() => setText("")}
            >
              <X size={16} />
            </button>
          )}
          {profile?.tone && profile.tone !== "Auto" && s.style === "Auto" && (
            <span className="text-xs font-bold text-muted-foreground">{profile.tone}</span>
          )}
        </div>
        <textarea
          value={text}
          onChange={(e) => setText(e.target.value)}
          aria-label="Message to reply to"
          rows={4}
          maxLength={6000}
          placeholder={PLACEHOLDERS[s.language] ?? PLACEHOLDERS["Auto"]}
          className="w-full resize-none bg-transparent text-[16px] font-medium leading-relaxed outline-hidden placeholder:text-muted-foreground/60"
        />
        {image && (
          <div className="relative mb-2 inline-block">
            <img
              src={image}
              alt="Uploaded screen"
              className="h-24 rounded-2xl border border-border object-cover"
            />
            <Button
              variant="ghost"
              onClick={() => setImage(undefined)}
              aria-label="Remove screenshot"
              className="absolute -right-2 -top-2 grid size-6 place-items-center rounded-full border border-border bg-card text-foreground shadow-sm"
            >
              <X className="size-3.5" />
            </Button>
          </div>
        )}
        <div className="reply-tools flex gap-2">
          <Button
            variant="ghost"
            onClick={paste}
            className="press flex items-center gap-1.5 rounded-full bg-muted px-3 py-2 text-sm font-bold"
          >
            <ClipboardPaste className="size-4" />
            Paste
          </Button>
          <Button
            variant="ghost"
            onClick={() => fileRef.current?.click()}
            className="press flex items-center gap-1.5 rounded-full bg-muted px-3 py-2 text-sm font-bold"
          >
            <ImagePlus className="size-4" />
            Screenshot
          </Button>
          <input
            ref={fileRef}
            type="file"
            accept="image/*"
            hidden
            onChange={async (e) => {
              const f = e.target.files?.[0];
              if (f) {
                try {
                  const photo = await shrink(f);
                  if (photo.length > 1500000) throw new Error();
                  setImage(photo);
                } catch {
                  toast.error("Choose a smaller, readable image.");
                }
              }
              e.target.value = "";
            }}
          />
          <AdvancedSheet />
        </div>
      </div>
      <>
        <div className="reply-goal flex items-center justify-between gap-3">
          <span className="section-label mb-0">I want Riff to</span>
          <SheetPicker
            title="Choose a smart action"
            description="No prompt writing needed"
            ariaLabel="Smart action"
            value={goal}
            options={GOALS}
            onChange={setGoal}
            triggerClassName="max-w-[72%]"
          />
        </div>
        {account.data && account.data.contacts.length > 0 && (
          <div className="flex min-w-0 items-center gap-2">
            <span className="shrink-0 text-xs font-extrabold text-muted-foreground">MEMORY</span>
            <SheetPicker
              title="Who is this about?"
              description="Use their role, goal and saved context"
              value={contactId}
              options={[
                { value: "", label: "No contact memory" },
                ...account.data.contacts.map((c) => ({
                  value: c.id,
                  label: `${c.name} · ${c.role}`,
                })),
              ]}
              onChange={setContactId}
              triggerClassName="min-w-0 flex-1 overflow-hidden"
            />
          </div>
        )}
        <div className="reply-tones -mx-5 flex gap-2 overflow-x-auto px-5 pb-1 [scrollbar-width:none]">
          {TONES.map((t) => (
            <Chip key={t} active={s.style === t} onClick={() => setState({ style: t })}>
              {toneLabel(t, "Auto-tone")}
            </Chip>
          ))}
        </div>
      </>
      <Button
        variant="ghost"
        onClick={() => run()}
        disabled={m.isPending}
        className="reply-generate btn-3d flex h-14 w-full items-center justify-center gap-2 rounded-2xl text-base font-bold"
      >
        {m.isPending ? (
          <>
            <span className="flex gap-1">
              {[0, 1, 2].map((i) => (
                <span
                  key={i}
                  className="size-2.5 rounded-full bg-primary-foreground"
                  style={{ animation: `dot 1s ${i * 0.15}s infinite` }}
                />
              ))}
            </span>
            <span>Writing three replies…</span>
          </>
        ) : (
          <>
            <Send className="size-4" />
            Generate 3 replies · 1 credit
          </>
        )}
      </Button>
      {messageError && (
        <p role="alert" className="rounded-2xl bg-rose-50 p-4 text-sm font-bold text-rose-900">
          {messageError}
        </p>
      )}
      {result && result.suggestions.length > 0 && (
        <section id="riffli-replies" aria-live="polite" className="scroll-mt-5 space-y-3 pt-1">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-black">
              {goal === "Summarize this screen"
                ? "Your summary"
                : goal === "Guide me"
                  ? "Your next moves"
                  : "Riff's answer"}
            </h2>
            {result.offline ? (
              <span className="flex items-center gap-1 text-xs font-bold text-muted-foreground">
                <WifiOff className="size-3.5" />
                Offline templates
              </span>
            ) : (
              <span className="text-xs font-bold text-muted-foreground">
                {result.language} · {result.script}
              </span>
            )}
          </div>
          {!result.offline && result.detectedTone && (
            <div className="flex items-center gap-2 rounded-2xl bg-accent/60 px-3 py-2 text-xs font-extrabold text-accent-foreground">
              <Brain className="size-4" />
              {result.detectedTone}
              <span>·</span>
              {result.detectedMood}
            </div>
          )}
          {result.generatedImageUrl && (
            <div className="anim-pop overflow-hidden rounded-[20px] border border-border bg-card p-3 shadow-xs">
              <img
                src={result.generatedImageUrl}
                alt={result.imagePrompt || "Generated by Riff"}
                className="w-full rounded-2xl object-cover"
              />
              <a
                href={result.generatedImageUrl}
                download={`riffli-${Date.now()}.png`}
                className="btn-3d mt-3 flex h-11 w-full items-center justify-center rounded-xl text-sm font-extrabold"
              >
                Save Image
              </a>
            </div>
          )}
          {result.suggestions.map((r, i) => (
            <article
              key={i + r.text}
              style={{ animationDelay: `${i * 90}ms` }}
              className="anim-pop card-soft rounded-[18px] p-4"
            >
              <span
                className={`inline-block rounded-full px-2.5 py-0.5 text-xs font-extrabold ${["bg-butter", "bg-secondary", "bg-accent"][i % 3]}`}
              >
                {r.label}
              </span>
              {editing === i ? (
                <textarea
                  autoFocus
                  value={r.text}
                  onChange={(e) => updateSuggestion(i, e.target.value)}
                  onBlur={() => setEditing(null)}
                  rows={3}
                  className="mt-2 w-full resize-none rounded-2xl bg-muted p-3 text-[17px] font-semibold outline-hidden"
                />
              ) : (
                <p className="mt-2 whitespace-pre-wrap text-[17px] font-semibold leading-relaxed">
                  {r.text}
                </p>
              )}
              <div className="mt-3 flex items-center gap-1.5">
                <Button
                  variant="ghost"
                  onClick={() => copy(r.text)}
                  className="press flex items-center gap-1.5 rounded-full bg-primary px-4 py-2 text-sm font-extrabold text-primary-foreground shadow-xs"
                >
                  <Copy className="size-4" />
                  Copy
                </Button>
                <IconBtn label="Edit" onClick={() => setEditing(i)}>
                  <Pencil className="size-4" />
                </IconBtn>
                <IconBtn label="Save" onClick={() => save(r.text, r.label)}>
                  <Bookmark className="size-4" />
                </IconBtn>
                {"share" in navigator && (
                  <IconBtn
                    label="Share"
                    onClick={() => navigator.share({ text: r.text }).catch(() => {})}
                  >
                    <Send className="size-4" />
                  </IconBtn>
                )}
              </div>
            </article>
          ))}
          {!result.offline && (
            <>
              <div className="reply-tones -mx-5 flex gap-2 overflow-x-auto px-5 pb-1 [scrollbar-width:none]">
                <Chip onClick={() => run()}>
                  <span className="flex items-center gap-1">
                    <RefreshCw className="size-3.5" />
                    Regenerate · 1 credit
                  </span>
                </Chip>
                {TWEAKS.slice(0, 5).map((t) => (
                  <Chip key={t} onClick={() => run(t)}>
                    {t}
                  </Chip>
                ))}
              </div>
              {result.nextStep && result.nextStep.trim().length > 0 && (
                <div className="flex items-start gap-2 rounded-2xl border border-[#F3D5C8] bg-[#FFF8F4] px-3.5 py-2.5 text-xs font-semibold leading-relaxed text-foreground/85">
                  <Lightbulb className="mt-0.5 size-3.5 shrink-0 text-[#EE5336]" />
                  <span>
                    <strong className="font-extrabold text-[#D94A27]">Riff Tip: </strong>
                    {result.nextStep}
                  </span>
                </div>
              )}
            </>
          )}
        </section>
      )}
      {topUpOpen && (
        <div
          className="fixed inset-0 z-50 flex items-end justify-center bg-[#231b27]/45 backdrop-blur-[3px] sm:items-center sm:p-5"
          onClick={() => setTopUpOpen(false)}
        >
          <section
            role="dialog"
            aria-modal="true"
            aria-labelledby="wallet-title"
            onClick={(e) => e.stopPropagation()}
            className="relative max-h-[90dvh] w-full max-w-md overflow-y-auto rounded-t-[32px] bg-[#fffaf3] px-6 pb-[max(24px,env(safe-area-inset-bottom))] pt-6 shadow-2xl sm:rounded-[32px]"
          >
            <button
              type="button"
              aria-label="Close"
              className="absolute right-5 top-5 grid size-10 place-items-center rounded-full border bg-white"
              onClick={() => setTopUpOpen(false)}
            >
              <X className="size-4" />
            </button>
            <div className="mb-5 flex items-center gap-3">
              <Riff size={52} mood="curious" />
              <span className="flex items-center gap-1.5 rounded-full bg-[#ffe9cc] px-3 py-1.5 text-sm font-bold text-[#873912]">
                <Coins className="size-4" />
                {left} credits left
              </span>
            </div>
            <h2
              id="wallet-title"
              className="font-display text-[28px] font-black leading-tight tracking-tight"
            >
              Keep the conversation going
            </h2>
            <p className="mt-2 text-sm font-medium leading-relaxed text-[#665e58]">
              {topUpMessage}
            </p>
            <div className="my-5 grid grid-cols-2 gap-3">
              {[
                ["Starter", 150, "Everyday replies"],
                ["Pro", 500, "More room to create"],
              ].map(([name, count, note]) => (
                <div key={name} className="rounded-2xl border border-[#ebdfd1] bg-white p-4">
                  <p className="text-sm font-extrabold text-[#b93b23]">{name}</p>
                  <p className="my-2 text-xs font-semibold">
                    <span className="block text-4xl font-black tracking-tight">{count}</span>credits
                  </p>
                  <p className="text-xs text-[#68584f]">{note}</p>
                </div>
              ))}
            </div>
            <p className="mb-4 text-center text-xs font-semibold text-muted-foreground">
              One-time purchase · No subscription
            </p>
            <Link
              to="/pro"
              className="btn-3d flex h-14 items-center justify-center gap-2 rounded-2xl font-extrabold"
              onClick={() => setTopUpOpen(false)}
            >
              View packs and prices →
            </Link>
            <button
              type="button"
              className="mt-2 h-11 w-full text-sm font-bold"
              onClick={() => setTopUpOpen(false)}
            >
              Maybe later
            </button>
          </section>
        </div>
      )}
    </div>
  );
}

function IconBtn({
  label,
  onClick,
  children,
}: {
  label: string;
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <Button
      variant="ghost"
      aria-label={label}
      onClick={onClick}
      className="press grid size-9 place-items-center rounded-full bg-muted"
    >
      {children}
    </Button>
  );
}
function AdvancedSheet() {
  const s = useStore();
  const refresh = useRefreshAccount();
  return (
    <Drawer.Root>
      <Drawer.Trigger className="press ml-auto flex items-center gap-1.5 rounded-full bg-secondary px-3 py-2 text-sm font-bold text-secondary-foreground">
        <SlidersHorizontal className="size-4" />
        <span className="sr-only">Style</span>
      </Drawer.Trigger>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" />
        <Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto flex max-h-[88dvh] max-w-md flex-col rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3">
          <div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" />
          <Drawer.Title className="text-2xl font-black">Make it sound like me</Drawer.Title>
          <Drawer.Description className="mt-1 text-sm text-muted-foreground">
            Saved privately to your account
          </Drawer.Description>
          <div className="min-h-0 flex-1 overflow-y-auto pb-3">
            <Field label="Language">
              <SheetPicker
                title="Reply language"
                description="Auto-match language and script"
                value={s.language}
                options={LANGUAGES.map((l) => ({
                  value: l,
                  label: l === "Auto" ? "Auto-match conversation" : l,
                }))}
                onChange={(v) => setState({ language: v })}
                triggerClassName="w-full h-12"
              />
            </Field>
            <Field label="Length">
              <Seg
                options={["Short", "Medium", "Detailed"]}
                value={s.length}
                onChange={(v) => setState({ length: v })}
              />
            </Field>
            <Field label="Emoji">
              <Seg
                options={["None", "Minimal", "Match conversation"]}
                value={s.emoji}
                onChange={(v) => setState({ emoji: v })}
              />
            </Field>
            {(["formality", "playfulness", "directness"] as const).map((k) => (
              <Field key={k} label={`${k.charAt(0).toUpperCase() + k.slice(1)} · ${s[k]}/5`}>
                <input
                  type="range"
                  min={1}
                  max={5}
                  value={s[k]}
                  onChange={(e) => setState({ [k]: Number(e.target.value) })}
                  className="w-full accent-[var(--peach)]"
                />
              </Field>
            ))}
            <Field label="My style or custom instruction">
              <textarea
                value={s.custom}
                onChange={(e) => setState({ custom: e.target.value.slice(0, 800) })}
                rows={4}
                placeholder="e.g. lowercase, short Hinglish, never say dear; or ask anything specific here"
                className="w-full rounded-2xl border border-border bg-card p-3 font-semibold outline-hidden"
              />
            </Field>
          </div>
          <Drawer.Close asChild>
            <Button
              variant="tactile"
              className="mt-3 h-12 shrink-0"
              onClick={() =>
                savePersonalisation()
                  .then(refresh)
                  .catch(() => toast.error("Could not sync preferences"))
              }
            >
              Done
            </Button>
          </Drawer.Close>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="mt-5">
      <p className="mb-2 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">
        {label}
      </p>
      {children}
    </div>
  );
}
function Seg({
  options,
  value,
  onChange,
}: {
  options: string[];
  value: string;
  onChange: (v: string) => void;
}) {
  return (
    <div className="flex rounded-full bg-muted p-1">
      {options.map((o) => (
        <Button
          variant="ghost"
          key={o}
          onClick={() => onChange(o)}
          className={`flex-1 rounded-full px-2 py-2 text-sm font-bold ${value === o ? "bg-card shadow-sm" : "text-muted-foreground"}`}
        >
          {o}
        </Button>
      ))}
    </div>
  );
}
