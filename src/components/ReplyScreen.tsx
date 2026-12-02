import { Button } from "@/components/ui/button";
import { useEffect, useRef, useState } from "react";
import { PlatformPicker } from "./PlatformPicker";
import { SheetPicker } from "./SheetPicker";
import { FloatingCard } from "./FloatingCard";
import { Riff as RiffNative, isAndroidApp } from "@/lib/native";
import { Link } from "@tanstack/react-router";
import { useMutation } from "@tanstack/react-query";
import { useServerFn } from "@tanstack/react-start";
import { Drawer } from "vaul";
import { toast } from "sonner";
import { ClipboardPaste, ImagePlus, SlidersHorizontal, Copy, Pencil, Bookmark, RefreshCw, X, Crown, Lightbulb, WifiOff } from "lucide-react";
import { Riff, type Mood } from "./Riff";
import { Chip, haptic } from "./Shell";
import { getReplies } from "@/lib/reply.functions";
import type { ReplyResult } from "@/lib/reply.server";
import { TONES, LANGUAGES, GOALS, TWEAKS } from "@/lib/catalog";
import { useStore, setState, isPro, remaining, consumeGeneration } from "@/lib/store";
import { offlineReplies } from "@/lib/offline";

const PLACEHOLDERS: Record<string, string> = {
  English: 'e.g. "What\'s the plan for tonight? 😄"',
  "Roman Hinglish": 'e.g. "Aaj ka kya plan hai? 😄"',
  Hindi: 'e.g. "आज का क्या प्लान है? 😄"',
  Gujarati: 'e.g. "આજનો શું પ્લાન છે? 😄"',
  Auto: 'e.g. "What\'s the plan for tonight? 😄"',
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
  return c.toDataURL("image/jpeg", 0.82);
}

