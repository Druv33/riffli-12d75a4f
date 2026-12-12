import { useState } from "react";
import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute, Link } from "@tanstack/react-router";
import { toast } from "sonner";
import { Coins, RotateCcw, ShieldCheck, ChevronRight, Sparkles, BookOpen, LogOut, Bell, UserRound, FileText, History, KeyRound, Eye, EyeOff, Lock, Trash2 } from "lucide-react";
import { PermissionSettings } from "@/components/PermissionSettings";
import { FloatingCard } from "@/components/FloatingCard";
import { Shell } from "@/components/Shell";
import { AppGate } from "@/components/AppGate";
import { Riff as RiffNative, detectKeyProvider, getSavedGeminiKey, getSupabasePublicConfig, isAndroidApp, saveGeminiKey } from "@/lib/native";
import { setState, useStore } from "@/lib/store";
import { savePersonalisation, useAccount } from "@/lib/account";
import { useAuth } from "@/lib/auth";

export const Route = createFileRoute("/you")({ head: () => pageMeta("Settings · Riffli", "Manage your Google account, credits, floating assistant, permissions, AI key, notifications, privacy and personalisation."), component: YouPage });
function YouPage() { return <AppGate><Shell><You /></Shell></AppGate>; }

function You() {
  const account = useAccount();
  const s = useStore();
  const { signOut } = useAuth();
  const avatar = account.data?.avatarUrl;
  const [apiKeyInput, setApiKeyInput] = useState(() => getSavedGeminiKey());
  const [savedKey, setSavedKey] = useState(() => getSavedGeminiKey());
  const [showKey, setShowKey] = useState(false);

  const syncKeyToAndroid = async (cleanKey: string) => {
    if (!isAndroidApp()) return;
    try {
      const st = await RiffNative.status();
      if (st.running && account.session?.access_token && account.session?.user.id) {
        const supa = getSupabasePublicConfig();
        await RiffNative.start({
          apiBase: location.origin,
          tone: s.style,
          language: s.language,
          accessToken: account.session.access_token,
          refreshToken: account.session.refresh_token || "",
          supabaseUrl: supa.supabaseUrl,
          supabaseKey: supa.supabaseKey,
          customApiKey: cleanKey,
          userId: account.session.user.id,
          apps: account.data?.apps ?? [],
        });
      }
    } catch {}
  };

  const handleSaveKey = async () => {
    const clean = apiKeyInput.trim();
    saveGeminiKey(clean);
    setSavedKey(clean);
    await syncKeyToAndroid(clean);
    if (clean) {
      toast.success(`${detectKeyProvider(clean)} saved locally — active for Reply & Assistant`);
    } else {
      toast.success("Personal AI key cleared — using Riffli free AI");
    }
  };

  const handleClearKey = async () => {
    saveGeminiKey("");
    setApiKeyInput("");
    setSavedKey("");
    await syncKeyToAndroid("");
    toast.success("Personal AI key removed from this device");
  };

  const providerLabel = detectKeyProvider(savedKey);

  return <>
    <div className="flex items-center gap-3">{avatar ? <img src={avatar} alt="Your Google profile" className="size-14 rounded-full border-2 border-card shadow-sm" /> : <span className="grid size-14 place-items-center rounded-full bg-secondary"><UserRound className="size-6" /></span>}<div className="min-w-0"><h1 className="truncate text-[26px] font-black">{account.data?.displayName}</h1><p className="truncate text-xs font-bold text-muted-foreground">{account.session?.user.email}</p></div></div>
    <h2 className="section-label mt-6">Credit wallet</h2><Link to="/pro" className="block rounded-[22px] bg-butter p-5"><div className="flex items-center justify-between"><span className="flex items-center gap-2 font-black"><Coins className="size-5 text-warm-foreground" />{account.data?.balance ?? 0} credits</span><span className="flex items-center gap-1 text-sm font-bold text-warm-foreground">Top up<ChevronRight className="size-4" /></span></div><p className="mt-2 text-xs font-bold text-warm-foreground">No subscription · credits never expire · demo payments</p></Link>
    {(account.data?.transactions.length ?? 0) > 0 && <details className="mt-3 rounded-2xl bg-card p-4"><summary className="flex cursor-pointer items-center gap-2 text-sm font-extrabold"><History className="size-4" />Recent credit activity</summary><div className="mt-3 space-y-2">{account.data!.transactions.slice(0, 8).map((t) => <div key={t.id} className="flex justify-between gap-3 text-xs"><span className="font-semibold text-muted-foreground">{t.description}</span><span className={`shrink-0 font-black ${t.amount > 0 ? "text-accent-foreground" : "text-foreground"}`}>{t.amount > 0 ? "+" : ""}{t.amount}</span></div>)}</div></details>}
    <h2 className="section-label mt-6">Floating assistant</h2><FloatingCard /><PermissionSettings />

    <section className="mt-6">
      <div className="flex items-center justify-between">
        <h2 className="section-label mb-0">Personal AI Key (Optional)</h2>
        {providerLabel && <span className="rounded-full bg-accent px-2.5 py-0.5 text-[11px] font-extrabold text-accent-foreground">{providerLabel}</span>}
      </div>
      <div className="card-soft mt-2 rounded-[20px] p-4 space-y-3">
        <div className="flex items-start gap-2.5">
          <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-primary/12 text-primary"><KeyRound className="size-4" /></span>
          <p className="text-xs font-semibold leading-relaxed text-muted-foreground">
            Riffli works free out of the box. Add your own <b className="text-foreground">Gemini, Groq, OpenRouter, NVIDIA, or OpenAI</b> key for ultra-fast dedicated Reply &amp; Assistant answers.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <div className="relative flex-1">
            <input
              type={showKey ? "text" : "password"}
              value={apiKeyInput}
              onChange={(e) => setApiKeyInput(e.target.value)}
              placeholder="Paste AIza..., gsk_..., sk-or-..., nvapi-..."
              autoComplete="off"
              spellCheck={false}
              className="h-11 w-full rounded-xl border border-border bg-background pl-3 pr-10 text-xs font-bold outline-hidden focus:border-primary"
            />
            <button
              type="button"
              onClick={() => setShowKey((v) => !v)}
              aria-label={showKey ? "Hide API key" : "Show API key"}
              className="absolute right-2.5 top-1/2 -translate-y-1/2 text-muted-foreground"
            >
              {showKey ? <EyeOff className="size-4" /> : <Eye className="size-4" />}
            </button>
          </div>
          <Button variant="ghost" onClick={handleSaveKey} className="btn-3d h-11 rounded-xl px-4 text-xs font-black">Save</Button>
          {savedKey && (
            <Button variant="ghost" onClick={handleClearKey} aria-label="Remove API key" className="grid size-11 place-items-center rounded-xl bg-muted text-destructive">
              <Trash2 className="size-4" />
            </Button>
          )}
        </div>
        <p className="flex items-center gap-1.5 text-[11px] font-bold text-muted-foreground">
          <Lock className="size-3.5 shrink-0 text-accent-foreground" />
          Stored strictly on this device — never saved to our database or shared.
        </p>
      </div>
    </section>

    <h2 className="section-label mt-6">Assistant controls</h2><div className="divide-y divide-border"><Link to="/apps" className="flex min-h-16 items-center gap-3 py-3"><Sparkles className="size-5" /><span className="flex-1 text-sm font-semibold">Apps, modes & personal style</span><ChevronRight className="size-4 text-muted-foreground" /></Link><Button variant="ghost" onClick={async () => { if (!isAndroidApp()) { toast("Open Riffli on Android to allow phone notifications"); return; } try { await RiffNative.requestNotifications(); toast.success("Notification permission requested"); } catch { toast.error("Allow notifications from Android App Info"); } }} className="flex min-h-16 w-full items-center gap-3 py-3 text-left"><Bell className="size-5" /><span className="flex-1 text-sm font-semibold">Phone notifications</span><span className="text-xs font-bold text-muted-foreground">Credit & bubble alerts</span><ChevronRight className="size-4 text-muted-foreground" /></Button><Button variant="ghost" onClick={async () => { setState({ onboarded: false }); try { await savePersonalisation(false); location.assign("/"); } catch { toast.error("Could not restart personalisation"); } }} className="flex min-h-16 w-full items-center gap-3 py-3 text-left"><RotateCcw className="size-5" /><span className="flex-1 text-sm font-semibold">Redo personalisation</span><ChevronRight className="size-4 text-muted-foreground" /></Button><Link to="/android" className="flex min-h-16 items-center gap-3 py-3"><BookOpen className="size-5" /><span className="flex-1 text-sm font-semibold">Android setup & troubleshooting</span><ChevronRight className="size-4 text-muted-foreground" /></Link></div>
    <h2 className="section-label mt-6">Privacy & legal</h2><div className="divide-y divide-border"><Link to="/privacy" className="flex min-h-14 items-center gap-3"><ShieldCheck className="size-5" /><span className="flex-1 text-sm font-semibold">Privacy Policy</span><ChevronRight className="size-4 text-muted-foreground" /></Link><Link to="/terms" className="flex min-h-14 items-center gap-3"><FileText className="size-5" /><span className="flex-1 text-sm font-semibold">Terms & Accessibility disclosure</span><ChevronRight className="size-4 text-muted-foreground" /></Link></div><p className="mt-4 rounded-2xl bg-accent/40 p-4 text-sm font-semibold leading-relaxed text-muted-foreground">Your account data is isolated per Google user. Visible screen text is sent to AI only when you tap Riff; Riff never sends a message without your review.</p>
    <Button variant="ghost" onClick={() => signOut()} className="mt-6 flex h-13 w-full items-center justify-center gap-2 rounded-2xl bg-muted font-extrabold text-destructive"><LogOut className="size-4" />Sign out</Button><p className="mt-3 text-center text-xs font-semibold text-muted-foreground">Your credits and personal data stay safe for your next sign-in.</p>
  </>;
}
