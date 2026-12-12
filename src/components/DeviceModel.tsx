import { useEffect, useState } from "react";
import { Cpu, Download, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { isAndroidApp, Riff, type ModelStatus } from "@/lib/native";

export function DeviceModel() {
  const [status, setStatus] = useState<ModelStatus>();
  const [working, setWorking] = useState(false);
  useEffect(() => {
    if (!isAndroidApp()) return;
    let alive = true;
    const read = () =>
      Riff.modelStatus()
        .then((s) => {
          if (alive) setStatus(s);
        })
        .catch(() => {});
    void read();
    const id = working || status?.busy ? window.setInterval(read, 900) : undefined;
    return () => {
      alive = false;
      window.clearInterval(id);
    };
  }, [working, status?.busy]);

  const change = async (action: "download" | "remove" | "auto" | "device") => {
    if (working || status?.busy) return;
    setWorking(true);
    try {
      setStatus(await Riff.changeModel({ action }));
    } catch {
      toast.error("Check your connection and free at least 520 MB, then retry.");
    } finally {
      setWorking(false);
    }
  };
  return (
    <>
      <h2 className="section-label mt-6">Device text model</h2>
      <div className="card-soft space-y-3 rounded-[20px] p-4">
        <div className="flex items-center gap-2 text-sm font-black">
          <Cpu className="size-5 text-primary" />
          {status?.preferred ? "Device first" : "Automatic"}
        </div>
        <p className="text-sm font-semibold leading-relaxed text-muted-foreground">
          Auto uses cloud AI first. With the optional model installed, supported text tasks can run
          on your phone if cloud AI is unavailable. Screenshots and visual tasks use the cloud. Each
          AI result needs an online wallet check and uses one Riffli credit. Simple quick drafts and
          extracted screen highlights are free.
        </p>
        {status?.supported ? (
          <>
            <p className="text-xs font-semibold leading-relaxed text-muted-foreground">
              Qwen3 0.6B · 328 MiB · Apache 2.0. Best for short drafts. Quality and speed vary by
              language and available memory.
            </p>
            {working || status.busy ? (
              <div className="space-y-2" role="status">
                <progress className="h-2 w-full accent-primary" value={status.progress} max={100} />
                <p className="text-xs font-bold">
                  Updating model · {status.progress}% · Keep Riffli open
                </p>
              </div>
            ) : status.ready ? (
              <div className="flex items-center gap-2">
                <button
                  className="btn-3d min-h-11 flex-1 rounded-2xl px-3 text-sm font-black"
                  onClick={() => change(status.preferred ? "auto" : "device")}
                >
                  {status.preferred ? "Switch to Auto" : "Use device first for text"}
                </button>
                <button
                  aria-label="Remove model"
                  className="grid size-11 place-items-center rounded-full bg-muted"
                  onClick={() => change("remove")}
                >
                  <Trash2 className="size-4" />
                </button>
              </div>
            ) : (
              <button
                onClick={() => change("download")}
                className="btn-3d flex min-h-12 w-full items-center justify-center gap-2 rounded-2xl text-sm font-bold"
              >
                <Download className="size-4" />
                Download model · 328 MiB
              </button>
            )}
          </>
        ) : (
          <p className="text-xs font-semibold text-muted-foreground">
            Device AI requires the updated 64-bit Android app.
          </p>
        )}
      </div>
    </>
  );
}
