import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute, Link } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { X, Check, Coins, Infinity, ShieldCheck, Lock } from "lucide-react";
import { Riff } from "@/components/Riff";
import { haptic } from "@/components/Shell";
import { CREDIT_PACKS, useAccount, useRefreshAccount, type CreditPack } from "@/lib/account";
import { useAuth } from "@/lib/auth";
import { Riff as RiffNative, isAndroidApp } from "@/lib/native";
import { toast } from "sonner";

declare global {
  interface Window {
    Razorpay?: new (options: RazorpayCheckoutOptions) => {
      open: () => void;
      on: (event: string, cb: (resp: { error?: { description?: string } }) => void) => void;
    };
  }
}

interface RazorpaySuccessResponse {
  razorpay_payment_id: string;
  razorpay_order_id: string;
  razorpay_signature: string;
}

interface RazorpayCheckoutOptions {
  key: string;
  amount: number;
  currency: string;
  name: string;
  description: string;
  order_id: string;
  prefill?: { email?: string } | undefined;
  theme?: { color?: string };
  handler: (response: RazorpaySuccessResponse) => void;
  modal?: { ondismiss?: () => void };
}

function loadRazorpayScript(): Promise<boolean> {
  if (typeof window === "undefined") return Promise.resolve(false);
  if (window.Razorpay) return Promise.resolve(true);
  return new Promise((resolve) => {
    const existing = document.querySelector<HTMLScriptElement>('script[src="https://checkout.razorpay.com/v1/checkout.js"]');
    if (existing) {
      existing.addEventListener("load", () => resolve(Boolean(window.Razorpay)), { once: true });
      existing.addEventListener("error", () => resolve(false), { once: true });
      return;
    }
    const script = document.createElement("script");
    script.src = "https://checkout.razorpay.com/v1/checkout.js";
    script.async = true;
    script.onload = () => resolve(Boolean(window.Razorpay));
    script.onerror = () => resolve(false);
    document.body.appendChild(script);
  });
}

export const Route = createFileRoute("/pro")({
  head: () => pageMeta("Credits · Riffli", "Top up Riffli credits with no subscription and no expiry via UPI, cards, or netbanking."),
  component: Credits,
});

