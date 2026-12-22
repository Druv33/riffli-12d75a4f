import { playPrice } from "@/lib/play-price";
import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute, Link } from "@tanstack/react-router";
import { useCallback, useEffect, useState } from "react";
import { X, Check, Infinity as InfinityIcon, ShieldCheck, Lock } from "lucide-react";
import { Riff } from "@/components/Riff";
import { haptic } from "@/components/Shell";
import { CREDIT_PACKS, useAccount, useRefreshAccount, type CreditPack } from "@/lib/account";
import { useAuth } from "@/lib/auth";
import {
  PlayBilling,
  isAndroidApp,
  type PlayPurchaseResult,
  type PlayProductInfo,
} from "@/lib/native";
import { toast } from "sonner";

export const Route = createFileRoute("/pro")({
  head: () =>
    pageMeta(
      "Credits · Riffli",
      "Top up Riffli credits with no subscription and no expiry via Google Play.",
    ),
  component: Credits,
});

type CurrencyCode = "INR" | "USD";
const REGIONAL_PRICES: Record<CurrencyCode, Record<CreditPack, string>> = {
  INR: { mini: "₹29", starter: "₹99", pro: "₹299", power: "₹499" },
  USD: { mini: "$0.49", starter: "$1.49", pro: "$3.99", power: "$6.99" },
};
function detectLocalCurrency(): CurrencyCode {
  if (typeof window === "undefined") return "INR";
  const tz = Intl.DateTimeFormat().resolvedOptions().timeZone;
  return /^(Asia\/(Kolkata|Calcutta))$/.test(tz) || /-IN$/i.test(navigator.language)
    ? "INR"
    : "USD";
}
function Credits() {
  const { signIn } = useAuth();
  const account = useAccount();
  const refresh = useRefreshAccount();
  const [busy, setBusy] = useState<CreditPack | null>(null);
  const [cur, setCur] = useState<CurrencyCode>("INR");
  useEffect(() => setCur(detectLocalCurrency()), []);
  const [playPrices, setPlayPrices] = useState<Record<string, PlayProductInfo>>({});

  const verifyAndConsume = useCallback(
    async (purchase: PlayPurchaseResult, token: string, silent = false) => {
      const resp = await fetch("/api/play-billing-verify", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({
          productId: purchase.productId,
          purchaseToken: purchase.purchaseToken,
          orderId: purchase.orderId || "",
          packageName: purchase.packageName || "com.savageselfe.app",
        }),
      });
      const data = (await resp.json().catch(() => ({}))) as {
        ok?: boolean;
        duplicate?: boolean;
        creditsAdded?: number;
        balance?: number;
        error?: string;
      };
      if (!resp.ok || !data.ok) {
        throw new Error(data.error || "Could not verify Google Play purchase.");
      }

      // Consume the one-time purchase so the user can buy the same pack again later
      try {
        await PlayBilling.consumePurchase({ purchaseToken: purchase.purchaseToken });
      } catch {
        // Non-fatal: will retry on next screen visit
      }

      await refresh();
      if (!silent) {
        toast.success(`Purchase complete! Your balance is now ${data.balance ?? ""} credits.`);
      } else if (!data.duplicate && data.creditsAdded) {
        toast.success(`Synced ${data.creditsAdded} credits from your Google Play purchase.`);
      }
    },
    [refresh],
  );

  // Load the catalog once. Account changes should only restart purchase recovery.
  useEffect(() => {
    if (!isAndroidApp()) return;
    let active = true;
    const ids = CREDIT_PACKS.map((p) => p.playProductId);

    PlayBilling.getProducts({ productIds: ids })
      .then(({ products }) => {
        if (!active || !products) return;
        const map: Record<string, PlayProductInfo> = {};
        for (const p of products) {
          if (p.productId && p.formattedPrice) {
            map[p.productId] = p;
          }
        }
        setPlayPrices(map);
      })
      .catch(() => {
        // Fallback to auto-detected regional currency if running outside Play Store
      });

    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!isAndroidApp()) return;
    let active = true;
    const token = account.session?.access_token;
    if (token) {
      PlayBilling.getPendingPurchases()
        .then(async ({ purchases }) => {
          if (!active || !purchases?.length) return;
          for (const p of purchases) {
            if (!active) break;
            if (p.purchaseToken && p.productId) {
              try {
                await verifyAndConsume(p, token, true);
              } catch {
                // Retry on next open
              }
            }
          }
        })
        .catch(() => {});
    }

    return () => {
      active = false;
    };
  }, [account.session?.access_token, verifyAndConsume]);

  const buy = async (packId: CreditPack) => {
    const token = account.session?.access_token;
    const userId = account.session?.user?.id;
    if (!token || !userId) {
      toast("Sign in with Google to top up your credits.");
      await signIn();
      return;
    }

    if (!isAndroidApp()) {
      toast("Open Riffli on Android (Google Play) to purchase credit packs.");
      return;
    }

    const pack = CREDIT_PACKS.find((p) => p.id === packId);
    if (!pack) return;

    setBusy(packId);
    haptic(25);
    try {
      const { products } = await PlayBilling.getProducts({ productIds: [pack.playProductId] });
      const fresh = products.find((it) => it.productId === pack.playProductId);
      if (!fresh?.formattedPrice)
        throw new Error("Price unavailable. Reopen Google Play and try again.");
      setPlayPrices((old) => ({ ...old, [pack.playProductId]: fresh }));
      const previous = playPrices[pack.playProductId]?.formattedPrice;
      const price = playPrice(fresh, REGIONAL_PRICES.INR[pack.id], REGIONAL_PRICES[cur][pack.id]);
      if (price.mismatch || previous !== fresh.formattedPrice) {
        const notice = price.mismatch ? "India list price " + price.list + ". " : "";
        if (
          !window.confirm(
            notice +
              "Google Play is quoting " +
              fresh.formattedPrice +
              " for " +
              pack.credits +
              " credits. Continue to checkout?",
          )
        )
          return;
      }
      const purchase = await PlayBilling.purchase({
        expectedPrice: fresh.formattedPrice,
        productId: pack.playProductId,
        obfuscatedAccountId: userId,
      });

      await verifyAndConsume(purchase, token, false);
    } catch (e) {
      const msg = e instanceof Error ? e.message : String(e || "");
      if (msg.includes("USER_CANCELED")) {
        // User dismissed Google Play sheet cleanly
      } else if (msg.includes("PURCHASE_PENDING")) {
        toast(
          "Payment pending in Google Play. Credits will be added automatically once completed.",
        );
      } else if (msg.includes("ITEM_ALREADY_OWNED")) {
        toast("Syncing your previous Google Play purchase…");
        try {
          const { purchases } = await PlayBilling.getPendingPurchases();
          for (const p of purchases || []) {
            if (p.productId === pack.playProductId && p.purchaseToken) {
              await verifyAndConsume(p, token, false);
            }
          }
        } catch {
          toast.error("Please reopen this page to finish syncing your purchase.");
        }
      } else if (
        msg.includes("(5)") ||
        msg.includes("DEVELOPER_ERROR") ||
        msg.includes("not configured for billing")
      ) {
        toast.error(
          "Install this version from Google Play (Internal Testing or Store) to complete purchases.",
        );
      } else {
        toast.error(msg || "Could not complete Google Play purchase.");
      }
    } finally {
      setBusy(null);
    }
  };

  const isSignedIn = Boolean(account.session?.access_token);
  const hasLivePlayPrices = Object.keys(playPrices).length > 0;

  return (
    <main className="mx-auto min-h-dvh max-w-md bg-background px-5 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-[max(env(safe-area-inset-top),1rem)]">
      <div className="flex items-center justify-between">
        <div>
          <p className="section-label mb-0">RIFFLI WALLET</p>
          <h1 className="font-display text-3xl font-extrabold">Top up your credits</h1>
        </div>
        <Link
          to="/"
          aria-label="Close"
          className="press grid size-10 place-items-center rounded-full bg-muted"
        >
          <X className="size-5" />
        </Link>
      </div>

      <div className="relative mt-6 overflow-hidden rounded-[26px] bg-butter p-5">
        <Riff mood="pro" size={90} className="absolute -right-1 -top-2" />
        <p className="text-sm font-extrabold text-warm-foreground">YOUR BALANCE</p>
        {isSignedIn ? (
          <>
            <p className="mt-1 font-display text-5xl font-extrabold">
              {account.data?.balance ?? 0}
            </p>
            <p className="font-bold text-warm-foreground">credits ready</p>
          </>
        ) : (
          <>
            <p className="mt-1 font-display text-3xl font-extrabold">Sign in to top up</p>
            <p className="text-sm font-bold text-warm-foreground">
              New accounts start with 5 free credits
            </p>
          </>
        )}
        <div className="mt-4 flex flex-wrap gap-2 text-xs font-extrabold">
          <span className="flex items-center gap-1 rounded-full bg-card/70 px-3 py-1.5">
            <InfinityIcon className="size-3.5" />
            Never expire
          </span>
          <span className="rounded-full bg-card/70 px-3 py-1.5">3 replies · 1 credit</span>
        </div>
      </div>

      <div className="mt-7 flex items-center justify-between">
        <h2 className="section-label mb-0">Choose a top-up</h2>
        {!hasLivePlayPrices && (
          <div className="flex rounded-full bg-muted p-1 text-xs font-black">
            {(["INR", "USD"] as const).map((c) => (
              <button
                key={c}
                type="button"
                onClick={() => setCur(c)}
                className={`rounded-full px-3 py-1 transition-all ${cur === c ? "bg-card text-[#D94A27] shadow-sm" : "text-muted-foreground"}`}
              >
                {c}
              </button>
            ))}
          </div>
        )}
      </div>

      <div className="mt-4 space-y-5">
        {CREDIT_PACKS.map((pack) => {
          const fallbackPrice = REGIONAL_PRICES[cur][pack.id];
          const {
            list: displayPrice,
            checkout,
            mismatch,
          } = playPrice(
            playPrices[pack.playProductId],
            REGIONAL_PRICES.INR[pack.id],
            fallbackPrice,
          );
          return (
            <article
              key={pack.id}
              className={`card-soft relative rounded-[22px] p-4 ${pack.badge ? "border-primary" : ""}`}
            >
              {pack.badge && (
                <span className="absolute right-4 top-0 -translate-y-1/2 rounded-full bg-primary px-3 py-1 text-xs font-black text-primary-foreground">
                  {pack.badge}
                </span>
              )}
              <div className="flex items-center gap-3">
                <img
                  src={"/packs/" + pack.playProductId + ".png"}
                  width="56"
                  height="56"
                  className="size-14 rounded-2xl"
                  alt=""
                />
                <div className="flex-1">
                  <p className="text-lg font-black">{pack.credits} credits</p>
                  <p className="text-xs font-semibold text-muted-foreground">
                    {pack.name} · {pack.note}
                  </p>
                </div>
                <div className="text-right">
                  {mismatch && (
                    <span className="block text-xs font-semibold">India list price</span>
                  )}
                  <p className="text-2xl font-black">{displayPrice}</p>
                </div>
              </div>
              {mismatch && (
                <p className="mt-2 text-sm font-semibold">
                  Google Play currently quotes {checkout}. Check this price before buying.
                </p>
              )}
              <Button
                variant="ghost"
                disabled={!!busy}
                onClick={() => buy(pack.id)}
                className="btn-3d mt-3 h-12 w-full rounded-2xl font-black"
              >
                {busy === pack.id
                  ? "Opening Google Play…"
                  : mismatch
                    ? "Review Play price · " + checkout
                    : `Buy ${pack.credits} credits · ${displayPrice}`}
              </Button>
            </article>
          );
        })}
      </div>

      <div className="mt-5 rounded-2xl border border-border bg-accent/70 p-4">
        <p className="flex items-center gap-2 font-extrabold text-accent-foreground">
          <ShieldCheck className="size-5" />
          Fair-use promise
        </p>
        <div className="mt-2 space-y-1 text-sm font-semibold text-muted-foreground">
          <p className="flex gap-2">
            <Check className="size-4 shrink-0" />
            Three replies cost 1 credit. Assistant answers cost 1–3 credits. Completed device commands cost 1 credit. Standard voice input adds no charge. Live costs 2 credits for up to 30 seconds. New tasks require credits.
          </p>
          <p className="flex gap-2">
            <Check className="size-4 shrink-0" />
            Failed requests are automatically refunded.
          </p>
          <p className="flex gap-2">
            <Check className="size-4 shrink-0" />
            Credits add instantly after Google Play confirmation.
          </p>
        </div>
      </div>

      <p className="mt-4 flex items-center justify-center gap-1.5 text-center text-xs font-bold text-muted-foreground">
        <Lock className="size-3.5" />
        Secured by Google Play · Local currency &amp; payment methods · No subscription
      </p>

      <div className="mt-3 flex flex-wrap items-center justify-center gap-x-3 gap-y-1 text-xs font-semibold text-muted-foreground">
        <Link to="/terms" className="underline underline-offset-2">
          Terms &amp; Refund Policy
        </Link>
        <span>·</span>
        <Link to="/privacy" className="underline underline-offset-2">
          Privacy Policy
        </Link>
        <span>·</span>
        <a href="mailto:rr3084202@gmail.com" className="underline underline-offset-2">
          Support
        </a>
      </div>
    </main>
  );
}
