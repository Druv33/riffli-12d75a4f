import { createFileRoute, Link } from "@tanstack/react-router";
import { useState } from "react";
import { toast } from "sonner";
import { format } from "date-fns";
import { Crown, Download, Upload, Trash2, RotateCcw, ShieldCheck, Smartphone } from "lucide-react";
import { Shell } from "@/components/Shell";
import { Riff } from "@/components/Riff";
import { useStore, setState, isPro, remaining, exportBackup, importBackup, resetAll, FREE_LIMIT, PRO_LIMIT, useHydrated } from "@/lib/store";

export const Route = createFileRoute("/you")({
  head: () => ({ meta: [{ title: "You · Riffli" }] }),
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
        <Riff mood={pro ? "pro" : "happy"} size={80} />
        <div><h1 className="text-[28px] font-black">You</h1><p className="text-xs font-bold text-muted-foreground">Guest · {h ? s.installId.slice(0, 8) : ""}</p></div>
      </div>

      <div className="card-soft mt-5 rounded-[24px] p-5">
        <div className="flex items-center justify-between">
          <span className="flex items-center gap-2 font-black"><Crown className="size-5 text-[oklch(0.62_0.14_50)]" />{pro ? "Riffli Pro" : "Free plan"}</span>
          {!pro && <Link to="/pro" className="btn-3d rounded-full px-4 py-2 text-sm font-black">Go Pro</Link>}
        </div>
        <div className="mt-4 h-3 overflow-hidden rounded-full bg-muted"><div className="h-full rounded-full bg-peach" style={{ width: `${(left / total) * 100}%` }} /></div>
        <p className="mt-2 text-sm font-bold text-muted-foreground">{left} of {total} replies left{pro && h ? ` · until ${format(s.pro!.expiresAt, "d MMM yyyy")}` : ""}</p>
        {pro && <button onClick={() => { setState({ pro: null }); toast("Demo plan cancelled"); }} className="mt-3 text-sm font-bold text-destructive">Cancel demo plan</button>}
      </div>

      <div className="card-soft mt-4 flex gap-3 rounded-[24px] p-5">
        <Smartphone className="size-6 shrink-0 text-secondary-foreground" />
        <p className="text-sm font-semibold text-muted-foreground"><b className="text-foreground">Floating Riff bubble</b> works only in the Android app. Here, copy a message, open Riffli and tap Paste.</p>
      </div>

      <h2 className="mt-6 mb-2 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">Privacy & backup</h2>
      <div className="card-soft space-y-3 rounded-[24px] p-5">
        <p className="flex gap-2 text-sm font-semibold text-muted-foreground"><ShieldCheck className="size-5 shrink-0 text-accent-foreground" />No login. Your settings, plan and saved replies live only on this phone. Text you send is processed by AI only to write replies — chats are not stored.</p>
        <p className="text-sm font-semibold text-muted-foreground">Uninstalling or clearing data removes everything. Copy your backup code first to restore your plan later.</p>
        <button onClick={async () => { await navigator.clipboard.writeText(exportBackup()); toast.success("Backup code copied — keep it safe"); }} className="press flex w-full items-center gap-2 rounded-2xl bg-muted px-4 py-3 font-bold"><Download className="size-4" />Copy backup code</button>
        <div className="flex gap-2">
          <input value={code} onChange={(e) => setCode(e.target.value)} placeholder="Paste backup code" className="min-w-0 flex-1 rounded-2xl border border-border bg-card px-4 py-3 font-semibold outline-hidden" />
          <button onClick={() => { try { importBackup(code); setCode(""); toast.success("Restored!"); } catch { toast.error("That code doesn't look right"); } }} className="press grid place-items-center rounded-2xl bg-secondary px-4"><Upload className="size-4" /></button>
        </div>
        <button onClick={() => { setState({ saved: [] }); toast("Saved replies deleted"); }} className="press flex w-full items-center gap-2 rounded-2xl bg-muted px-4 py-3 font-bold"><Trash2 className="size-4" />Delete saved replies</button>
        <button onClick={() => { setState({ formality: 2, playfulness: 3, directness: 3, custom: "", profiles: {} }); toast("Personalization reset"); }} className="press flex w-full items-center gap-2 rounded-2xl bg-muted px-4 py-3 font-bold"><RotateCcw className="size-4" />Reset personalization</button>
        <button onClick={() => { if (confirm("Delete all Riffli data on this phone?")) resetAll(); }} className="press flex w-full items-center gap-2 rounded-2xl bg-blush px-4 py-3 font-bold text-destructive"><Trash2 className="size-4" />Delete all local data</button>
      </div>
    </Shell>
  );
}
