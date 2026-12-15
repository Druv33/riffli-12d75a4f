import { createFileRoute, Link } from "@tanstack/react-router";
import { ChevronLeft, FileText } from "lucide-react";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/terms")({
  head: () =>
    pageMeta(
      "Terms, Refunds & Accessibility disclosure · Riffli",
      "Riffli's terms of use, Google Play credit purchases, task-based Assistant credits, refund policy, support contact, and Android Accessibility disclosure.",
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
      <p className="mt-1 text-xs font-bold text-muted-foreground">Updated 15 December 2026</p>
      <div className="mt-6 space-y-4 text-[15px] font-medium leading-relaxed text-muted-foreground [&_h2]:pt-3 [&_h2]:font-display [&_h2]:text-xl [&_h2]:font-extrabold [&_h2]:text-foreground">
        <p>
          By using Riffli, you agree to these terms. You must be legally able to use the service and comply with the rules of the apps and people you communicate with.
        </p>

        <h2>AI suggestions need your judgement</h2>
        <p>
          AI can misunderstand context or produce inaccurate, inappropriate or incomplete output. Review every reply, post, email, translation, summary and recommendation before relying on it. Riffli does not provide legal, medical, financial or mental-health professional advice.
        </p>

        <h2>You remain in control &amp; safety filters</h2>
        <p>
          You decide what to ask, which answer to use, and when to send it. Riffli inserts selected text only where supported, never presses Send on messages, DMs, emails, or comments without your tap, and never bypasses CAPTCHAs. For user safety, Assistant Mode automatically pauses on 18+/adult content, banking/UPI apps, password fields, and OTP screens. Do not use Riffli for harassment, scams, impersonation, coercion, unlawful surveillance or manipulation.
        </p>

        <h2>Credits &amp; Payments</h2>
        <p>
          New accounts receive 20 welcome credits. Additional credit packs (Starter Pack: 150 credits; Pro Pack: 500 credits) are one-time purchases priced in your local currency through Google Play Billing with no recurring subscription. Purchased credits never expire.
        </p>
        <p>
          <strong>Reply Mode</strong> always uses <strong>1 credit</strong> per generation. <strong>Assistant Mode</strong> uses <strong>1 to 3 credits</strong> depending on task complexity: <strong>1 credit</strong> for quick on-screen actions or brief answers; <strong>2 credits</strong> for writing posts, emails, summaries, translations, or web searches; and <strong>3 credits</strong> for deep research, multi-frame analysis, data extraction, or multi-step setup and creation tasks. Failed or safety-paused requests are automatically refunded in full.
        </p>

        <h2>Refund &amp; Cancellation Policy</h2>
        <p>
          Credit packs are digital goods delivered instantly upon Google Play payment confirmation. Because there are no recurring subscriptions, no cancellation is needed. If your payment was debited but credits were not added, or if you experienced a duplicate charge, contact us within 7 days of the transaction with your Google Play Order ID and registered email — verified failed or duplicate charges are refunded in accordance with Google Play refund policies.
        </p>

        <h2>Prominent Accessibility &amp; Microphone disclosure</h2>
        <p>
          If you enable Accessibility, Riffli&apos;s Android Accessibility Service reads only the visible screen when you explicitly activate the floating Riff bubble. It uses that visible content to draft replies, insert your selected reply, or execute hands-free Assistant steps you request. If you grant optional Microphone permission, Riffli listens only when you tap the Assistant bubble to convert your spoken command into text on-device. Riffli never sends messages automatically, never reads password fields, never captures continuous background screen recordings, and never stores raw voice audio.
        </p>

        <h2>Third-party apps</h2>
        <p>
          WhatsApp, Instagram, Google, Spotify, Chrome and other names belong to their owners. Riffli is independent and is not endorsed by them. Availability of screen reading, voice recognition, or text insertion varies by app, device and Android version.
        </p>

        <h2>Contact &amp; Support</h2>
        <p>
          For billing questions, refund requests, account deletion help, or technical support, email{" "}
          <a href="mailto:rr3084202@gmail.com" className="font-bold text-foreground underline underline-offset-2">
            rr3084202@gmail.com
          </a>
          . We typically respond within 24–48 business hours.
        </p>
      </div>
    </main>
  );
}
