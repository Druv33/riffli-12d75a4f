import { pageMeta } from "@/lib/page-meta";
import { createFileRoute } from "@tanstack/react-router";
import { Shell } from "@/components/Shell";
import { lazy, Suspense } from "react";
const ReplyScreen = lazy(() =>
  import("@/components/ReplyScreen").then((m) => ({ default: m.ReplyScreen })),
);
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
        <Suspense
          fallback={
            <div role="status" className="py-6 text-center font-bold">
              Opening Riff…
            </div>
          }
        >
          <ReplyScreen />
        </Suspense>
      </Shell>
    </AppGate>
  );
}
