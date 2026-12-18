import { useCallback, useEffect, useRef, useState } from "react";
import { Riff, isAndroidApp, type RiffStatus } from "./native";

// Android can resume the webview before AccessibilityManager publishes a new service list.
export function usePhoneStatus() {
  const native = isAndroidApp();
  const [status, setStatus] = useState<RiffStatus | null>(null);
  const [error, setError] = useState(false);
  const serial = useRef(0);
  const refresh = useCallback(async () => {
    if (!native) return;
    const id = ++serial.current;
    try {
      const actual = await Riff.status();
      if (serial.current === id) {
        setStatus(actual);
        setError(false);
      }
      return actual;
    } catch {
      if (serial.current === id) {
        setError(true);
        setStatus(null);
      }
      return undefined;
    }
  }, [native]);
  useEffect(() => {
    if (!native) return;
    let disposed = false;
    const invalidateStatus = () => {
      serial.current += 1;
    };
    let unsubscribe: (() => void) | undefined;
    let later: number | undefined;
    const onResume = () => {
      if (disposed || document.visibilityState === "hidden") return;
      window.clearTimeout(later);
      void refresh();
      later = window.setTimeout(() => void refresh(), 650);
    };
    void refresh();
    window.addEventListener("focus", onResume);
    document.addEventListener("visibilitychange", onResume);
    void Riff.addListener("appResumed", onResume)
      .then((h) => {
        if (disposed) void h.remove();
        else unsubscribe = () => void h.remove();
      })
      .catch(() => {});
    return () => {
      disposed = true;
      invalidateStatus();
      window.clearTimeout(later);
      unsubscribe?.();
      window.removeEventListener("focus", onResume);
      document.removeEventListener("visibilitychange", onResume);
    };
  }, [native, refresh]);
  return { native, status, error, refresh };
}
