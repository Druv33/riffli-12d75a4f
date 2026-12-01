import { createFileRoute } from "@tanstack/react-router";
import { Shell } from "@/components/Shell";
import { Onboarding } from "@/components/Onboarding";
import { ReplyScreen } from "@/components/ReplyScreen";
import { Riff } from "@/components/Riff";
import { useStore, useHydrated } from "@/lib/store";

export const Route = createFileRoute("/")({
  head: () => ({ meta: [{ title: "Riffli — Your words, just better" }] }),
  component: Index,
});

function Index() {
  const s = useStore();
  const hydrated = useHydrated();
  if (!hydrated) return <div className="grid min-h-dvh place-items-center bg-background"><Riff size={110} /></div>;
  if (!s.onboarded) return <Onboarding />;
  return <Shell><ReplyScreen /></Shell>;
}
