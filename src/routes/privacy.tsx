import { createFileRoute, Link } from "@tanstack/react-router";
import { ChevronLeft, ShieldCheck } from "lucide-react";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/privacy")({
  head: () =>
    pageMeta(
      "Privacy Policy · Riffli",
      "How Riffli handles your Google account, credits, preferences, saved replies, contact memory and visible screen content.",
    ),
  component: Privacy,
});
function Privacy() {
  return (
    <Legal title="Privacy Policy" updated="12 December 2026">
      <p>
        Riffli helps you understand screens and draft responses. This policy explains what is
        stored, what is processed temporarily, and the controls you have.
      </p>
      <h2>Your account</h2>
      <p>
        Google sign-in provides your account ID, name, email and profile photo. We store these to
        identify your account and restore your data after reinstall or a device change. Riffli does
        not receive your Google password.
      </p>
      <h2>Data saved to your account</h2>
      <p>
        Your onboarding preferences, language and writing controls, saved replies, contact
        roles/goals/notes, app controls, credit balance and credit transaction history are saved
        privately. Access rules restrict each record to its owner.
      </p>
      <h2>Chats, screenshots and screen text</h2>
      <p>
        Cloud generation transmits your request and relevant visible text or screenshots to Riffli’s
        AI service. Assistant can use recent turns from the open panel. A visual review may capture
        up to four views. Explicit web research sends only your typed query and language to the
        search service. Album review analyzes files you choose on this device. Folder scans never
        upload or delete originals. Choosing AI compare sends the selected previews and your goal to
        cloud AI after confirmation. Saved dating interests stay on this phone and are included only
        in dating assistance requests. App discovery uses local package names and labels. Only
        controls you save sync to your account. Riffli checks your account and credits online.
        Bookmarks save the selected answer to your account. Riffli does not intentionally retain raw
        chat or screenshot content as conversation history. Avoid passwords, payment PINs, private
        keys and unnecessary sensitive information.
      </p>
      <h2>Android Accessibility</h2>
      <p>
        Accessibility identifies enabled apps, reads content on request and handles commands such as
        scrolling, navigation, opening media or inserting drafts. Riffli never sends messages
        automatically, never reads passwords and does not continuously upload your screen. You can
        revoke Accessibility, overlay and notification permissions anytime in Android Settings.
      </p>
      <h2>Credits and demo payments</h2>
      <p>
        Every successful AI generation or regeneration consumes one credit. Failed generations are
        automatically refunded. Current top-ups are demonstrations: no real payment is collected and
        no financial card details are requested or stored.
      </p>
      <h2>Sharing and security</h2>
      <p>
        We do not sell your personal data. AI processing is used only to provide the feature you
        requested. Account records use authenticated, owner-scoped access. No online service can
        guarantee absolute security, so keep your Google account protected.
      </p>
      <h2>Your controls</h2>
      <p>
        You can delete saved replies, reset personalisation, disable app bubbles, revoke Android
        permissions and sign out. To request account deletion or privacy help, contact the developer
        listed on Riffli's official store listing.
      </p>
    </Legal>
  );
}
function Legal({
  title,
  updated,
  children,
}: {
  title: string;
  updated: string;
  children: React.ReactNode;
}) {
  return (
    <main className="mx-auto min-h-dvh max-w-md bg-background px-5 pb-12 pt-[max(env(safe-area-inset-top),1rem)]">
      <Link
        to="/you"
        className="inline-flex items-center gap-1 text-sm font-extrabold text-muted-foreground"
      >
        <ChevronLeft className="size-4" />
        Settings
      </Link>
      <ShieldCheck className="mt-7 size-9 text-primary" />
      <h1 className="mt-3 font-display text-3xl font-extrabold">{title}</h1>
      <p className="mt-1 text-xs font-bold text-muted-foreground">Updated {updated}</p>
      <div className="legal-copy mt-6 space-y-4 text-[15px] font-medium leading-relaxed text-muted-foreground [&_h2]:pt-3 [&_h2]:font-display [&_h2]:text-xl [&_h2]:font-extrabold [&_h2]:text-foreground">
        {children}
      </div>
    </main>
  );
}
