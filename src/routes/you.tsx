import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute, Link } from "@tanstack/react-router";
import { useState } from "react";
import { toast } from "sonner";
import { format } from "date-fns";
import { Crown, Download, Upload, Trash2, RotateCcw, ShieldCheck, Smartphone, ChevronRight, Sparkles, BookOpen } from "lucide-react";
import { PermissionSettings } from "@/components/PermissionSettings";
import { FloatingCard } from "@/components/FloatingCard";
import { Shell } from "@/components/Shell";
import { Riff } from "@/components/Riff";
import { useStore, setState, isPro, remaining, exportBackup, importBackup, resetAll, FREE_LIMIT, PRO_LIMIT, useHydrated } from "@/lib/store";

export const Route = createFileRoute("/you")({
  head: () => pageMeta("Settings · Riffli", "Manage Riffli permissions, your demo subscription, privacy and device backups."),
  component: You,
});

function You() {
  const s = useStore();
  const h = useHydrated();
  const pro = isPro(s);
  const [code, setCode] = useState("");
  const left = remaining(s);
  const total = pro ? PRO_LIMIT : FREE_LIMIT;
  return (
    <Shell>
      <div className="flex items-center gap-3">
        <Riff mood={pro ? "pro" : "happy"} size={64} />
        <div><h1 className="text-[28px] font-black">Settings</h1><p className="text-xs font-bold text-muted-foreground">On this device · {h ? s.installId.slice(0, 8) : ""}</p></div>
      </div>

      <h2 className="section-label mt-6">Subscription</h2>
      <div className="rounded-[18px] border border-border bg-card p-5">
        <div className="flex items-center justify-between">
          <span className="flex items-center gap-2 font-black"><Crown className="size-5 text-warm-foreground" />{pro ? "Riffli Pro" : "Free plan"}</span>
          <Link to="/pro" className="flex items-center gap-1 text-sm font-bold text-warm-foreground">{pro ? "View plan" : "Go Pro"}<ChevronRight className="size-4" /></Link>
        </div>
        <div className="mt-4 h-3 overflow-hidden rounded-full bg-muted"><div className="h-full rounded-full bg-peach" style={{ width: `${(left / total) * 100}%` }} /></div>
        <p className="mt-2 text-sm font-bold text-muted-foreground">{left} of {total} replies left{pro && h ? ` · until ${format(s.pro?.expiresAt ?? 0, "d MMM yyyy")}` : ""}</p>
        {pro && <Button variant="ghost" onClick={() => { setState({ pro: null }); toast("Demo plan cancelled"); }} className="mt-3 text-sm font-bold text-destructive">Cancel demo plan</Button>}
      </div>

      <p className="mt-2 text-xs text-muted-foreground">Demo subscription · no payment collected</p>
      <h2 className="section-label mt-6">Floating assistant</h2>
      <FloatingCard />
      <PermissionSettings />
      <h2 className="section-label mt-6">Getting started</h2>
      <Link to="/android" className="flex min-h-16 items-center gap-3 border-b border-border py-3"><BookOpen className="size-5" /><span className="flex-1 text-sm font-semibold">Install Riffli on Android</span><ChevronRight className="size-4 text-muted-foreground" /></Link>
      <Button variant="ghost" onClick={() => { setState({ onboarded: false }); location.assign("/"); }} className="flex min-h-16 w-full items-center gap-3 py-3 text-left"><Sparkles className="size-5" /><span className="flex-1 text-sm font-semibold">Meet Riff again</span><ChevronRight className="size-4 text-muted-foreground" /></Button>

      <h2 className="mt-6 mb-2 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">Privacy & backup</h2>
      <div className="space-y-3 border-t border-border pt-4">
        <p className="flex gap-2 text-sm font-semibold text-muted-foreground"><ShieldCheck className="size-5 shrink-0 text-accent-foreground" />No login. Your settings, plan and saved replies live only on this phone. Text you send is processed by AI only to write replies — Riffli does not save this chat history.</p>
        <p className="text-sm font-semibold text-muted-foreground">Uninstalling or clearing data removes everything. Copy your backup code first to restore your plan later.</p>
        <Button variant="ghost" onClick={async () => { await navigator.clipboard.writeText(exportBackup()); toast.success("Backup code copied — keep it safe"); }} className="press flex w-full items-center gap-2 rounded-2xl bg-muted px-4 py-3 font-bold"><Download className="size-4" />Copy backup code</Button>
        <div className="flex gap-2">
          <input value={code} onChange={(e) => setCode(e.target.value)} placeholder="Paste backup code" className="min-w-0 flex-1 rounded-2xl border border-border bg-card px-4 py-3 font-semibold outline-hidden" />
          <Button variant="ghost" onClick={() => { try { importBackup(code); setCode(""); toast.success("Restored!"); } catch { toast.error("That code doesn't look right"); } }} className="press grid place-items-center rounded-2xl bg-secondary px-4"><Upload className="size-4" /></Button>
        </div>
        <Button variant="ghost" onClick={() => { setState({ saved: [] }); toast("Saved replies deleted"); }} className="press flex w-full items-center gap-2 rounded-2xl bg-muted px-4 py-3 font-bold"><Trash2 className="size-4" />Delete saved replies</Button>
        <Button variant="ghost" onClick={() => { setState({ formality: 2, playfulness: 3, directness: 3, custom: "", profiles: {} }); toast("Personalization reset"); }} className="press flex w-full items-center gap-2 rounded-2xl bg-muted px-4 py-3 font-bold"><RotateCcw className="size-4" />Reset personalization</Button>
        <Button variant="ghost" onClick={() => { if (confirm("Delete all Riffli data on this phone?")) resetAll(); }} className="press flex w-full items-center gap-2 rounded-2xl bg-blush px-4 py-3 font-bold text-destructive"><Trash2 className="size-4" />Delete all local data</Button>
      </div>
    </Shell>
  );
}