export function ReplyScreen() {
  const s = useStore();
  const pro = isPro(s);
  const left = remaining(s);
  const [text, setText] = useState("");
  const [image, setImage] = useState<string>();
  const [goal, setGoal] = useState("Reply to a message");
  const [result, setResult] = useState<ReplyResult & { offline?: boolean }>();
  const [editing, setEditing] = useState<number | null>(null);
  const [mood, setMood] = useState<Mood>("happy");
  const [showMeaning, setShowMeaning] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const profile = s.profiles[s.platform];
  const fn = useServerFn(getReplies);
  useEffect(() => {
    if (isAndroidApp()) RiffNative.takeSharedText().then((r) => r.text && setText(r.text)).catch(() => {});
  }, []);

  const m = useMutation({
    mutationFn: (tweak?: string) =>
      fn({
        data: {
          text, image, platform: s.platform, goal,
          tone: profile?.tone ?? s.style,
          language: profile?.language ?? s.language,
          length: profile?.length ?? s.length,
          emoji: profile?.emoji ?? s.emoji,
          formality: s.formality, playfulness: s.playfulness, directness: s.directness,
          custom: [s.custom, tweak && `Make all replies: ${tweak}. Previous replies: ${result?.suggestions.map((x) => x.text).join(" | ")}`].filter(Boolean).join("\n") || undefined,
        },
      }),
    onMutate: () => { setMood("thinking"); setEditing(null); },
    onSuccess: (r) => {
      if (r.error) {
        setMood("curious");
        toast.error(r.error);
        setResult({ ...offlineReplies(text, goal), offline: true });
        return;
      }
      consumeGeneration();
      setResult(r);
      setMood("success");
      haptic(20);
    },
    onError: (e) => {
      setMood("curious");
      toast.error(e instanceof Error ? e.message : "Something went wrong");
      if (!navigator.onLine) setResult({ ...offlineReplies(text, goal), offline: true });
    },
  });

  const run = (tweak?: string) => {
    if (!text.trim() && !image) { toast("Paste a message or add a screenshot first"); return; }
    if (left <= 0) { toast("You've used your free replies", { action: { label: "Go Pro", onClick: () => (location.href = "/pro") } }); return; }
    haptic();
    m.mutate(tweak);
  };

  const paste = async () => {
    try { setText(await navigator.clipboard.readText()); haptic(); } catch { toast("Allow clipboard access, or long-press to paste"); }
  };
  const copy = async (t: string) => {
    await navigator.clipboard.writeText(t);
    haptic(25); setMood("wink");
    toast.success("Copied! Make it yours.");
  };
  const save = (t: string, label: string) => {
    setState((st) => ({ saved: [{ id: crypto.randomUUID(), text: t, label, at: Date.now() }, ...st.saved] }));
    toast.success("Saved");
  };
  const updateSuggestion = (i: number, t: string) =>
    setResult((r) => r && { ...r, suggestions: r.suggestions.map((x, j) => (j === i ? { ...x, text: t } : x)) });

  return (
    <div className="space-y-5">
      <header className="flex items-center justify-between">
        <span className="font-display text-2xl font-bold">riffli</span>
        <Link to="/pro" className="press flex items-center gap-1.5 rounded-full bg-secondary px-3 py-1.5 text-xs font-extrabold text-secondary-foreground">
          <Crown className="size-3.5" /> {pro ? `Pro · ${left} left` : `${left} free left`}
        </Link>
      </header>

      <div className="flex items-center gap-3">
        <Riff mood={m.isPending ? "thinking" : mood} size={76} key={mood} />
        <div>
          <h1 className="text-[26px] font-bold leading-tight">{m.isPending ? "Thinking…" : "A reply that feels like you."}</h1>
          <p className="text-sm font-semibold text-muted-foreground">What did they say?</p>
        </div>
      </div>

      <div className="composer-surface rounded-[20px] p-4">
        <div className="mb-2 flex items-center gap-2">
          <PlatformPicker />
          {profile && <span className="text-xs font-bold text-muted-foreground">{profile.tone}</span>}
        </div>
        <textarea
          value={text}
          onChange={(e) => setText(e.target.value)}
          aria-label="Message to reply to"
          rows={4}
          placeholder={PLACEHOLDERS[s.language] ?? PLACEHOLDERS["English"]}
          className="w-full resize-none bg-transparent text-[16px] font-medium leading-relaxed outline-hidden placeholder:text-muted-foreground/60"
        />
        {image && (
          <div className="relative mb-2 inline-block">
            <img src={image} alt="Chat screenshot" className="h-24 rounded-2xl border border-border object-cover" />
            <Button variant="ghost" onClick={() => setImage(undefined)} aria-label="Remove screenshot" className="absolute -right-2 -top-2 grid size-6 place-items-center rounded-full bg-foreground text-background"><X className="size-3.5" /></Button>
          </div>
        )}
        <div className="flex flex-wrap gap-2">
          <Button variant="ghost" onClick={paste} className="press flex items-center gap-1.5 rounded-full bg-muted px-3 py-2 text-sm font-bold"><ClipboardPaste className="size-4" />Paste</Button>
          <Button variant="ghost" onClick={() => fileRef.current?.click()} className="press flex items-center gap-1.5 rounded-full bg-muted px-3 py-2 text-sm font-bold"><ImagePlus className="size-4" />Screenshot</Button>
          <input ref={fileRef} type="file" accept="image/*" hidden onChange={async (e) => { const f = e.target.files?.[0]; if (f) setImage(await shrink(f)); e.target.value = ""; }} />
          <AdvancedSheet />
        </div>
      </div>

      <div className="flex items-center justify-between gap-3">
        <span className="section-label mb-0">I want to</span>
        <SheetPicker
          title="What do you want to do?"
          description="Pick your reply goal"
          ariaLabel="Reply goal"
          value={goal}
          options={GOALS}
          onChange={setGoal}
          triggerClassName="max-w-[72%]"
        />
      </div>
      <div className="-mx-5 flex gap-2 overflow-x-auto px-5 pb-1 [scrollbar-width:none]">
        {TONES.slice(0, pro ? TONES.length : 5).map((t) => <Chip key={t} active={s.style === t} onClick={() => setState({ style: t })}>{t}</Chip>)}
        {!pro && <Link to="/pro" className="shrink-0"><Chip>+8 Pro tones</Chip></Link>}
      </div>

      <Button variant="ghost" onClick={() => run()} disabled={m.isPending} className="btn-3d flex h-14 w-full items-center justify-center gap-2 rounded-2xl text-base font-bold">
        {m.isPending ? <span className="flex gap-1">{[0, 1, 2].map((i) => <span key={i} className="size-2.5 rounded-full bg-foreground" style={{ animation: `dot 1s ${i * 0.15}s infinite` }} />)}</span> : "Find my reply"}
      </Button>

      {!result && <FloatingCard />}

      {result && result.suggestions.length > 0 && (
        <section className="space-y-3 pt-1">
          <div className="flex items-center justify-between">
            <h2 className="text-lg font-black">Your replies</h2>
            {result.offline ? (
              <span className="flex items-center gap-1 text-xs font-bold text-muted-foreground"><WifiOff className="size-3.5" />Offline quick replies (not AI)</span>
            ) : (
              <span className="text-xs font-bold text-muted-foreground">{result.language} · {result.script}</span>
            )}
          </div>
          {result.suggestions.map((r, i) => (
            <article key={i + r.text} style={{ animationDelay: `${i * 90}ms` }} className="anim-pop card-soft rounded-[18px] p-4">
              <span className={`inline-block rounded-full px-2.5 py-0.5 text-xs font-extrabold ${["bg-butter", "bg-secondary", "bg-accent"][i % 3]}`}>{r.label}</span>
              {editing === i ? (
                <textarea autoFocus value={r.text} onChange={(e) => updateSuggestion(i, e.target.value)} onBlur={() => setEditing(null)} rows={3} className="mt-2 w-full resize-none rounded-2xl bg-muted p-3 text-[17px] font-semibold outline-hidden" />
              ) : (
                <p className="mt-2 text-[17px] font-semibold leading-relaxed">{r.text}</p>
              )}
              <div className="mt-3 flex items-center gap-1.5">
                <Button variant="ghost" onClick={() => copy(r.text)} className="press flex items-center gap-1.5 rounded-full bg-foreground px-4 py-2 text-sm font-extrabold text-background"><Copy className="size-4" />Copy</Button>
                <IconBtn label="Edit" onClick={() => setEditing(i)}><Pencil className="size-4" /></IconBtn>
                <IconBtn label="Save" onClick={() => save(r.text, r.label)}><Bookmark className="size-4" /></IconBtn>
                {"share" in navigator && <IconBtn label="Share" onClick={() => navigator.share({ text: r.text }).catch(() => {})}><span className="text-xs font-black">↗</span></IconBtn>}
              </div>
            </article>
          ))}
          {!result.offline && (
            <>
              <div className="-mx-5 flex gap-2 overflow-x-auto px-5 pb-1 [scrollbar-width:none]">
                <Chip onClick={() => run()}><span className="flex items-center gap-1"><RefreshCw className="size-3.5" />Regenerate</span></Chip>
                {TWEAKS.map((t) => <Chip key={t} onClick={() => run(t)}>{t}</Chip>)}
              </div>
              {result.meaning && (
                <Button variant="ghost" onClick={() => setShowMeaning((v) => !v)} className="card-soft w-full rounded-[18px] p-4 text-left">
                  <span className="flex items-center gap-2 font-extrabold"><Lightbulb className="size-4 text-warm-foreground" />What could this mean?</span>
                  {showMeaning && <p className="anim-pop mt-2 font-semibold text-muted-foreground">{result.meaning}</p>}
                </Button>
              )}
            </>
          )}
        </section>
      )}
    </div>
  );
}