function Credits() {
  const { signIn } = useAuth();
  const account = useAccount();
  const refresh = useRefreshAccount();
  const [busy, setBusy] = useState<CreditPack | null>(null);
  const [cur, setCur] = useState<"INR" | "USD">("INR");

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    if (params.get("paid") === "1") {
      toast.success("Payment received! Updating your Riffli credits…");
      void refresh();
      const t1 = window.setTimeout(() => { void refresh(); }, 2500);
      const t2 = window.setTimeout(() => { void refresh(); }, 6000);
      return () => {
        clearTimeout(t1);
        clearTimeout(t2);
      };
    }
    const onVisible = () => {
      if (document.visibilityState === "visible") void refresh();
    };
    document.addEventListener("visibilitychange", onVisible);
    return () => document.removeEventListener("visibilitychange", onVisible);
  }, [refresh]);

  const buy = async (packId: CreditPack) => {
    const token = account.session?.access_token;
    if (!token) {
      toast("Sign in with Google to top up your credits.");
      await signIn();
      return;
    }

    setBusy(packId);
    haptic(25);
    try {
      const resp = await fetch("/api/razorpay-order", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          packId,
          currency: cur,
          channel: isAndroidApp() ? "android" : "web",
        }),
      });

      const data = (await resp.json().catch(() => ({}))) as {
        mode?: "link" | "checkout";
        checkoutUrl?: string;
        keyId?: string;
        orderId?: string;
        amount?: number;
        currency?: string;
        packName?: string;
        credits?: number;
        userEmail?: string;
        error?: string;
      };

      if (!resp.ok) {
        throw new Error(data.error || "Could not start Razorpay checkout");
      }

      // Android native UPI browser flow via Razorpay Payment Link
      if (data.mode === "link" && data.checkoutUrl) {
        if (isAndroidApp()) {
          await RiffNative.openBrowser({ url: data.checkoutUrl });
          toast("Complete payment in browser — credits arrive automatically.");
        } else {
          window.location.href = data.checkoutUrl;
        }
        setBusy(null);
        return;
      }

      // Web (and fallback) Razorpay Standard Checkout modal
      if (!data.keyId || !data.orderId || !data.amount || !data.currency) {
        throw new Error(data.error || "Incomplete payment order received");
      }

      const loaded = await loadRazorpayScript();
      if (!loaded || !window.Razorpay) {
        throw new Error("Could not load Razorpay Checkout. Check your internet connection.");
      }

      const rzp = new window.Razorpay({
        key: data.keyId,
        amount: data.amount,
        currency: data.currency,
        name: "Riffli",
        description: `${data.packName || "Credit Pack"} (${data.credits || 0} credits)`,
        order_id: data.orderId,
        prefill: data.userEmail ? { email: data.userEmail } : undefined,
        theme: { color: "#FF5A4E" },
        handler: async (payment) => {
          try {
            const verifyResp = await fetch("/api/razorpay-verify", {
              method: "POST",
              headers: {
                "Content-Type": "application/json",
                Authorization: `Bearer ${token}`,
              },
              body: JSON.stringify({
                razorpay_order_id: payment.razorpay_order_id,
                razorpay_payment_id: payment.razorpay_payment_id,
                razorpay_signature: payment.razorpay_signature,
              }),
            });
            const verifyData = (await verifyResp.json().catch(() => ({}))) as {
              ok?: boolean;
              creditsAdded?: number;
              balance?: number;
              error?: string;
            };
            if (!verifyResp.ok || !verifyData.ok) {
              throw new Error(verifyData.error || "Payment verification pending — credits will sync shortly.");
            }
            toast.success(`Payment successful! Your balance is now ${verifyData.balance ?? ""} credits.`);
            await refresh();
          } catch (verifyErr) {
            toast(verifyErr instanceof Error ? verifyErr.message : "Payment received — syncing credits shortly.");
            void refresh();
          } finally {
            setBusy(null);
          }
        },
        modal: {
          ondismiss: () => {
            setBusy(null);
          },
        },
      });

      rzp.on("payment.failed", (failed) => {
        toast.error(failed.error?.description || "Payment failed. No amount was deducted.");
        setBusy(null);
      });

      rzp.open();
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not start payment");
      setBusy(null);
    }
  };

  const isSignedIn = Boolean(account.session?.access_token);

  return (
    <main className="mx-auto min-h-dvh max-w-md bg-background px-5 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-[max(env(safe-area-inset-top),1rem)]">
      <div className="flex items-center justify-between">
        <div>
          <p className="section-label mb-0">RIFFLI WALLET</p>
          <h1 className="font-display text-3xl font-extrabold">Credits, not commitments.</h1>
        </div>
        <Link to="/" aria-label="Close" className="press grid size-10 place-items-center rounded-full bg-muted">
          <X className="size-5" />
        </Link>
      </div>

      <div className="relative mt-6 overflow-hidden rounded-[26px] bg-butter p-5">
        <Riff mood="pro" size={90} className="absolute -right-1 -top-2" />
        <p className="text-sm font-extrabold text-warm-foreground">YOUR BALANCE</p>
        {isSignedIn ? (
          <>
            <p className="mt-1 font-display text-5xl font-extrabold">{account.data?.balance ?? 0}</p>
            <p className="font-bold text-warm-foreground">credits ready</p>
          </>
        ) : (
          <>
            <p className="mt-1 font-display text-3xl font-extrabold">Sign in to top up</p>
            <p className="text-sm font-bold text-warm-foreground">New accounts start with 20 free credits</p>
          </>
        )}
        <div className="mt-4 flex flex-wrap gap-2 text-xs font-extrabold">
          <span className="flex items-center gap-1 rounded-full bg-card/70 px-3 py-1.5"><Infinity className="size-3.5" />Never expire</span>
          <span className="rounded-full bg-card/70 px-3 py-1.5">1 credit / Reply or Assistant</span>
        </div>
      </div>

      <div className="mt-7 flex items-center justify-between">
        <h2 className="section-label mb-0">Choose a top-up</h2>
        <div className="flex rounded-full bg-muted p-1 text-xs font-black">
          {(["INR", "USD"] as const).map((c) => (
            <button
              key={c}
              type="button"
              onClick={() => setCur(c)}
              className={`rounded-full px-3 py-1 ${cur === c ? "bg-card shadow-sm" : "text-muted-foreground"}`}
            >
              {c}
            </button>
          ))}
        </div>
      </div>

      <div className="mt-3 space-y-3">
        {CREDIT_PACKS.map((pack, i) => (
          <article key={pack.id} className={`card-soft relative rounded-[22px] p-4 ${i === 1 ? "border-primary" : ""}`}>
            {i === 1 && (
              <span className="absolute right-4 top-0 -translate-y-1/2 rounded-full bg-primary px-3 py-1 text-xs font-black text-primary-foreground">
                BEST VALUE
              </span>
            )}
            <div className="flex items-center gap-3">
              <span className="grid size-12 place-items-center rounded-2xl bg-secondary">
                <Coins className="size-6 text-secondary-foreground" />
              </span>
              <div className="flex-1">
                <p className="text-lg font-black">{pack.credits} credits</p>
                <p className="text-xs font-semibold text-muted-foreground">{pack.name} · {pack.note}</p>
              </div>
              <p className="text-2xl font-black">
                {cur === "INR" ? `₹${pack.price}` : `$${pack.usd}`}
              </p>
            </div>
            <Button
              variant="ghost"
              disabled={!!busy}
              onClick={() => buy(pack.id)}
              className="btn-3d mt-3 h-12 w-full rounded-2xl font-black"
            >
              {busy === pack.id
                ? "Opening Razorpay checkout…"
                : `Buy ${pack.credits} credits · ${cur === "INR" ? `₹${pack.price}` : `$${pack.usd}`}`}
            </Button>
          </article>
        ))}
      </div>

      <div className="mt-5 rounded-2xl border border-border bg-accent/70 p-4">
        <p className="flex items-center gap-2 font-extrabold text-accent-foreground">
          <ShieldCheck className="size-5" />Fair-use promise
        </p>
        <div className="mt-2 space-y-1 text-sm font-semibold text-muted-foreground">
          <p className="flex gap-2"><Check className="size-4 shrink-0" />1 credit per Reply or Assistant generation.</p>
          <p className="flex gap-2"><Check className="size-4 shrink-0" />Failed requests are automatically refunded.</p>
          <p className="flex gap-2"><Check className="size-4 shrink-0" />Credits add instantly after Razorpay confirmation.</p>
        </div>
      </div>

      <p className="mt-4 flex items-center justify-center gap-1.5 text-center text-xs font-bold text-muted-foreground">
        <Lock className="size-3.5" />
        Secured by Razorpay · UPI, Cards &amp; Netbanking · No subscription
      </p>

      <div className="mt-3 flex flex-wrap items-center justify-center gap-x-3 gap-y-1 text-xs font-semibold text-muted-foreground">
        <Link to="/terms" className="underline underline-offset-2">Terms &amp; Refund Policy</Link>
        <span>·</span>
        <Link to="/privacy" className="underline underline-offset-2">Privacy Policy</Link>
        <span>·</span>
        <a href="mailto:rr3084202@gmail.com" className="underline underline-offset-2">Support</a>
      </div>
    </main>
  );
}
