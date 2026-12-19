import { useState } from "react";
import { toast } from "sonner";
import { Link } from "@tanstack/react-router";
import { Check, MessageCircleHeart, ShieldCheck, SlidersHorizontal } from "lucide-react";
import { GoogleButton } from "@/components/GoogleButton";
import { Riff } from "@/components/Riff";
import { useAuth } from "@/lib/auth";

const HIGHLIGHTS = [
  { icon: MessageCircleHeart, label: "1-tap replies" },
  { icon: SlidersHorizontal, label: "Sounds like you" },
  { icon: ShieldCheck, label: "Private & synced" },
];

export function AuthScreen() {
  const { signIn } = useAuth();
  const [loading, setLoading] = useState(false);

  const handleSignIn = () => {
    if (loading) return;
    setLoading(true);
    signIn()
      .catch(() => toast.error("Could not open Google. Please try again."))
      .finally(() => setLoading(false));
  };

  return (
    <main className="select-none relative mx-auto flex min-h-dvh max-w-md flex-col overflow-hidden bg-background px-6 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-[max(env(safe-area-inset-top),1.25rem)]">
      <div className="pointer-events-none absolute -right-24 top-12 size-72 rounded-full bg-butter/60 blur-3xl" />
      <div className="pointer-events-none absolute -left-24 bottom-24 size-60 rounded-full bg-blush/50 blur-3xl" />

      <div className="relative flex items-center justify-between">
        <span className="font-display text-3xl font-extrabold tracking-tight text-primary">
          riffli
        </span>
        <span className="flex items-center gap-1.5 rounded-full border border-border bg-card/90 px-3 py-1.5 text-xs font-extrabold text-muted-foreground shadow-2xs">
          <span className="size-2 rounded-full bg-primary" />
          Final step
        </span>
      </div>

      <div className="relative mt-8 flex flex-col items-center">
        <div className="relative grid size-44 place-items-center rounded-full bg-gradient-to-b from-butter/70 to-blush/30 shadow-inner">
          <Riff size={156} mood="wink" />
          <span className="absolute -bottom-1 rounded-full bg-foreground px-3.5 py-1 text-[11px] font-extrabold text-background shadow-sm">
            20 free credits included
          </span>
        </div>
      </div>

      <div className="relative mt-6 text-center">
        <p className="section-label mb-1.5">Your Riff is ready</p>
        <h1 className="font-display text-[34px] font-extrabold leading-[1.06]">
          Sign in once.
          <br />
          <span className="text-primary">Reply anywhere.</span>
        </h1>
        <p className="mx-auto mt-3 max-w-[300px] text-[15px] font-semibold leading-relaxed text-muted-foreground">
          Use your phone&apos;s Google account to save your style, contacts, and credits.
        </p>
      </div>

      <div className="relative mt-6 grid grid-cols-3 gap-2.5">
        {HIGHLIGHTS.map(({ icon: Icon, label }, i) => (
          <div
            key={label}
            style={{ animationDelay: `${i * 80}ms` }}
            className="anim-pop card-soft flex flex-col items-center rounded-2xl px-2 py-3 text-center"
          >
            <span className="mb-1.5 grid size-8 place-items-center rounded-full bg-accent text-accent-foreground">
              <Icon className="size-4" strokeWidth={2.3} />
            </span>
            <span className="text-[11px] font-extrabold leading-tight">{label}</span>
          </div>
        ))}
      </div>

      <div className="flex-1" />

      <div className="relative mt-7 rounded-[26px] border border-border bg-card/90 p-4 shadow-sm backdrop-blur-xs">
        <GoogleButton loading={loading} onClick={handleSignIn} />
        <p className="mt-3 flex items-center justify-center gap-1.5 text-center text-xs font-bold text-muted-foreground">
          <Check className="size-3.5 text-primary" strokeWidth={3} />
          No password needed · Opens your phone&apos;s Google picker
        </p>
      </div>

      <p className="relative mt-4 text-center text-[11px] leading-relaxed text-muted-foreground">
        By continuing, you agree to Riffli&apos;s{" "}
        <Link to="/terms" className="font-bold underline">
          Terms
        </Link>{" "}
        and{" "}
        <Link to="/privacy" className="font-bold underline">
          Privacy Policy
        </Link>
        .
      </p>
    </main>
  );
}
