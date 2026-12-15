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
      <Link to="/you" className="inline-flex items-center gap-1 text-sm font-extrabold text-muted-foreground">
        <ChevronLeft className="size-4" />
        Settings
      </Link>
      <div className="mt-4 flex items-center gap-2.5">
        <span className="grid size-10 place-items-center rounded-2xl bg-primary/10 text-primary">
          <ShieldCheck className="size-5" />
        </span>
        <div>
          <h1 className="font-display text-2xl font-black">Privacy Policy</h1>
          <p className="text-xs font-bold text-muted-foreground">Updated 15 December 2026</p>
        </div>
      </div>

      <article className="mt-6 space-y-5 text-sm font-semibold leading-relaxed text-muted-foreground">
        <p>
          Riffli helps you understand screens, draft natural replies, and perform hands-free voice or text actions on your Android device. This policy explains what is stored, what is processed transiently, and the controls you have.
        </p>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Your account</h2>
          <p className="mt-1">
            Google sign-in provides your account ID, name, email and profile photo. We store these to identify your account and restore your data after reinstall or a device change. Riffli never receives your Google password.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Data saved to your account</h2>
          <p className="mt-1">
            Your onboarding preferences, language and writing controls, saved replies, contact roles/goals/notes, app controls, credit balance and credit transaction history are saved privately. Access rules restrict each record to its owner.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Chats, screenshots and screen text</h2>
          <p className="mt-1">
            Text or screenshots you submit in the app—and visible screen text captured only after you tap the Android bubble or speak a command—are sent transiently to Riffli's AI service to produce your requested result. Riffli does not retain raw screen recordings, screenshots, or voice audio.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Microphone and voice commands</h2>
          <p className="mt-1">
            If you grant optional Microphone permission for Assistant Mode, Riffli listens only when you tap the floating Assistant bubble to convert your spoken command into text on-device. Raw audio is never uploaded, stored, or used for advertising.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Android Accessibility &amp; safety filters</h2>
          <p className="mt-1">
            Accessibility is used only for user-requested visible-screen understanding, inserting a reply you select into an editable field, or executing hands-free steps you command. Riffli never sends messages automatically, never bypasses CAPTCHAs, and automatically pauses on 18+/adult content, banking/UPI apps, password fields, and OTP screens. You can revoke Accessibility, overlay, microphone, and notification permissions anytime in Android Settings.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Credits and Google Play purchases</h2>
          <p className="mt-1">
            Reply Mode uses 1 credit per generation, while Assistant Mode uses 1 to 3 credits depending on task complexity (quick action vs. post/email/search vs. deep research/analysis/creation). Failed or safety-paused generations are automatically refunded. Optional one-time credit top-ups are processed securely through Google Play Billing; Riffli never sees or stores your card or UPI details.
          </p>
        </section>

        <section>
          <h2 className="text-base font-extrabold text-foreground">Account deletion &amp; your controls</h2>
          <p className="mt-1">
            You can permanently delete your Riffli account and all associated cloud data anytime directly inside the app under <strong className="text-foreground">You → Delete account</strong>. You can also delete saved replies, contacts, reset personalisation, disable app bubbles, revoke Android permissions, and sign out at any time.
          </p>
        </section>
      </article>
    </main>
  );
}
