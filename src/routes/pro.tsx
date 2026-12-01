import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute, Link, useNavigate } from "@tanstack/react-router";
import { X, Check } from "lucide-react";
import { format } from "date-fns";
import { Riff } from "@/components/Riff";
import { haptic } from "@/components/Shell";
import { useStore, isPro, activatePro, remaining, PRO_PRICE, PRO_LIMIT } from "@/lib/store";

export const Route = createFileRoute("/pro")({
  head: () => pageMeta("Riffli Pro · Monthly demo plan", "Explore the Riffli Pro demo: 600 replies, all tones and personal writing controls for ₹199 per month."),
  component: Pro,
});

const PERKS = [
  ["600 smart replies / month", "bg-butter"],
  ["All 13 tones & 20+ languages", "bg-secondary"],
  ["Make-it-sound-like-me controls", "bg-accent"],
  ["Per-app texting profiles", "bg-blush"],
  ["Rewrite, translate & tweak", "bg-butter"],
  ["Floating Riff bubble (Android app)", "bg-secondary"],
] as const;

function Pro() {
  const s = useStore();
  const pro = isPro(s);
  const nav = useNavigate();
  return (
    <div className="mx-auto flex min-h-dvh max-w-md flex-col bg-background px-6 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-[max(env(safe-area-inset-top),1rem)]">
      <Link to="/" aria-label="Close" className="press grid size-10 place-items-center self-end rounded-full bg-muted"><X className="size-5" /></Link>
      <div className="flex flex-col items-center text-center">
        <div className="relative"><Riff mood="pro" size={150} /></div>
        <h1 className="mt-4 text-[32px] font-black leading-tight">Riffli Pro</h1>
        <p className="font-semibold text-muted-foreground">Always know what to say.</p>
      </div>
      <div className="mt-6 grid grid-cols-2 gap-3">
        {PERKS.map(([t, c], i) => (
          <div key={t} style={{ animationDelay: `${i * 60}ms` }} className={`anim-pop rounded-2xl p-4 ${c}`}>
            <Check className="size-5" strokeWidth={3} />
            <p className="mt-2 text-sm font-extrabold leading-snug">{t}</p>
          </div>
        ))}
      </div>
      <div className="flex-1" />
      {pro ? (
        <div className="card-soft mt-6 rounded-[18px] p-5 text-center">
          <p className="text-lg font-black">You're Pro ✨</p>
          <p className="font-semibold text-muted-foreground">{remaining(s)} of {PRO_LIMIT} replies left · expires {format(s.pro?.expiresAt ?? 0, "d MMM yyyy")}</p>
        </div>
      ) : (
        <>
          <p className="mt-6 text-center"><span className="text-4xl font-black">₹{PRO_PRICE}</span><span className="font-bold text-muted-foreground">/month</span></p>
          <Button variant="ghost" onClick={() => { haptic(30); activatePro(); nav({ to: "/" }); }} className="btn-3d mt-4 h-16 w-full rounded-2xl text-base font-bold">
            Activate Pro · ₹{PRO_PRICE}/month
          </Button>
          <p className="mt-3 text-center text-xs font-bold text-muted-foreground">Demo mode — no charge. Monthly only, cancel anytime.</p>
        </>
      )}
    </div>
  );
}
