import { useEffect, useRef } from "react";
import { pageMeta } from "@/lib/page-meta";
import { createFileRoute } from "@tanstack/react-router";
import { Shell } from "@/components/Shell";
import { ReplyScreen } from "@/components/ReplyScreen";
import { AppGate } from "@/components/AppGate";
import { useAuth } from "@/lib/auth";
import { Riff, isAndroidApp } from "@/lib/native";

export const Route = createFileRoute("/")({
  head: () =>
    pageMeta(
      "Riffli — Your screen, understood",
      "Get smart multilingual replies, summaries, explanations and next steps from chats, screenshots and any screen.",
    ),
  component: Index,
});

function HomePermissions() {
  const { session } = useAuth();
  const askedForUser = useRef<string>("");
  useEffect(() => {
    const uid = session?.user?.id;
    if (!uid || !isAndroidApp() || askedForUser.current === uid) return;
    askedForUser.current = uid;
    const t = window.setTimeout(() => {
      void Riff.requestCorePermissions().catch(() => {});
    }, 700);
    return () => window.clearTimeout(t);
  }, [session?.user?.id]);
  return null;
}

function Index() {
  return (
    <AppGate>
      <Shell>
        <HomePermissions />
        <ReplyScreen />
      </Shell>
    </AppGate>
  );
}
