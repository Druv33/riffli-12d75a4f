import { Button } from "@/components/ui/button";
import { useEffect, useRef, useState } from "react";
import { PlatformPicker } from "./PlatformPicker";
import { SheetPicker } from "./SheetPicker";
import { Riff as RiffNative, getSavedGeminiKey, isAndroidApp } from "@/lib/native";
import { Link } from "@tanstack/react-router";
import { useMutation } from "@tanstack/react-query";
import { useServerFn } from "@tanstack/react-start";
import { Drawer } from "vaul";
import { toast } from "sonner";
import { ClipboardPaste, ImagePlus, SlidersHorizontal, Copy, Pencil, Bookmark, RefreshCw, X, Coins, Lightbulb, WifiOff, Send, Brain } from "lucide-react";
import { Riff, type Mood } from "./Riff";
import { Chip, haptic } from "./Shell";
import { getReplies } from "@/lib/reply.functions";
import type { ReplyResult } from "@/lib/reply.server";
import { TONES, LANGUAGES, GOALS, TWEAKS, toneLabel } from "@/lib/catalog";
import { useStore, setState } from "@/lib/store";
import { offlineReplies } from "@/lib/offline";
import { saveCloudReply, savePersonalisation, useAccount, useNativeCreditAlert, useRefreshAccount } from "@/lib/account";
import { generationReference } from "@/lib/credits";

const PLACEHOLDERS: Record<string, string> = {
  English: 'Paste a chat, article or question… e.g. "What\'s the plan for tonight?"',
  "Roman Hinglish": 'Chat, article ya sawaal paste karo… e.g. "Aaj ka kya plan hai?"',
  Hindi: 'चैट, लेख या सवाल यहाँ डालें… जैसे "आज का क्या प्लान है?"',
  Gujarati: 'ચેટ, લેખ કે સવાલ અહીં લખો… જેમ કે "આજનો શું પ્લાન છે?"',
  Auto: 'Paste a chat, screenshot text, article or question…',
};

async function shrink(file: File): Promise<string> {
  const img = await createImageBitmap(file);
  const scale = Math.min(1, 1400 / Math.max(img.width, img.height));
  const c = document.createElement("canvas"); c.width = img.width * scale; c.height = img.height * scale;
  const context = c.getContext("2d"); if (!context) throw new Error("Could not load this image");
  context.drawImage(img, 0, 0, c.width, c.height); img.close(); return c.toDataURL("image/jpeg", 0.82);
}

