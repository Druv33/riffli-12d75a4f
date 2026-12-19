import { createFileRoute, Link } from "@tanstack/react-router";
import { ChevronLeft, ShieldCheck } from "lucide-react";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/privacy")({
  head: () =>
    pageMeta(
      "Privacy Policy · Riffli",
      "How Riffli handles your Google sign-in, credits, microphone voice commands, Accessibility screen reading, 18+/sensitive safety filters and account deletion.",
    ),
  component: Privacy,
});

function Privacy() {
  return (
    <main className="mx-auto min-h-dvh max-w-md bg-background px-5 pb-12 pt-[max(env(safe-area-inset-top),1rem)]">
      <Link
        to="/you"
        className="inline-flex items-center gap-1 text-sm font-extrabold text-muted-foreground"
      >
        <ChevronLeft className="size-4" />
        Settings
      </Link>
      <div className="mt-4 flex items-center gap-2.5">
        <span className="grid size-10 place-items-center rounded-2xl bg-primary/10 text-primary">
          <ShieldCheck className="size-5" />
        </span>
        <div>
          <h1 className="font-display text-2xl font-black">Privacy Policy</h1>
          <p className="text-xs font-bold text-muted-foreground">Updated 19 December 2026</p>
        </div>
      </div>

      <article className="mt-6 space-y-5 text-sm font-semibold leading-relaxed text-muted-foreground">
        <p>
          Riffli helps you understand screens, draft natural replies, and perform hands-free voice
          or text actions on your Android device. This policy explains what is stored, what is
          processed transiently, and the controls you have.
        </p>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Your account</h2>
          <p className="mt-1">
            Google sign-in provides your account ID, name, email and profile photo. We store these
            to identify your account and restore your data after reinstall or a device change.
            Riffli never receives your Google password.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Data saved to your account</h2>
          <p className="mt-1">
            Your onboarding preferences, language and writing controls, saved replies, contact
            roles/goals/notes, app controls, credit balance and credit transaction history are saved
            privately. Access rules restrict each record to its owner.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">
            Chats, screenshots and screen text
          </h2>
          <p className="mt-1">
            On a request for screen help, Riffli can send visible text or a snapshot of the current
            app window, your selected photo and a short follow-up context through our server to
            Google Gemini. Explicit research requests may share a search query with external search
            services. Avoid sharing private information. The optional Share screen button requests a
            separate Android capture grant for one still. It may include notifications or another
            window if you share the entire display. You can discard the preview before sending. This
            feature captures no playback audio. Riffli keeps the current conversation context in
            memory and saves content when you choose Save or ask it to remember a preference. You
            can edit or delete preferences under Saved → People &amp; memory → Riff Memory.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">
            Microphone and voice commands
          </h2>
          <p className="mt-1">
            Tapping Mic starts one command through your Android speech service. Depending on your
            device settings, the service may process audio online. Interim words appear for review.
            Riffli acts on the final phrase. You can cancel before you finish speaking. If you
            choose hands-free mode, an Android microphone foreground service listens for “Hey Riff”
            locally while your floating assistant is active on enabled screens. A short command clip
            after detection may be sent for transcription through our server to Google Gemini. The
            microphone buffer is held in memory. Nearby voices can trigger a match. Some local
            navigation commands also work without the wake phrase when media is paused. Switching to
            Reply, locking or leaving enabled screens pauses audio capture. It can resume after
            unlocking on enabled screens, including your Home screen. Stop from the voice
            notification, type “stop listening” or turn off the bubble. An explicit shopping request
            can open an app, search and show matching items. An Add action requires a selection.
            Checkout and payment stay with you. Navigation shortcuts you explicitly teach are kept
            locally until forgotten, signed out or app data is cleared.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">
            Android Accessibility &amp; safety filters
          </h2>
          <p className="mt-1">
            Riffli checks the foreground app and controls to choose a bubble mode. It uses
            Accessibility for your requests to read messages, inspect supported screens, insert a
            draft, search, scroll, highlight, tap, hold, drag and navigate. A supported sequence
            acts on explicitly named apps and controls. While counting, local scroll events and
            visible labels help distinguish short videos. Riffli does not press Send on your behalf.
            For Gmail and WhatsApp, Riffli can provide draft text and the recipient you specify to
            the target app. You review the message and decide whether to send it. Sensitive-screen
            detection is imperfect. Disable access in Android Settings at any time.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">
            Credits and Google Play purchases
          </h2>
          <p className="mt-1">
            Reply generation costs 1 credit. Assistant and image generation cost 1 to 3 depending on
            the task. Voice input and local navigation have no separate charge on version 3.0.3.
            Hands-free listening and some ongoing tools need a positive balance. Failed generations
            trigger a refund request. Credit packs are one-time Google Play purchases.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">
            Account deletion &amp; your controls
          </h2>
          <p className="mt-1">
            You can permanently delete your Riffli account and all associated cloud data anytime
            directly inside the app under{" "}
            <strong className="text-foreground">You → Delete account</strong>. You can also delete
            saved replies, contacts, reset personalisation, disable app bubbles, revoke Android
            permissions, and sign out at any time.
          </p>
        </section>
      </article>
    </main>
  );
}
