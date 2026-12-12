import { createFileRoute, Link } from "@tanstack/react-router";
import { ChevronLeft, FileText } from "lucide-react";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/terms")({
  head: () =>
    pageMeta(
      "Terms & Accessibility disclosure · Riffli",
      "Riffli's terms for AI suggestions, demo credits, user review, acceptable use and Android Accessibility.",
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
      <h1 className="mt-3 font-display text-3xl font-extrabold">Terms of Use</h1>
      <p className="mt-1 text-xs font-bold text-muted-foreground">Updated 12 December 2026</p>
      <div className="mt-6 space-y-4 text-[15px] font-medium leading-relaxed text-muted-foreground [&_h2]:pt-3 [&_h2]:font-display [&_h2]:text-xl [&_h2]:font-extrabold [&_h2]:text-foreground">
        <p>
          By using Riffli, you agree to these terms. You must be legally able to use the service and
          comply with the rules of the apps and people you communicate with.
        </p>
        <h2>AI suggestions need your judgement</h2>
        <p>
          AI can misunderstand context or produce inaccurate, inappropriate or incomplete output.
          Review every reply, translation, summary and recommendation before relying on it. Riffli
          does not provide legal, medical, financial or mental-health professional advice.
        </p>
        <h2>You remain in control</h2>
        <p>
          You decide what to submit, which answer to use and whether to send it. Riffli inserts
          selected text only where supported and never presses Send for you. Do not use Riffli for
          harassment, scams, impersonation, coercion, unlawful surveillance or manipulation.
        </p>
        <h2>Credits</h2>
        <p>
          New accounts receive 20 demo welcome credits. Successful AI generations and regenerations
          consume one credit each; failed requests are refunded. Demo top-ups are free product
          demonstrations, not purchases, subscriptions or refundable financial instruments. Pricing
          and rules may change before real payments launch.
        </p>
        <h2>Prominent Accessibility disclosure</h2>
        <p>
          If you enable it, Riffli's Android Accessibility Service reads only the visible screen
          when you explicitly tap the floating Riff bubble. It detects enabled apps and can use
          visible text and up to four screen images to answer questions and draft replies. Album
          review ranks selected local files. A dating swipe requires your action for each profile.
          Direct commands can navigate, launch apps or media, like posts and scroll until stopped.
          When you select a reply, it may insert that text into the active editable field. It never
          sends automatically, never reads password fields and does not capture your screen
          continuously for upload.
        </p>
        <h2>Third-party apps</h2>
        <p>
          WhatsApp, Instagram, Google, ChatGPT, Chrome and other names belong to their owners.
          Riffli is independent and is not endorsed by them. Availability of screen reading or text
          insertion varies by app, device and Android version.
        </p>
        <h2>Service changes</h2>
        <p>
          Features may change as Riffli improves. We may limit abusive or unlawful use to protect
          users and the service. These terms do not promise uninterrupted availability or perfect
          compatibility.
        </p>
      </div>
    </main>
  );
}
