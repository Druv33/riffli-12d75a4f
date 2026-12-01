import { createFileRoute, Link } from "@tanstack/react-router";
import { ArrowLeft, Smartphone, Github, Globe, ShieldCheck, ExternalLink } from "lucide-react";
import { Shell } from "@/components/Shell";
import { Button } from "@/components/ui/button";
import { Riff } from "@/components/Riff";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/android")({
  head: () => pageMeta("Android installation · Riffli", "Publish your Riffli remix, connect GitHub and install the Android APK with the floating assistant."),
  component: AndroidGuide,
});

const STEPS = [
  { Icon: Globe, title: "Publish your remix", text: "In Lovable, open Publish, choose Public and publish this project. Copy the new published .lovable.app URL — not the editor preview or the original project's URL." },
  { Icon: Github, title: "Connect a new GitHub repository", text: "In Lovable, open Project settings → Git → GitHub. Connect your GitHub account. Lovable creates a repository for this remix; wait for the updated code to appear there." },
  { Icon: Globe, title: "Set the app address", text: "In that GitHub repository, go to Settings → Secrets and variables → Actions → Variables → New repository variable. Name it RIFFLI_URL and paste your new published URL as its value. This URL is public, not an API key." },
  { Icon: Github, title: "Download the APK", text: 'Open GitHub → Actions → "Build Riffli APK" → Run workflow. When it finishes successfully, scroll to Artifacts, download "riffli-debug-apk", unzip it and move app-debug.apk to your phone. If Actions is disabled, enable it for this repository first.' },
  { Icon: Smartphone, title: "Install on your phone", text: "Open app-debug.apk. Android may ask you to allow installations from the browser or Files app you used. Allow only for this install. This is a debug APK for testing, not a Play Store release." },
  { Icon: ShieldCheck, title: "Enable Floating Riff", text: "Open Riffli, finish the short onboarding and follow Floating Riff setup: Display over other apps → Background → Accessibility. Android opens its own permission screens. Return to Riffli and tap Start Floating Riff. Allow notifications if Android asks." },
];

function AndroidGuide() {
  return <Shell>
    <Button asChild variant="ghost" size="icon"><Link to="/you" aria-label="Back to Settings"><ArrowLeft /></Link></Button>
    <div className="my-5 flex items-center gap-3"><Riff size={64} /><div><h1 className="text-2xl font-bold">Riffli on your phone</h1><p className="mt-1 text-sm text-muted-foreground">Android installation</p></div></div>
    <ol className="divide-y divide-border">{STEPS.map(({ Icon, title, text }, i) => <li key={title} className="py-5"><div className="flex items-center gap-3"><span className="grid size-8 place-items-center rounded-full bg-accent text-sm font-bold">{i + 1}</span><h2 className="min-w-0 flex-1 text-base font-bold">{title}</h2><Icon className="size-4 shrink-0 text-muted-foreground" /></div><p className="mt-3 text-sm leading-relaxed text-muted-foreground">{text}</p></li>)}</ol>
    <section className="border-t border-border py-5"><h2 className="text-lg font-bold">Now open a WhatsApp chat</h2><p className="mt-3 text-sm leading-relaxed text-muted-foreground">The floating Riff icon should stay above the chat while the service is running. Tap it to request replies from visible messages. Tap a suggestion to add it to the message box; you press Send yourself. The same process applies to Instagram and dating apps when their chat screen allows accessibility access.</p><p className="mt-3 text-sm leading-relaxed text-muted-foreground">An internet connection is required. Some apps hide their messages or block text insertion. If that happens, copy and paste the chat into Riffli or upload a screenshot, then copy your chosen reply back.</p></section>
    <section className="border-t border-border py-5"><h2 className="text-lg font-bold">If the icon doesn't appear</h2><ul className="mt-3 list-disc space-y-3 pl-5 text-sm leading-relaxed text-muted-foreground"><li>Return to Settings → Permissions and check overlay and accessibility access, then restart Floating Riff.</li><li>On some phones, allow Auto-start or Unrestricted battery use in Android's app settings. The labels vary by manufacturer.</li><li>If Android blocks a sideloaded app's accessibility toggle, open Android Settings → Apps → Riffli → the three-dot menu → Allow restricted settings, if available. Only do this for your own trusted APK.</li><li>If the app shows the wrong version or replies fail, check RIFFLI_URL, publish the latest changes, then rerun the GitHub workflow.</li></ul><p className="mt-4 rounded-xl bg-butter p-4 text-sm font-medium leading-relaxed">Actual permissions, chat reading and insertion still need testing on your phone. Compatibility with every app or Android version is not guaranteed.</p></section>
    <Button asChild variant="tactile" className="h-12 w-full"><Link to="/setup">Open Floating Riff setup</Link></Button>
    <a href="https://docs.lovable.dev/integrations/github" target="_blank" rel="noreferrer" className="mt-5 flex items-center justify-center gap-2 text-sm text-muted-foreground">Lovable GitHub guide<ExternalLink className="size-3" /></a>
  </Shell>;
}