export function ReplyScreen() {
  const s = useStore();
  const account = useAccount();
  const refreshAccount = useRefreshAccount();
  const left = account.data?.balance ?? 0;
  useNativeCreditAlert(left);
  const [text, setText] = useState("");
  const [image, setImage] = useState<string>();
  const [goal, setGoal] = useState("Reply to a message");
  const [result, setResult] = useState<ReplyResult & { offline?: boolean }>();
  const [editing, setEditing] = useState<number | null>(null);
  const [mood, setMood] = useState<Mood>("happy");
  const [contactId, setContactId] = useState<string>("");
  const [topUpOpen, setTopUpOpen] = useState(false);
  const [topUpMessage, setTopUpMessage] = useState("You're out of credits. Top up a pack to keep using Reply & Assistant.");
  const fileRef = useRef<HTMLInputElement>(null);
  const profile = s.profiles[s.platform];
  const fn = useServerFn(getReplies);
  const contact = account.data?.contacts.find((c) => c.id === contactId);
  useEffect(() => { if (isAndroidApp()) RiffNative.takeSharedText().then((r) => r.text && setText(r.text)).catch(() => {}); }, []);

  const m = useMutation({
    mutationFn: (tweak?: string) => {
      if (!account.session) throw new Error("Sign in again");
      const contactContext = contact ? `Contact: ${contact.name}; Role: ${contact.role}; Goal: ${contact.goal || "None"}; Memory: ${contact.notes || "None"}` : undefined;
      return fn({ data: {
        text, image, customApiKey: getSavedGeminiKey() || undefined, platform: s.platform, goal, tone: profile?.tone ?? s.style,
        language: profile?.language ?? s.language, length: profile?.length ?? s.length, emoji: profile?.emoji ?? s.emoji,
        formality: s.formality, playfulness: s.playfulness, directness: s.directness, contactContext,
        custom: [s.custom, tweak && `Make all answers: ${tweak}. Previous answers to avoid repeating: ${result?.suggestions.map((x) => x.text).join(" | ")}`].filter(Boolean).join("\n") || undefined,
        reference: generationReference(account.session.user.id, () => crypto.randomUUID()),
      } });
    },
    onMutate: () => { setMood("thinking"); setEditing(null); },
    onSuccess: (r) => {
      if (r.error) {
        setMood("curious"); refreshAccount();
        if (r.errorCode === "NO_CREDITS") {
          setResult(undefined);
          setTopUpMessage(r.error || "Not enough credits for this task. Top up a pack to continue.");
          setTopUpOpen(true);
        } else {
          toast.error(r.error);
          setResult({ ...offlineReplies(text, goal), offline: true });
        }
        return;
      }
      setResult(r); setMood("success"); haptic(20); refreshAccount();
      if (r.creditsRemaining === 3) toast("3 credits left", { action: { label: "Top up", onClick: () => location.href = "/pro" } });
    },
    onError: (e) => {
      setMood("curious"); toast.error(e instanceof Error ? e.message : "Something went wrong—no credit used");
      if (!navigator.onLine) setResult({ ...offlineReplies(text, goal), offline: true });
    },
  });
  const run = (tweak?: string) => {
    if (!account.session) { toast.error("Sign in with Google first"); return; }
    if (!text.trim() && !image) { toast("Paste text or add a screenshot first"); return; }
    if (left <= 0) {
      setTopUpMessage("You're out of credits. Top up a pack to keep using Reply & Assistant.");
      setTopUpOpen(true);
      return;
    }
    haptic(); m.mutate(tweak);
  };
  const paste = async () => { try { setText(await navigator.clipboard.readText()); haptic(); } catch { toast("Allow clipboard access, or long-press to paste"); } };
  const copy = async (t: string) => { await navigator.clipboard.writeText(t); haptic(25); setMood("wink"); toast.success("Copied! Make it yours."); };
  const save = async (t: string, label: string) => {
    try { await saveCloudReply(t, label); refreshAccount(); toast.success("Saved privately to your account"); }
    catch (e) { toast.error(e instanceof Error ? e.message : "Could not save"); }
  };
  const updateSuggestion = (i: number, t: string) => setResult((r) => r && { ...r, suggestions: r.suggestions.map((x, j) => (j === i ? { ...x, text: t } : x)) });

  return <div className="space-y-5">
    <header className="flex items-center justify-between">
      <span className="font-display text-2xl font-bold">riffli</span>
      <Link to="/pro" className="press flex items-center gap-1.5 rounded-full bg-butter px-3 py-1.5 text-xs font-extrabold text-warm-foreground"><Coins className="size-3.5" />{left} credits</Link>
    </header>
    <div className="flex items-center gap-3"><Riff mood={m.isPending ? "thinking" : mood} size={70} /><div><h1 className="text-[25px] font-bold leading-tight">{m.isPending ? "Reading the vibe…" : "What's on your screen?"}</h1><p className="text-sm font-semibold text-muted-foreground">Riff will figure out the best next move.</p></div></div>
    <div className="composer-surface rounded-[22px] p-4">
      <div className="mb-2 flex items-center gap-2"><PlatformPicker />{profile?.tone && <span className="text-xs font-bold text-muted-foreground">{profile.tone}</span>}</div>
      <textarea value={text} onChange={(e) => setText(e.target.value)} aria-label="Message, article or question" rows={4} placeholder={PLACEHOLDERS[s.language] ?? PLACEHOLDERS["Auto"]} className="w-full resize-none bg-transparent text-[16px] font-medium leading-relaxed outline-hidden placeholder:text-muted-foreground/60" />
      {image && <div className="relative mb-2 inline-block"><img src={image} alt="Uploaded screen" className="h-24 rounded-2xl border border-border object-cover" /><Button variant="ghost" onClick={() => setImage(undefined)} aria-label="Remove screenshot" className="absolute -right-2 -top-2 grid size-6 place-items-center rounded-full border border-border bg-card text-foreground shadow-sm"><X className="size-3.5" /></Button></div>}
      <div className="flex flex-wrap gap-2"><Button variant="ghost" onClick={paste} className="press flex items-center gap-1.5 rounded-full bg-muted px-3 py-2 text-sm font-bold"><ClipboardPaste className="size-4" />Paste</Button><Button variant="ghost" onClick={() => fileRef.current?.click()} className="press flex items-center gap-1.5 rounded-full bg-muted px-3 py-2 text-sm font-bold"><ImagePlus className="size-4" />Screenshot</Button><input ref={fileRef} type="file" accept="image/*" hidden onChange={async (e) => { const f = e.target.files?.[0]; if (f) setImage(await shrink(f)); e.target.value = ""; }} /><AdvancedSheet /></div>
    </div>
    <div className="flex items-center justify-between gap-3"><span className="section-label mb-0">I want Riff to</span><SheetPicker title="Choose a smart action" description="No prompt writing needed" ariaLabel="Smart action" value={goal} options={GOALS} onChange={setGoal} triggerClassName="max-w-[72%]" /></div>
    {account.data && account.data.contacts.length > 0 && <div className="flex min-w-0 items-center gap-2"><span className="shrink-0 text-xs font-extrabold text-muted-foreground">MEMORY</span><SheetPicker title="Who is this about?" description="Use their role, goal and saved context" value={contactId} options={[{ value: "", label: "No contact memory" }, ...account.data.contacts.map((c) => ({ value: c.id, label: `${c.name} · ${c.role}` }))]} onChange={setContactId} triggerClassName="min-w-0 flex-1 overflow-hidden" /></div>}
    <div className="-mx-5 flex gap-2 overflow-x-auto px-5 pb-1 [scrollbar-width:none]">{TONES.map((t) => <Chip key={t} active={s.style === t} onClick={() => setState({ style: t })}>{toneLabel(t, "Auto-tone")}</Chip>)}</div>
    <Button variant="ghost" onClick={() => run()} disabled={m.isPending} className="btn-3d flex h-14 w-full items-center justify-center gap-2 rounded-2xl text-base font-bold">{m.isPending ? <><span className="flex gap-1">{[0, 1, 2].map((i) => <span key={i} className="size-2.5 rounded-full bg-primary-foreground" style={{ animation: `dot 1s ${i * .15}s infinite` }} />)}</span><span>Finding your best answer…</span></> : <><Send className="size-4" />Ask Riff · 1 credit</>}</Button>
    {result && result.suggestions.length > 0 && <section className="space-y-3 pt-1">
      <div className="flex items-center justify-between"><h2 className="text-lg font-black">{goal === "Summarize this screen" ? "Your summary" : goal === "Guide me" ? "Your next moves" : "Riff's answer"}</h2>{result.offline ? <span className="flex items-center gap-1 text-xs font-bold text-muted-foreground"><WifiOff className="size-3.5" />Offline templates</span> : <span className="text-xs font-bold text-muted-foreground">{result.language} · {result.script}</span>}</div>
      {!result.offline && <div className="flex items-center gap-2 rounded-2xl bg-accent/60 px-3 py-2 text-xs font-extrabold text-accent-foreground"><Brain className="size-4" />{result.detectedTone}<span>·</span>{result.detectedMood}</div>}
      {result.generatedImageUrl && (
        <div className="anim-pop overflow-hidden rounded-[20px] border border-border bg-card p-3 shadow-xs">
          <img src={result.generatedImageUrl} alt={result.imagePrompt || "Generated by Riff"} className="w-full rounded-2xl object-cover" />
          <a href={result.generatedImageUrl} download={`riffli-${Date.now()}.png`} className="btn-3d mt-3 flex h-11 w-full items-center justify-center rounded-xl text-sm font-extrabold">Save Image</a>
        </div>
      )}
      {result.suggestions.map((r, i) => <article key={i + r.text} style={{ animationDelay: `${i * 90}ms` }} className="anim-pop card-soft rounded-[18px] p-4"><span className={`inline-block rounded-full px-2.5 py-0.5 text-xs font-extrabold ${["bg-butter", "bg-secondary", "bg-accent"][i % 3]}`}>{r.label}</span>{editing === i ? <textarea autoFocus value={r.text} onChange={(e) => updateSuggestion(i, e.target.value)} onBlur={() => setEditing(null)} rows={3} className="mt-2 w-full resize-none rounded-2xl bg-muted p-3 text-[17px] font-semibold outline-hidden" /> : <p className="mt-2 whitespace-pre-wrap text-[17px] font-semibold leading-relaxed">{r.text}</p>}<div className="mt-3 flex items-center gap-1.5"><Button variant="ghost" onClick={() => copy(r.text)} className="press flex items-center gap-1.5 rounded-full bg-primary px-4 py-2 text-sm font-extrabold text-primary-foreground shadow-xs"><Copy className="size-4" />Copy</Button><IconBtn label="Edit" onClick={() => setEditing(i)}><Pencil className="size-4" /></IconBtn><IconBtn label="Save" onClick={() => save(r.text, r.label)}><Bookmark className="size-4" /></IconBtn>{"share" in navigator && <IconBtn label="Share" onClick={() => navigator.share({ text: r.text }).catch(() => {})}><Send className="size-4" /></IconBtn>}</div></article>)}
      {!result.offline && <><div className="-mx-5 flex gap-2 overflow-x-auto px-5 pb-1 [scrollbar-width:none]"><Chip onClick={() => run()}><span className="flex items-center gap-1"><RefreshCw className="size-3.5" />Regenerate · 1 credit</span></Chip>{TWEAKS.slice(0, 5).map((t) => <Chip key={t} onClick={() => run(t)}>{t}</Chip>)}</div>{result.nextStep && result.nextStep.trim().length > 0 && <div className="flex items-start gap-2 rounded-2xl border border-[#F3D5C8] bg-[#FFF8F4] px-3.5 py-2.5 text-xs font-semibold leading-relaxed text-foreground/85"><Lightbulb className="mt-0.5 size-3.5 shrink-0 text-[#EE5336]" /><span><strong className="font-extrabold text-[#D94A27]">Riff Tip: </strong>{result.nextStep}</span></div>}</>}
    </section>}
    {topUpOpen && (
      <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/55 p-4 backdrop-blur-sm" role="dialog" aria-modal="true" aria-label="Top up credits">
        <div className="anim-pop relative w-full max-w-[360px] overflow-hidden rounded-[28px] border border-[#F2DCD0] bg-gradient-to-b from-[#FFFBF8] to-[#FFF5EE] shadow-[0_24px_60px_rgba(24,18,14,0.28)]">
          <div className="relative px-5 pb-4 pt-5">
            <button type="button" onClick={() => setTopUpOpen(false)} aria-label="Close" className="press absolute right-4 top-4 grid size-8 place-items-center rounded-full bg-black/5 text-muted-foreground hover:bg-black/10">
              <X className="size-4" />
            </button>
            <div className="flex items-center gap-3.5 pr-8">
              <div className="grid size-13 shrink-0 place-items-center rounded-2xl bg-gradient-to-br from-[#FFF0D8] to-[#FFD8BE] shadow-inner">
                <Riff size={44} mood="curious" />
              </div>
              <div className="min-w-0">
                <span className="inline-flex items-center gap-1 rounded-full bg-[#FFE8DF] px-2.5 py-0.5 text-[11px] font-black text-[#D94A27]">
                  <Coins className="size-3" />{left} credits left
                </span>
                <p className="mt-1 font-display text-[20px] font-extrabold leading-tight text-[#1C1917]">Refill your Riff</p>
              </div>
            </div>
            <p className="mt-3 text-[13px] font-semibold leading-relaxed text-[#57534E]">{topUpMessage}</p>
            <div className="mt-3 flex flex-wrap gap-1.5">
              {["Instant Replies", "Hands-Free Voice", "Live Screen Agent"].map((tag) => (
                <span key={tag} className="rounded-full border border-[#F0E1D7] bg-white/85 px-2.5 py-1 text-[11px] font-bold text-[#57534E]">{tag}</span>
              ))}
            </div>
          </div>

          <div className="space-y-3 px-5 pb-5">
            <Link to="/pro" onClick={() => setTopUpOpen(false)} className="press flex items-center justify-between gap-3 rounded-2xl border border-[#EAE0D7] bg-white px-4 py-3.5 shadow-[0_2px_10px_rgba(28,25,23,0.04)] transition hover:border-[#EE5336]/50">
              <div className="min-w-0">
                <p className="truncate text-[15px] font-extrabold text-[#1C1917]">Starter · 150 credits</p>
                <p className="mt-0.5 text-xs font-semibold text-[#78716C]">One-time pack · Never expires</p>
              </div>
              <div className="shrink-0 whitespace-nowrap rounded-xl bg-[#FEF3C7] px-3 py-1.5 text-right">
                <p className="text-[14px] font-black leading-none text-[#92400E]">₹99</p>
                <p className="mt-0.5 text-[10px] font-bold leading-none text-[#B45309]">$1.49</p>
              </div>
            </Link>

            <Link to="/pro" onClick={() => setTopUpOpen(false)} className="press relative flex items-center justify-between gap-3 rounded-2xl border-2 border-[#EE5336] bg-gradient-to-r from-[#FFF4EE] to-[#FFF9F5] px-4 pb-3.5 pt-4 shadow-[0_8px_22px_rgba(238,83,54,0.14)]">
              <span className="absolute -top-2.5 right-4 rounded-full bg-gradient-to-r from-[#FF6E4A] to-[#EE5336] px-2.5 py-0.5 text-[10px] font-black uppercase tracking-wide text-white shadow-sm">Best Value · Save 40%</span>
              <div className="min-w-0">
                <p className="truncate text-[15px] font-extrabold text-[#1C1917]">Pro · 500 credits</p>
                <p className="mt-0.5 text-xs font-semibold text-[#78716C]">Built for Voice &amp; deep Assistant</p>
              </div>
              <div className="shrink-0 whitespace-nowrap rounded-xl bg-gradient-to-b from-[#FF6E4A] to-[#EE5336] px-3 py-1.5 text-right text-white shadow-xs">
                <p className="text-[14px] font-black leading-none">₹299</p>
                <p className="mt-0.5 text-[10px] font-bold leading-none text-white/85">$3.99</p>
              </div>
            </Link>

            <div className="pt-1">
              <Link to="/pro" onClick={() => setTopUpOpen(false)} className="btn-3d flex h-12 w-full items-center justify-center gap-2 rounded-2xl text-[15px] font-extrabold">
                <Coins className="size-4" />Top Up Now
              </Link>
              <button type="button" onClick={() => setTopUpOpen(false)} className="mt-1.5 h-9 w-full rounded-xl text-xs font-bold text-[#78716C] hover:text-[#1C1917]">
                Maybe later
              </button>
            </div>
          </div>
        </div>
      </div>
    )}
  </div>;
}

