import { createFileRoute } from "@tanstack/react-router";
import { useEffect, useState } from "react";
import { Riff } from "@/components/Riff";
import { nativeReturn } from "@/lib/native-auth";
import { pageMeta } from "@/lib/page-meta";

export const Route = createFileRoute("/auth/native")({
  head: () => pageMeta("Signing in · Riffli", "Return to the Riffli Android app."),
  component: NativeAuth,
});

function NativeAuth() {
  const [link, setLink] = useState<string | null>(null);
  const [failed, fail] = useState(false);
  useEffect(() => {
    const timer = setTimeout(() => {
      try {
        const dest = nativeReturn(location.search);
        history.replaceState(history.state, "", "/auth/native");
        setLink(dest);
        location.replace(dest);
      } catch {
        history.replaceState(history.state, "", "/auth/native");
        fail(true);
      }
    }, 0);
    return () => clearTimeout(timer);
  }, []);
  return (
    <main className="grid min-h-dvh place-items-center bg-background px-6 text-center">
      <div className="max-w-xs">
        <Riff mood={failed ? "curious" : "happy"} size={104} className="mx-auto" />
        <h1 className="mt-4 text-2xl font-bold">{failed ? "Sign-in paused" : "Back to Riffli"}</h1>
        <p className="mt-2">
          {failed
            ? "Close this tab and start Google sign-in again in the app."
            : "Tap below if Riffli doesn’t open automatically."}
        </p>
        {link && (
          <a
            href={link}
            rel="noreferrer"
            className="btn-3d mt-5 inline-flex h-14 items-center rounded-full px-8 font-bold"
          >
            Open Riffli
          </a>
        )}
      </div>
    </main>
  );
}
