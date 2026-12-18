import { pageMeta } from "@/lib/page-meta";
import { createFileRoute } from "@tanstack/react-router";
import { Shell } from "@/components/Shell";
import { ReplyScreen } from "@/components/ReplyScreen";
import { AppGate } from "@/components/AppGate";

export const Route = createFileRoute("/")({
  head: () =>
    pageMeta(
      "Riffli — Your screen, understood",
      "Get smart multilingual replies, summaries, explanations and next steps from chats, screenshots and any screen.",
    ),
  component: Index,
});

function Index() {
  return (
    <AppGate>
      <Shell>
        <ReplyScreen />
      </Shell>
    </AppGate>
  );
}
