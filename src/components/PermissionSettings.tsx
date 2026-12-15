import { useEffect, useState } from "react";
import { Link } from "@tanstack/react-router";
import { Check, ChevronRight, Layers, Battery, Accessibility, Mic } from "lucide-react";
import { toast } from "sonner";
import { Riff, isAndroidApp, type RiffStatus } from "@/lib/native";

export function PermissionSettings() {
  const [status, setStatus] = useState<RiffStatus | null>(null);
  const native = isAndroidApp();
  const refresh = () => {
    if (!native) return;
    Riff.status().then(setStatus).catch(() => setStatus(null));
  };
  useEffect(() => {
    if (!native) return;
    refresh();
    const onVisible = () => { if (document.visibilityState === "visible") refresh(); };
    window.addEventListener("focus", refresh);
    document.addEventListener("visibilitychange", onVisible);
    return () => { window.removeEventListener("focus", refresh); document.removeEventListener("visibilitychange", onVisible); };
  }, [native]);

  const rows = [
    { title: "Display over other apps", Icon: Layers, granted: status?.overlay },
    { title: "Background battery access", Icon: Battery, granted: status?.background },
    { title: "Accessibility", Icon: Accessibility, granted: status?.reader },
  ];

  const handleMicTap = async () => {
    if (!native) {
      toast("Open Riffli on Android to allow voice assistant");
      return;
    }
    try {
      await Riff.requestMicrophone();
      setTimeout(refresh, 400);
      setTimeout(refresh, 1200);
    } catch {
      toast.error("Allow Microphone in Android App Info");
    }
  };

  return (
    <section className="mt-6">
      <h2 className="section-label">Permissions</h2>
      <div className="divide-y divide-border">
        {rows.map(({ title, Icon, granted }) => (
          <Link key={title} to="/setup" className="flex min-h-16 items-center gap-3 py-3">
            <span className="grid size-10 place-items-center rounded-xl bg-muted"><Icon className="size-5" /></span>
            <span className="min-w-0 flex-1 text-sm font-semibold">{title}</span>
            <span className={`text-xs font-semibold ${granted ? "text-accent-foreground" : "text-muted-foreground"}`}>
              {native ? status ? granted ? "Allowed" : "Not allowed" : "Checking…" : "Android only"}
            </span>
            {granted ? <Check className="size-4 text-accent-foreground" /> : <ChevronRight className="size-4 text-muted-foreground" />}
          </Link>
        ))}
        <button type="button" onClick={handleMicTap} className="flex min-h-16 w-full items-center gap-3 py-3 text-left">
          <span className="grid size-10 place-items-center rounded-xl bg-muted"><Mic className="size-5" /></span>
          <span className="min-w-0 flex-1 text-sm font-semibold">Microphone (Voice Assistant)</span>
          <span className={`text-xs font-semibold ${status?.mic ? "text-accent-foreground" : "text-muted-foreground"}`}>
            {native ? status ? status.mic ? "Allowed" : "Tap to allow" : "Checking…" : "Android only"}
          </span>
          {status?.mic ? <Check className="size-4 text-accent-foreground" /> : <ChevronRight className="size-4 text-muted-foreground" />}
        </button>
      </div>
    </section>
  );
}