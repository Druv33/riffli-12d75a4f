import { createFileRoute } from "@tanstack/react-router";
import { useState } from "react";
import { Drawer } from "vaul";
import { Search, ChevronRight } from "lucide-react";
import { Shell, Chip } from "@/components/Shell";
import { PLATFORMS, TONES, LANGUAGES } from "@/lib/catalog";
import { useStore, setState, type AppProfile } from "@/lib/store";

export const Route = createFileRoute("/apps")({
  head: () => ({ meta: [{ title: "Apps · Riffli" }] }),
  component: Apps,
});

const COLORS = ["bg-accent", "bg-blush", "bg-secondary", "bg-butter", "bg-muted"];

function Apps() {
  const s = useStore();
  const [q, setQ] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const enableAll = () =>
    setState((st) => {
      const profiles = { ...st.profiles };
      Object.values(PLATFORMS).flat().forEach((p) => {
        profiles[p] ??= { tone: st.style, language: st.language, length: st.length, emoji: st.emoji };
      });
      return { profiles };
    });
  return (
    <Shell>
      <h1 className="text-[30px] font-black">Apps</h1>
      <p className="font-semibold text-muted-foreground">Give each app its own vibe. Riff remembers.</p>
      <div className="card-soft mt-4 flex items-center gap-2 rounded-full px-4 py-3">
        <Search className="size-4 text-muted-foreground" />
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search apps" className="flex-1 bg-transparent font-semibold outline-hidden" />
      </div>
      <button onClick={enableAll} className="btn-3d mt-4 h-12 w-full rounded-full font-black">Enable all profiles</button>
      {Object.entries(PLATFORMS).map(([cat, list], ci) => {
        const items = list.filter((p) => p.toLowerCase().includes(q.toLowerCase()));
        if (!items.length) return null;
        return (
          <section key={cat} className="mt-6">
            <h2 className="mb-2 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">{cat}</h2>
            <div className="card-soft divide-y divide-border overflow-hidden rounded-[24px]">
              {items.map((p) => (
                <button key={p} onClick={() => setOpen(p)} className="flex w-full items-center gap-3 px-4 py-3.5 text-left active:bg-muted">
                  <span className={`grid size-10 place-items-center rounded-2xl font-black ${COLORS[ci]}`}>{p[0]}</span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate font-bold">{p}</span>
                    <span className="text-xs font-semibold text-muted-foreground">{s.profiles[p] ? `${s.profiles[p].tone} · ${s.profiles[p].language}` : "Uses your default style"}</span>
                  </span>
                  <ChevronRight className="size-4 text-muted-foreground" />
                </button>
              ))}
            </div>
          </section>
        );
      })}
      <ProfileSheet app={open} onClose={() => setOpen(null)} />
    </Shell>
  );
}

function ProfileSheet({ app, onClose }: { app: string | null; onClose: () => void }) {
  const s = useStore();
  const p: AppProfile = (app && s.profiles[app]) || { tone: s.style, language: s.language, length: s.length, emoji: s.emoji };
  const set = (patch: Partial<AppProfile>) => app && setState((st) => ({ profiles: { ...st.profiles, [app]: { ...p, ...patch } } }));
  return (
    <Drawer.Root open={!!app} onOpenChange={(o) => !o && onClose()}>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" />
        <Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto max-h-[85dvh] max-w-md overflow-y-auto rounded-t-[32px] bg-background px-5 pb-10 pt-3">
          <div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" />
          <Drawer.Title className="text-2xl font-black">{app}</Drawer.Title>
          <p className="mt-4 mb-2 text-xs font-extrabold uppercase text-muted-foreground">Tone</p>
          <div className="flex flex-wrap gap-2">{TONES.map((t) => <Chip key={t} active={p.tone === t} onClick={() => set({ tone: t })}>{t}</Chip>)}</div>
          <p className="mt-5 mb-2 text-xs font-extrabold uppercase text-muted-foreground">Language</p>
          <select value={p.language} onChange={(e) => set({ language: e.target.value })} className="w-full rounded-2xl border border-border bg-card px-4 py-3 font-bold">
            {LANGUAGES.map((l) => <option key={l}>{l}</option>)}
          </select>
          <p className="mt-5 mb-2 text-xs font-extrabold uppercase text-muted-foreground">Length</p>
          <div className="flex gap-2">{["Short", "Medium", "Detailed"].map((l) => <Chip key={l} active={p.length === l} onClick={() => set({ length: l })}>{l}</Chip>)}</div>
          <p className="mt-5 mb-2 text-xs font-extrabold uppercase text-muted-foreground">Emoji</p>
          <div className="flex gap-2">{["None", "Minimal", "Match conversation"].map((l) => <Chip key={l} active={p.emoji === l} onClick={() => set({ emoji: l })}>{l}</Chip>)}</div>
          <Drawer.Close className="btn-3d mt-7 h-14 w-full rounded-full font-black" onClick={() => set({})}>Save profile</Drawer.Close>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
