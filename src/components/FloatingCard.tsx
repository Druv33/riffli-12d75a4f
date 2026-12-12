import { nativeControls } from "@/lib/app-routing";
import { Button } from "@/components/ui/button";
import { useCallback, useEffect, useState } from "react";
import { Link } from "@tanstack/react-router";
import { toast } from "sonner";
import { Power } from "lucide-react";
import {
  Riff as RiffNative,
  getSupabasePublicConfig,
  isAndroidApp,
  type RiffStatus,
} from "@/lib/native";
import { useStore } from "@/lib/store";
import { Riff } from "./Riff";
import { useAccount } from "@/lib/account";

export function FloatingCard() {
  const s = useStore();
  const account = useAccount();
  const native = isAndroidApp();
  const [st, setSt] = useState<RiffStatus>({ overlay: false, reader: false, running: false });
  const refresh = useCallback(
    () =>
      native &&
      RiffNative.status()
        .then(setSt)
        .catch(() => {}),
    [native],
  );
  useEffect(() => {
    if (!native) return;
    refresh();
    const on = () => document.visibilityState === "visible" && refresh();
    document.addEventListener("visibilitychange", on);
    return () => document.removeEventListener("visibilitychange", on);
  }, [native, refresh]);
  if (!native)
    return (
      <div className="card-soft flex items-center gap-3 rounded-[18px] p-4">
        <Riff size={52} mood="sleep" />
        <p className="text-sm font-semibold text-muted-foreground">
          <b className="text-foreground">Floating Riff</b> works on chats, articles and app screens
          in the Android app. Paste text or add a screenshot here.
        </p>
      </div>
    );
  const toggle = async () => {
    if (st.running) await RiffNative.stop();
    else {
      const token = account.session?.access_token;
      const userId = account.session?.user.id;
      if (!token || !userId) {
        toast.error("Sign in with Google again");
        return;
      }
      const supa = getSupabasePublicConfig();
      await RiffNative.start({
        apiBase: location.origin,
        tone: s.style,
        language: s.language,
        accessToken: token,
        refreshToken: account.session?.refresh_token || "",
        supabaseUrl: supa.supabaseUrl,
        supabaseKey: supa.supabaseKey,
        profiles: s.profiles,
        userId,
        apps: nativeControls(account.data?.apps ?? []),
      });
    }
    toast.success(st.running ? "Riff is resting" : "Riff is ready on your selected apps");
    setTimeout(refresh, 500);
  };
  const ready = st.overlay && st.reader;
  return (
    <div className="card-soft rounded-[18px] p-4">
      <div className="flex items-center gap-3">
        <Riff size={56} mood={st.running ? "happy" : "sleep"} />
        <div className="min-w-0 flex-1">
          <p className="font-display text-lg font-extrabold">Floating Riff</p>
          <p className="text-xs font-bold text-muted-foreground">
            {st.running
              ? "On — tap Riff on a selected app"
              : ready
                ? "Ready to float"
                : "Needs 3 quick permissions"}
          </p>
        </div>
        {ready ? (
          <Button
            variant="ghost"
            onClick={toggle}
            className="btn-3d flex items-center gap-1.5 rounded-full px-4 py-2.5 text-sm font-black"
          >
            <Power className="size-4" />
            {st.running ? "Stop" : "Start"}
          </Button>
        ) : (
          <Link to="/setup" className="btn-3d rounded-full px-4 py-2.5 text-sm font-black">
            Set up
          </Link>
        )}
      </div>
    </div>
  );
}
