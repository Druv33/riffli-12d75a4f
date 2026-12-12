import { useEffect, useState } from "react";
import { Link } from "@tanstack/react-router";
import { Check, ChevronRight, Layers, Battery, Accessibility, Mic } from "lucide-react";
import { toast } from "sonner";
import { Riff, isAndroidApp, type RiffStatus } from "@/lib/native";

export function PermissionSettings() {
  const [status, setStatus] = useState<RiffStatus | null>(null);
  const [togglingVoice, setTogglingVoice] = useState(false);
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
    return () => {
      window.removeEventListener("focus", refresh);
      document.removeEventListener("visibilitychange", onVisible);
    };
  }, [native]);

  const handleVoiceRow = async () => {
    if (!native) {
      toast("Open Riffli on Android to enable Hey Riffli voice");
      return;
    }
    setTogglingVoice(true);
    try {
      if (!status?.mic) {
        await Riff.requestMicrophone();
        toast("Allow Microphone to use Hey Riffli hands-free voice");
        setTimeout(refresh, 700);
        setTimeout(refresh, 1600);
      } else {
        const next = !status.voiceEnabled;
        await Riff.setVoiceEnabled({ enabled: next });
        toast.success(next ? 'Hey Riffli voice wake is ON — just say "Riffli"' : "Hey Riffli voice wake paused");
        setTimeout(refresh, 300);
      }
    } catch {
      toast.error("Could not update voice assistant setting");
    } finally {
      setTogglingVoice(false);
    }
  };

  const rows = [
    { title: "Display over other apps", Icon: Layers, granted: status?.overlay },
    { title: "Background battery access", Icon: Battery, granted: status?.background },
    { title: "Accessibility", Icon: Accessibility, granted: status?.reader },
  ];

  const voiceLabel = !native
    ? "Android only"
    : !status
      ? "Checking…"
      : !status.mic
        ? "Allow mic"
        : status.voiceEnabled
          ? "Listening (ON)"
          : "Allowed (OFF)";

  return (
    <section className="mt-6">
      <h2 className="section-label">Permissions & Voice</h2>
      <div className="divide-y divide-border">
        {rows.map(({ title, Icon, granted }) => (
          <Link key={title} to="/setup" className="flex min-h-16 items-center gap-3 py-3">
            <span className="grid size-10 place-items-center rounded-xl bg-muted"><Icon className="size-5" /></span>
            <span className="min-w-0 flex-1 text-sm font-semibold">{title}</span>
            <span className={`text-xs font-semibold ${granted ? "text-accent-foreground" : "text-muted-foreground"}`}>
              {native ? (status ? (granted ? "Allowed" : "Not allowed") : "Checking…") : "Android only"}
            </span>
            {granted ? <Check className="size-4 text-accent-foreground" /> : <ChevronRight className="size-4 text-muted-foreground" />}
          </Link>
        ))}

        <button
          type="button"
          disabled={togglingVoice}
          onClick={handleVoiceRow}
          className="flex min-h-16 w-full items-center gap-3 py-3 text-left"
        >
          <span className={`grid size-10 place-items-center rounded-xl ${status?.voiceEnabled && status?.mic ? "bg-primary/15 text-primary" : "bg-muted"}`}>
            <Mic className="size-5" />
          </span>
          <span className="min-w-0 flex-1">
            <span className="block text-sm font-semibold">Voice Assistant ("Hey Riffli")</span>
            <span className="block text-xs font-medium text-muted-foreground">
              {status?.mic ? "Tap to toggle hands-free wake word" : "Free multilingual voice commands from any screen"}
            </span>
          </span>
          <span className={`text-xs font-semibold ${status?.voiceEnabled && status?.mic ? "text-primary" : status?.mic ? "text-accent-foreground" : "text-muted-foreground"}`}>
            {voiceLabel}
          </span>
          {status?.voiceEnabled && status?.mic ? (
            <Check className="size-4 text-primary" />
          ) : (
            <ChevronRight className="size-4 text-muted-foreground" />
          )}
        </button>
      </div>
    </section>
  );
}