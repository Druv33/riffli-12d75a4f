import { createFileRoute, Link } from "@tanstack/react-router";
import { ArrowLeft, ChevronDown } from "lucide-react";
import { Shell } from "@/components/Shell";
import { Character } from "@/components/PhoneStory";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/android")({
  head: () =>
    pageMeta("Using Riffli on Android", "Set up the bubble, use voice and check app access."),
  component: AndroidGuide,
});
const faq = [
  [
    "Where do I start?",
    "Sign in, open the permission guide and turn on Display over other apps and Accessibility if you’re comfortable with the access. Battery access is optional. Start Floating Riff, then open an app you’ve enabled in Apps.",
  ],
  [
    "Can I use voice without tapping each time?",
    "Open Assistant once on an enabled screen. Review the voice explanation and allow microphone access if you wish. Wait for the voice notification, then say “Hey Riff, open Gemini” or “Hey Riff, scroll down”. For a long question, say “Hey Riff”, pause, then speak within 12 seconds. Voice uses the microphone in Assistant only. Simple navigation may also respond without a wake phrase when media is paused. Longer requests may send audio to the transcription service. Say “stop listening” or use the notification to stop.",
  ],
  [
    "How do I stop a task?",
    "Tap × in the progress label. It stops the remaining steps. The square under the arrow stops voice. Reply pauses the microphone. Voice resumes in Assistant if the session is still on.",
  ],
  [
    "Can I share a single screen?",
    "Tap the active Assistant tab again, tap Share screen and choose the current app if Android offers a choice. Check the still, then type your question and send it. Tap the preview to discard it. Avoid sharing private details. You can keep using text if you decline.",
  ],
  [
    "Which tasks have multiple steps?",
    "Try “Open Instagram and search for coffee then open the first post” or “Open WhatsApp and search Rahul then draft a reply”. Riff checks visible labels before continuing. If a post, chat or message is unclear, it stops. You always review and send.",
  ],
  [
    "Can Riff point something out?",
    "Try “Highlight Search”, “Long press Travel” or “Drag Photo to Album”. Use exact names. Some apps don’t expose labels to Android. Avoid sensitive actions and check the outcome.",
  ],
  [
    "What do credits cover?",
    "Reply uses one credit per set. A supported local action costs one credit when completed. The counter charges once on the first video change. Auto-scroll charges once on the first swipe. Both stop at zero. A WhatsApp draft uses one Reply credit. AI answers and images cost one to three credits. To make a picture, type /image followed by a description. For edits, attach a photo and type /edit followed by the changes.",
  ],
  [
    "Why is voice paused?",
    "Check that Floating Riff is running, the phone is unlocked, the current app is enabled and credits remain. Check Android microphone access and close other recording apps. During playback use the wake phrase. Type “start listening” in Assistant to request voice again.",
  ],
  [
    "Gemini is on. Where’s the bubble?",
    "Open Apps and check Gemini, then open a full Gemini chat. Some phones show Gemini inside Google. Riff looks for the Gemini window and its input controls. Ordinary Google Search is a separate app. If your build hides those identifiers, you can add Google under Apps only if you also want the bubble on Google Search.",
  ],
  [
    "How do I use Reply?",
    "Open a conversation with a message visible. Tap the peach flower and swipe between drafts. Tap one to insert, edit and review. You press Send. If an app hides its text, try sharing a screenshot or pasting the message into Riffli.",
  ],
  [
    "What can Assistant see?",
    "Use the coral arrow or the Assistant tab. Ask “Summarise this post” to include screen context. Some sensitive or protected windows block reading. You can attach a photo yourself. AI requests need internet access and credits.",
  ],
  [
    "What if the bubble disappears?",
    "Open Settings in Riffli. Check Floating Riff, permissions and enabled apps. Android may pause background activity in power saving mode. You can review battery access in the guide. If Android blocks access, review your device’s security information and use paste mode instead.",
  ],
];
function AndroidGuide() {
  return (
    <Shell>
      <div className="rt-settings">
        <Link to="/you" className="inline-flex items-center gap-2 py-2 font-semibold">
          <ArrowLeft size={18} /> Settings
        </Link>
        <header>
          <h1>Using Riffli</h1>
          <Character red size={50} />
        </header>
        <Link to="/setup" className="rt-next">
          Open permission guide
        </Link>
        <div className="rt-rows">
          {faq.map(([title, copy], i) => (
            <details key={title} open={i === 1}>
              <summary>
                {title}
                <ChevronDown size={17} />
              </summary>
              <p>{copy}</p>
            </details>
          ))}
        </div>
      </div>
    </Shell>
  );
}
