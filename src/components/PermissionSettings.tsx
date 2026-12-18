import { Link } from "@tanstack/react-router";
import {
  ChevronRight,
  Layers,
  Bell,
  AudioLines,
  LayoutGrid,
  PanelsTopLeft,
  SlidersHorizontal,
} from "lucide-react";
import { toast } from "sonner";
import { Riff } from "@/lib/native";
import type { usePhoneStatus } from "@/lib/use-phone-status";

export function PermissionSettings({ phone }: { phone: ReturnType<typeof usePhoneStatus> }) {
  const { native, status: s, refresh, error } = phone;
  const missing = [!s?.overlay ? "Display" : "", !s?.reader ? "Accessibility" : ""].filter(Boolean);
  async function notifications() {
    try {
      if (s?.notifications) await Riff.openAppInfo();
      else await Riff.requestNotifications();
      void refresh();
    } catch {
      toast.error("Review notifications in Android Settings → Apps → Riffli.");
    }
  }
  return (
    <div className="rt-rows">
      <Link to="/apps">
        <LayoutGrid />
        <span>
          Apps & modes<small>Home screen, Gemini and more</small>
        </span>
        <ChevronRight />
      </Link>
      <Link to="/setup">
        <Layers />
        <span>
          Permission guide
          <small>
            {!native
              ? "Preview all three steps"
              : error
                ? "Check phone access"
                : !s
                  ? "Checking…"
                  : missing.length
                    ? missing.join(" & ") + " needed"
                    : s.background
                      ? "All three enabled"
                      : "Ready · Battery access optional"}
          </small>
        </span>
        <ChevronRight />
      </Link>
      <Link to="/android">
        <AudioLines />
        <span>
          Hands-free voice
          <small>
            {!s
              ? "How to use Hey Riff"
              : s.voiceActive
                ? "Voice service running"
                : !s.mic
                  ? "Microphone permission off"
                  : s.voiceConsent
                    ? "Mic allowed · Voice paused"
                    : "Allow voice from Assistant"}
          </small>
        </span>
        <ChevronRight />
      </Link>
      {native && (
        <button
          type="button"
          onClick={() =>
            Riff.pinWidget().catch(() =>
              toast("Long press Home, choose Widgets, then find Riffli."),
            )
          }
        >
          <PanelsTopLeft />
          <span>
            Home screen widget<small>Turn the bubble on or off in one tap</small>
          </span>
          <ChevronRight />
        </button>
      )}
      {native && (
        <button
          type="button"
          onClick={() =>
            Riff.addTile()
              .then(() => toast("Floating Riff is in Quick Settings."))
              .catch(() => toast("Swipe down twice, tap Edit and add Floating Riff."))
          }
        >
          <SlidersHorizontal />
          <span>
            Quick Settings tile<small>Keep Floating Riff in the shade</small>
          </span>
          <ChevronRight />
        </button>
      )}
      {native && (
        <button type="button" onClick={notifications}>
          <Bell />
          <span>
            Phone notifications
            <small>
              {s?.notifications ? "On · Manage in Android" : "Manage bubble and credit alerts"}
            </small>
          </span>
          <ChevronRight />
        </button>
      )}
    </div>
  );
}
