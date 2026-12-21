import { useRef, useState, type PointerEvent } from "react";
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

  const opening = useRef(false);
  function tilt(event: PointerEvent<HTMLDivElement>) {
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const el = event.currentTarget;
    const box = el.getBoundingClientRect();
    el.style.setProperty("--pitch", (0.5 - (event.clientY - box.top) / box.height) * 18 + "deg");
    el.style.setProperty("--yaw", ((event.clientX - box.left) / box.width - 0.5) * 24 + "deg");
  }
  const handleSignIn = () => {
    if (opening.current) return;
    opening.current = true;
    setLoading(true);
    signIn()
      .catch(() => toast.error("Could not open Google. Please try again."))
      .finally(() => {
        opening.current = false;
        setLoading(false);
      });
  };

  return (
    <main className="riff-auth select-none relative mx-auto flex min-h-dvh max-w-md flex-col overflow-hidden bg-background px-6 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-[max(env(safe-area-inset-top),1.25rem)]">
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

      <div className="auth-stage" data-opening={loading}
        onPointerMove={tilt} onPointerDown={tilt}
        onPointerLeave={(event) => {
          event.currentTarget.style.removeProperty("--pitch");
          event.currentTarget.style.removeProperty("--yaw");
        }}>
        <div className="auth-turn">
          <div className="auth-orb" aria-hidden="true" />
          <div className="auth-orbit" aria-hidden="true"><i /><i /></div>
          <Riff size={156} mood="wink" className="auth-bloom" />
          <span className="auth-spark" aria-hidden="true" />
          <span className="auth-spark auth-small" aria-hidden="true" />
        </div>
        <span className="auth-credits">5 free credits included</span>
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
          Choose your Google account to continue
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