function IconBtn({ label, onClick, children }: { label: string; onClick: () => void; children: React.ReactNode }) {
  return <Button variant="ghost" aria-label={label} onClick={onClick} className="press grid size-9 place-items-center rounded-full bg-muted">{children}</Button>;
}

function AdvancedSheet() {
  const s = useStore();
  const pro = isPro(s);
  return (
    <Drawer.Root>
      <Drawer.Trigger className="press ml-auto flex items-center gap-1.5 rounded-full bg-secondary px-3 py-2 text-sm font-bold text-secondary-foreground"><SlidersHorizontal className="size-4" /><span className="sr-only">Style</span></Drawer.Trigger>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" />
        <Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto flex max-h-[88dvh] max-w-md flex-col rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3">
          <div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" />
          <Drawer.Title className="text-2xl font-black">Make it sound like me</Drawer.Title>
          <Drawer.Description className="mt-1 text-sm text-muted-foreground">Your personal writing preferences</Drawer.Description>
          <div className="min-h-0 flex-1 overflow-y-auto pb-3">
          {!pro && <p className="mt-1 text-sm font-bold text-warm-foreground">Sliders & language lock are Pro — <Link to="/pro" className="underline">unlock</Link></p>}
          <Field label="Language">
            <SheetPicker
              title="Reply language"
              description="Auto-match replies in the same language & script"
              value={s.language}
              options={LANGUAGES.map((l) => ({ value: l, label: l === "Auto" ? "Auto-match conversation" : l }))}
              onChange={(v) => setState({ language: v })}
              triggerClassName="w-full h-12"
            />
          </Field>
          <Field label="Length"><Seg options={["Short", "Medium", "Detailed"]} value={s.length} onChange={(v) => setState({ length: v })} /></Field>
          <Field label="Emoji"><Seg options={["None", "Minimal", "Match conversation"]} value={s.emoji} onChange={(v) => setState({ emoji: v })} /></Field>
          {(["formality", "playfulness", "directness"] as const).map((k) => (
            <Field key={k} label={`${k.charAt(0).toUpperCase() + k.slice(1)} · ${s[k]}/5`}>
              <input type="range" min={1} max={5} disabled={!pro} value={s[k]} onChange={(e) => setState({ [k]: Number(e.target.value) })} className="w-full accent-[var(--peach)]" />
            </Field>
          ))}
          <Field label="My texting style (optional)">
            <textarea value={s.custom} disabled={!pro} onChange={(e) => setState({ custom: e.target.value.slice(0, 400) })} rows={3} placeholder="e.g. lowercase, short, I say 'haha' a lot, no 'dear'" className="w-full rounded-2xl border border-border bg-card p-3 font-semibold outline-hidden" />
          </Field>
          </div>
          <Drawer.Close asChild><Button variant="tactile" className="mt-3 h-12 shrink-0">Done</Button></Drawer.Close>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
function Field({ label, children }: { label: string; children: React.ReactNode }) {
  return <div className="mt-5"><p className="mb-2 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">{label}</p>{children}</div>;
}
function Seg({ options, value, onChange }: { options: string[]; value: string; onChange: (v: string) => void }) {
  return (
    <div className="flex rounded-full bg-muted p-1">
      {options.map((o) => <Button variant="ghost" key={o} onClick={() => onChange(o)} className={`flex-1 rounded-full py-2 text-sm font-bold transition-all ${value === o ? "bg-card shadow-sm" : "text-muted-foreground"}`}>{o}</Button>)}
    </div>
  );
}
