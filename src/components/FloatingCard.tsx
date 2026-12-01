import { useEffect, useState } from "react";
import { toast } from "sonner";
import { Check, Layers, ScanText, Power } from "lucide-react";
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
      <div className="card-soft flex items-center gap-3 rounded-[24px] p-4">
        <Riff size={44} mood="sleep" />
        <p className="text-sm font-semibold text-muted-foreground"><b className="text-foreground">Floating Riff</b> works on WhatsApp, Insta & dating chats in the Android app. Here: copy → paste.</p>
      </div>
    );

  const toggle = async () => {
    if (st.running) await RiffNative.stop();
    else await RiffNative.start({ apiBase: location.origin, tone: s.style, language: s.language });
    toast.success(st.running ? "Riff is resting" : "Riff is floating! Open any chat and tap it.");
    setTimeout(refresh, 500);
  };
  return (
    <div className="card-soft rounded-[24px] p-4">
      <div className="flex items-center gap-3">
        <Riff size={48} mood={st.running ? "happy" : "sleep"} />
        <div className="min-w-0 flex-1">
          <p className="font-black">Floating Riff</p>
          <p className="text-xs font-bold text-muted-foreground">{st.running ? "On — tap the bubble in any chat" : "Off"}</p>
        </div>
        <button onClick={toggle} disabled={!st.overlay} className="btn-3d flex items-center gap-1.5 rounded-full px-4 py-2 text-sm font-black"><Power className="size-4" />{st.running ? "Stop" : "Start"}</button>
      </div>
      <div className="mt-3 space-y-2">
        <Perm ok={st.overlay} icon={<Layers className="size-4" />} title="Display over other apps" why="Shows the Riff bubble on top of your chats." onClick={() => RiffNative.openOverlaySettings()} />
        <Perm ok={st.reader} icon={<ScanText className="size-4" />} title="Riff screen reading" why="Reads the chat only when you tap Riff, and types the reply you pick. You press Send." onClick={() => RiffNative.openReaderSettings()} />
      </div>
    </div>
  );
}

function Perm({ ok, icon, title, why, onClick }: { ok: boolean; icon: React.ReactNode; title: string; why: string; onClick: () => void }) {
  return (
    <button onClick={onClick} className="press flex w-full items-center gap-3 rounded-2xl bg-muted px-3 py-2.5 text-left">
      <span className={`grid size-8 shrink-0 place-items-center rounded-full ${ok ? "bg-accent" : "bg-card"}`}>{ok ? <Check className="size-4" strokeWidth={3} /> : icon}</span>
      <span className="min-w-0 flex-1"><span className="block text-sm font-extrabold">{title}</span><span className="block text-xs font-semibold text-muted-foreground">{why}</span></span>
      <span className="text-xs font-black">{ok ? "Allowed" : "Allow"}</span>
    </button>
  );
}
