import { Button } from "@/components/ui/button";
import { useEffect, useState } from "react";
import { Link } from "@tanstack/react-router";
import { toast } from "sonner";
import { Power } from "lucide-react";
import { Riff as RiffNative, isAndroidApp, type RiffStatus } from "@/lib/native";
import { useStore } from "@/lib/store";
import { Riff } from "./Riff";

export function FloatingCard() {
  const s = useStore();
  const native = isAndroidApp();
  const [st, setSt] = useState<RiffStatus>({ overlay: false, reader: false, running: false });
  const refresh = () => native && RiffNative.status().then(setSt).catch(() => {});
  useEffect(() => {
    if (!native) return;
    refresh();
    const on = () => document.visibilityState === "visible" && refresh();
    document.addEventListener("visibilitychange", on);
    return () => document.removeEventListener("visibilitychange", on);
  }, [native]);

  if (!native)
    return (
      <div className="card-soft flex items-center gap-3 rounded-[18px] p-4">
        <Riff size={52} mood="sleep" />
        <p className="text-sm font-semibold text-muted-foreground"><b className="text-foreground">Floating Riff</b> works on WhatsApp, Insta & dating chats in the Android app. Here: copy → paste.</p>
      </div>
    );

  const toggle = async () => {
    if (st.running) await RiffNative.stop();
    else await RiffNative.start({ apiBase: location.origin, tone: s.style, language: s.language });
    toast.success(st.running ? "Riff is resting" : "Riff is floating! Open any chat and tap it.");
    setTimeout(refresh, 500);
  };
  const ready = st.overlay && st.reader;
  return (
    <div className="card-soft rounded-[18px] p-4">
      <div className="flex items-center gap-3">
        <Riff size={56} mood={st.running ? "happy" : "sleep"} />
        <div className="min-w-0 flex-1">
          <p className="font-display text-lg font-extrabold">Floating Riff</p>
          <p className="text-xs font-bold text-muted-foreground">{st.running ? "On — tap Riff on any chat" : ready ? "Ready to float" : "Needs 3 quick permissions"}</p>
        </div>
        {ready ? (
          <Button variant="ghost" onClick={toggle} className="btn-3d flex items-center gap-1.5 rounded-full px-4 py-2.5 text-sm font-black"><Power className="size-4" />{st.running ? "Stop" : "Start"}</Button>
        ) : (
          <Link to="/setup" className="btn-3d rounded-full px-4 py-2.5 text-sm font-black">Set up</Link>
        )}
      </div>
    </div>
  );
}