function IconBtn({ label, onClick, children }: { label: string; onClick: () => void; children: React.ReactNode }) { return <Button variant="ghost" aria-label={label} onClick={onClick} className="press grid size-9 place-items-center rounded-full bg-muted">{children}</Button>; }
function AdvancedSheet() {
  const s = useStore(); const refresh = useRefreshAccount();
  return <Drawer.Root><Drawer.Trigger className="press ml-auto flex items-center gap-1.5 rounded-full bg-secondary px-3 py-2 text-sm font-bold text-secondary-foreground"><SlidersHorizontal className="size-4" /><span className="sr-only">Style</span></Drawer.Trigger><Drawer.Portal><Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" /><Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto flex max-h-[88dvh] max-w-md flex-col rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3"><div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" /><Drawer.Title className="text-2xl font-black">Make it sound like me</Drawer.Title><Drawer.Description className="mt-1 text-sm text-muted-foreground">Saved privately to your account</Drawer.Description><div className="min-h-0 flex-1 overflow-y-auto pb-3"><Field label="Language"><SheetPicker title="Reply language" description="Auto-match language and script" value={s.language} options={LANGUAGES.map((l) => ({ value: l, label: l === "Auto" ? "Auto-match conversation" : l }))} onChange={(v) => setState({ language: v })} triggerClassName="w-full h-12" /></Field><Field label="Length"><Seg options={["Short", "Medium", "Detailed"]} value={s.length} onChange={(v) => setState({ length: v })} /></Field><Field label="Emoji"><Seg options={["None", "Minimal", "Match conversation"]} value={s.emoji} onChange={(v) => setState({ emoji: v })} /></Field>{(["formality", "playfulness", "directness"] as const).map((k) => <Field key={k} label={`${k.charAt(0).toUpperCase() + k.slice(1)} · ${s[k]}/5`}><input type="range" min={1} max={5} value={s[k]} onChange={(e) => setState({ [k]: Number(e.target.value) })} className="w-full accent-[var(--peach)]" /></Field>)}<Field label="My style or custom instruction"><textarea value={s.custom} onChange={(e) => setState({ custom: e.target.value.slice(0, 800) })} rows={4} placeholder="e.g. lowercase, short Hinglish, never say dear; or ask anything specific here" className="w-full rounded-2xl border border-border bg-card p-3 font-semibold outline-hidden" /></Field></div><Drawer.Close asChild><Button variant="tactile" className="mt-3 h-12 shrink-0" onClick={() => savePersonalisation().then(refresh).catch(() => toast.error("Could not sync preferences"))}>Done</Button></Drawer.Close></Drawer.Content></Drawer.Portal></Drawer.Root>;
}
function Field({ label, children }: { label: string; children: React.ReactNode }) { return <div className="mt-5"><p className="mb-2 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">{label}</p>{children}</div>; }
function Seg({ options, value, onChange }: { options: string[]; value: string; onChange: (v: string) => void }) { return <div className="flex rounded-full bg-muted p-1">{options.map((o) => <Button variant="ghost" key={o} onClick={() => onChange(o)} className={`flex-1 rounded-full px-2 py-2 text-sm font-bold ${value === o ? "bg-card shadow-sm" : "text-muted-foreground"}`}>{o}</Button>)}</div>; }
