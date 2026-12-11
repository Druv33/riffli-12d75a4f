import { useState } from "react";
import { toast } from "sonner";
import { Link } from "@tanstack/react-router";
import { Check, ShieldCheck, Sparkles } from "lucide-react";
import { GoogleButton } from "@/components/GoogleButton";
import { Riff } from "@/components/Riff";
import { useAuth } from "@/lib/auth";

export function AuthScreen() {
  const { signIn } = useAuth();
  const [loading, setLoading] = useState(false);
  return (
    <main className="relative mx-auto flex min-h-dvh max-w-md flex-col overflow-hidden bg-background px-6 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-[max(env(safe-area-inset-top),1.5rem)]">
      <div className="pointer-events-none absolute -right-24 top-20 size-64 rounded-full bg-butter/60 blur-3xl" />
      <div className="relative flex items-center justify-between">
        <span className="font-display text-3xl font-extrabold text-primary">riffli</span>
        <span className="flex items-center gap-1.5 rounded-full bg-card/80 px-3 py-1.5 text-xs font-extrabold text-muted-foreground"><span className="size-2 animate-pulse rounded-full bg-primary" />Step 6 of 6</span>
      </div>
      <div className="relative mt-8 flex justify-center"><Riff size={168} mood="wink" /></div>
      <div className="relative mt-4 text-center">
        <p className="section-label mb-2">Your Riff is ready</p>
        <h1 className="font-display text-[38px] font-extrabold leading-[1.02]">Save it all.<br /><span className="text-primary">Pick up anywhere.</span></h1>
        <p className="mx-auto mt-4 max-w-[320px] text-base font-semibold leading-relaxed text-muted-foreground">Sign in once so your style, contacts and credits follow you to every phone.</p>
      </div>
      <div className="relative mt-6 grid grid-cols-3 gap-2">
        {["Smart replies", "Captions", "Screen tasks"].map((item, i) => <div key={item} style={{ animationDelay: `${i * 90}ms` }} className="anim-pop card-soft rounded-2xl px-2 py-3.5 text-center text-xs font-extrabold"><span className="mx-auto mb-1.5 grid size-7 place-items-center rounded-full bg-accent"><Check className="size-4 text-accent-foreground" strokeWidth={3} /></span>{item}</div>)}
      </div>
      <div className="flex-1" />
      <div className="relative mt-7">
        <GoogleButton loading={loading} onClick={() => { setLoading(true); signIn().catch(() => toast.error("Could not open Google. Please try again.")).finally(() => setLoading(false)); }} />
        <p className="mt-3 flex items-center justify-center gap-1.5 text-center text-xs font-semibold text-muted-foreground"><ShieldCheck className="size-3.5" />Your account keeps your data private</p>
        <p className="mt-2 text-center text-xs font-semibold text-muted-foreground">Google may briefly open in your phone browser, then return here.</p>
         <p className="mt-3 text-center text-[11px] leading-relaxed text-muted-foreground">By continuing, you agree to Riffli's <Link to="/terms" className="font-bold underline">Terms</Link> and <Link to="/privacy" className="font-bold underline">Privacy Policy</Link>.</p>
        <p className="mt-3 flex items-center justify-center gap-1 text-[11px] font-bold text-warm-foreground"><Sparkles className="size-3" />No password. No subscription.</p>
      </div>
    </main>
  );
}
