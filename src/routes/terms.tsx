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
      <Link
        to="/you"
        className="inline-flex items-center gap-1 text-sm font-extrabold text-muted-foreground"
      >
        <ChevronLeft className="size-4" />
        Settings
      </Link>
      <FileText className="mt-7 size-9 text-primary" />
      <h1 className="mt-3 font-display text-3xl font-extrabold">Terms &amp; Refund Policy</h1>
      <p className="mt-1 text-xs font-bold text-muted-foreground">Updated 19 December 2026</p>
      <div className="mt-6 space-y-4 text-[15px] font-medium leading-relaxed text-muted-foreground [&_h2]:pt-3 [&_h2]:font-display [&_h2]:text-xl [&_h2]:font-extrabold [&_h2]:text-foreground">
        <p>
          By using Riffli, you agree to these terms. You must be legally able to use the service and
          comply with the rules of the apps and people you communicate with.
        </p>

        <h2>AI suggestions need your judgement</h2>
        <p>
          AI can misunderstand context or produce inaccurate, inappropriate or incomplete output.
          Review every reply, post, email, translation, summary and recommendation before relying on
          it. Riffli does not provide legal, medical, financial or mental-health professional
          advice.
        </p>

        <h2>You remain in control &amp; safety filters</h2>
        <p>
          You decide what to ask, which answer to use, and when to send it. Riffli inserts selected
          text only where supported, never presses Send on messages, DMs, emails, or comments
          without your tap, and never bypasses CAPTCHAs. For user safety, Assistant Mode
          automatically pauses on 18+/adult content, banking/UPI apps, password fields, and OTP
          screens. Do not use Riffli for harassment, scams, impersonation, coercion, unlawful
          surveillance or manipulation.
        </p>

        <h2>Credits &amp; Payments</h2>
        <p>
          New accounts receive 5 welcome credits. Mini adds 60 credits, Starter adds 150, Pro adds
          500 and Power adds 1,000. Each pack is a one-time purchase. Google Play displays the price
          in your currency. Purchased credits never expire.
        </p>
        <p>
          A set of <strong>three replies costs 1 credit</strong>. Regenerating starts another set.
          Assistant answers cost 1 to 3 credits depending on the task. A short answer typically
          costs 1 credit. A Gmail or WhatsApp draft costs 2 credits. Research or a complex analysis
          can cost 3. Image tools use 1 to 3 credits. A supported device command costs 1 credit on completion. Standard voice input adds no charge. A positive balance is required to start a task. Stop, clear and review stay available. A failed generation triggers a refund request.
        </p>

        <p>
          Optional Live costs 2 credits for one session of up to 30 seconds. Riffli reserves
          the credits before requesting a single-use connection token and requests a refund
          if it cannot issue the token. Once issued, the charge applies even if you stop early
          or the connection fails. Sessions never renew automatically.
        </p>

        <h2>Refund &amp; Cancellation Policy</h2>
        <p>
          Credit packs are digital goods delivered instantly upon Google Play payment confirmation.
          Because there are no recurring subscriptions, no cancellation is needed. If your payment
          was debited but credits were not added, or if you experienced a duplicate charge, contact
          us within 7 days of the transaction with your Google Play Order ID and registered email —
          verified failed or duplicate charges are refunded in accordance with Google Play refund
          policies.
        </p>

        <h2>Prominent Accessibility &amp; Microphone disclosure</h2>
        <p>
          Riffli checks the current app and available controls to display the floating assistant.
          User requests can read visible text, capture the current app window, insert drafts or
          trigger specific gestures. The optional Reel counter observes local feed changes. In a
          voice session, short clips can go to Gemini for transcription without a wake word. The
          microphone can stay active with the panel closed while the Assistant bubble is visible in enabled apps.
          Switching to Reply or locking stops it. Say “stop listening” or tap Stop in the notification. Voice +
          screen requests Android permission for one still and one spoken question. Review form
          entries, cart selections and drafts before continuing.
        </p>

        <p>
          With separate consent, Live streams your microphone and starting request to Google
          Gemini. During tasks, Android Accessibility can share visible controls and up to
          one screen image per second from enabled apps. Review each step before allowing
          a tap, gesture, drawing or draft. You handle final sending, posting and payments.
          Tap Stop or the bubble to end Live.
        </p>

        <h2>Third-party apps</h2>
        <p>
          WhatsApp, Instagram, Google, Spotify, Chrome and other names belong to their owners.
          Riffli is independent and is not endorsed by them. Availability of screen reading, voice
          recognition, or text insertion varies by app, device and Android version.
        </p>

        <h2>Contact &amp; Support</h2>
        <p>
          For billing questions, refund requests, account deletion help, or technical support, email{" "}
          <a
            href="mailto:rr3084202@gmail.com"
            className="font-bold text-foreground underline underline-offset-2"
          >
            rr3084202@gmail.com
          </a>
          . We typically respond within 24–48 business hours.
        </p>
      </div>
    </main>
  );
}
