import { Link } from "@tanstack/react-router";
import { useState } from "react";
import { toast } from "sonner";
import { Power } from "lucide-react";
import { Riff, getSupabasePublicConfig } from "@/lib/native";
import { useStore } from "@/lib/store";
import { Character } from "./PhoneStory";
import { useAccount } from "@/lib/account";
import type { usePhoneStatus } from "@/lib/use-phone-status";

export function FloatingCard({ phone }: { phone: ReturnType<typeof usePhoneStatus> }) {
  const s = useStore(),
    account = useAccount();
  const { native, status: st, refresh, error } = phone;
  const [pending, setPending] = useState(false);
  const running = !!st?.running;
  async function toggle() {
    if (pending) return;
    setPending(true);
    try {
      if (running) await Riff.stop();
      else {
        const session = account.session;
        if (!session?.access_token) {
          toast.error("Sign in again to start Riff.");
          return;
        }
        await Riff.start({
          apiBase: location.origin,
          tone: s.style,
          language: s.language,
          replyStyle: s.custom,
          replyLength: s.length,
          emojiStyle: s.emoji,
          accessToken: session.access_token,
          refreshToken: session.refresh_token || "",
          ...getSupabasePublicConfig(),
          userId: session.user.id,
          autoMemory: s.autoMemory,
          apps: account.data?.apps ?? [],
        });
      }
      for (const delay of [200, 500, 900]) {
        await new Promise((resolve) => setTimeout(resolve, delay));
        const actual = await refresh();
        if (actual && actual.running !== running) {
          toast.success(
            actual.running ? "Riff is on. Open an enabled app." : "Floating Riff stopped.",
          );
          return;
        }
      }
      toast("Check bubble status and permissions.");
    } catch {
      toast.error("Couldn’t change bubble status. Review permissions.");
    } finally {
      setPending(false);
    }
  }
  return (
    <section className="rt-running">
      <Character size={45} />
      <div>
        <b>Floating Riff</b>
        <small>
          {!native
            ? "Available in the Android app"
            : error
              ? "Couldn’t check this phone"
              : !st
                ? "Checking…"
                : running
                  ? "On in selected apps"
                  : st.reader && st.overlay
                    ? "Ready to start"
                    : "Finish phone setup"}
        </small>
      </div>
      {native && (running || (st?.reader && st.overlay)) ? (
        <button type="button" onClick={toggle} disabled={pending}>
          <Power size={15} />
          {pending ? "Wait" : running ? "Stop" : "Start"}
        </button>
      ) : (
        <Link to="/setup">{native ? "Set up" : "Guide"}</Link>
      )}
    </section>
  );
}
