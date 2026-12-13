import { createFileRoute, Link } from "@tanstack/react-router";
import { ChevronLeft, FileText } from "lucide-react";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/terms")({
  head: () =>
    pageMeta(
      "Terms, Refunds & Accessibility disclosure · Riffli",
      "Riffli's terms of use, Google Play credit purchases, refund policy, support contact, and Android Accessibility disclosure.",
    ),
  component: Terms,
});

function Terms() {
  return (
    <main className="mx-auto min-h-dvh max-w-md bg-background px-5 pb-12 pt-[max(env(safe-area-inset-top),1rem)]">
      <Link to="/you" className="inline-flex items-center gap-1 text-sm font-extrabold text-muted-foreground">
        <ChevronLeft className="size-4" />
        Settings
      </Link>
      <FileText className="mt-7 size-9 text-primary" />
      <h1 className="mt-3 font-display text-3xl font-extrabold">Terms &amp; Refund Policy</h1>
      <p className="mt-1 text-xs font-bold text-muted-foreground">Updated 13 December 2026</p>
      <div className="mt-6 space-y-4 text-[15px] font-medium leading-relaxed text-muted-foreground [&_h2]:pt-3 [&_h2]:font-display [&_h2]:text-xl [&_h2]:font-extrabold [&_h2]:text-foreground">
        <p>
          By using Riffli, you agree to these terms. You must be legally able to use the service and comply with the rules of the apps and people you communicate with.
        </p>

        <h2>AI suggestions need your judgement</h2>
        <p>
          AI can misunderstand context or produce inaccurate, inappropriate or incomplete output. Review every reply, translation, summary and recommendation before relying on it. Riffli does not provide legal, medical, financial or mental-health professional advice.
        </p>

        <h2>You remain in control</h2>
        <p>
          You decide what to submit, which answer to use and whether to send it. Riffli inserts selected text only where supported and never presses Send for you. Do not use Riffli for harassment, scams, impersonation, coercion, unlawful surveillance or manipulation.
        </p>

        <h2>Credits &amp; Payments</h2>
        <p>
          New accounts receive 20 welcome credits. Additional credit packs (Starter Pack: 150 credits for ₹99 / $1.49; Pro Pack: 500 credits for ₹299 / $3.99) are one-time purchases processed securely via Google Play Billing with no recurring subscription. Purchased credits never expire. Each successful Reply or Assistant generation uses 1 credit; failed generations are automatically refunded to your credit balance.
        </p>

        <h2>Refund &amp; Cancellation Policy</h2>
        <p>
          Credit packs are digital goods delivered instantly upon Google Play payment confirmation. Because there are no recurring subscriptions, no cancellation is needed. If your payment was debited but credits were not added, or if you experienced a duplicate charge, contact us within 7 days of the transaction with your Google Play Order ID and registered email — verified failed or duplicate charges are refunded in accordance with Google Play refund policies.
        </p>

        <h2>Prominent Accessibility disclosure</h2>
        <p>
          If you enable it, Riffli&apos;s Android Accessibility Service reads only the visible screen when you explicitly tap the floating Riff bubble. It uses that visible content to answer, summarize, explain or draft a reply. When you select a reply, it may insert that text into the active editable field. It never sends automatically, never reads password fields and does not capture your screen continuously for upload.
        </p>

        <h2>Third-party apps</h2>
        <p>
          WhatsApp, Instagram, Google, ChatGPT, Chrome and other names belong to their owners. Riffli is independent and is not endorsed by them. Availability of screen reading or text insertion varies by app, device and Android version.
        </p>

        <h2>Contact &amp; Support</h2>
        <p>
          For billing questions, refund requests, or technical support, email{" "}
          <a href="mailto:rr3084202@gmail.com" className="font-bold text-foreground underline underline-offset-2">
            rr3084202@gmail.com
          </a>
          . We typically respond within 24–48 business hours.
        </p>
      </div>
    </main>
  );
}
