import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute } from "@tanstack/react-router";
import { Copy, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { Shell } from "@/components/Shell";
import { Riff } from "@/components/Riff";
import { useStore, setState, useHydrated } from "@/lib/store";

export const Route = createFileRoute("/saved")({
  head: () => pageMeta("Saved replies · Riffli", "Your favorite Riffli replies, saved privately on this device."),
  component: Saved,
});

function Saved() {
  const s = useStore();
  const h = useHydrated();
  return (
    <Shell>
      <h1 className="text-[30px] font-black">Saved</h1>
      <p className="font-semibold text-muted-foreground">Kept only on this phone.</p>
      {h && s.saved.length === 0 ? (
        <div className="mt-16 flex flex-col items-center text-center">
          <Riff mood="sleep" size={130} />
          <p className="mt-4 text-lg font-extrabold">Nothing saved yet</p>
          <p className="font-semibold text-muted-foreground">Tap the bookmark on a reply you love.</p>
        </div>
      ) : (
        <div className="mt-5 space-y-3">
          {s.saved.map((r) => (
            <article key={r.id} className="anim-pop card-soft rounded-[18px] p-4">
              <span className="rounded-full bg-butter px-2.5 py-0.5 text-xs font-extrabold">{r.label}</span>
              <p className="mt-2 text-[17px] font-semibold">{r.text}</p>
              <div className="mt-3 flex gap-2">
                <Button variant="ghost" onClick={() => { navigator.clipboard.writeText(r.text); toast.success("Copied! Make it yours."); }} className="press flex items-center gap-1.5 rounded-full bg-foreground px-4 py-2 text-sm font-extrabold text-background"><Copy className="size-4" />Copy</Button>
                <Button variant="ghost" aria-label="Delete" onClick={() => setState((st) => ({ saved: st.saved.filter((x) => x.id !== r.id) }))} className="press grid size-9 place-items-center rounded-full bg-muted"><Trash2 className="size-4" /></Button>
              </div>
            </article>
          ))}
        </div>
      )}
    </Shell>
  );
}
