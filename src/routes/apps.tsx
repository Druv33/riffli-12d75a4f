import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute } from "@tanstack/react-router";
import { useState } from "react";
import { Drawer } from "vaul";
import { Search, ChevronRight } from "lucide-react";
import { PlatformIcon } from "@/components/PlatformIcon";
import { SheetPicker } from "@/components/SheetPicker";
import { Shell, Chip } from "@/components/Shell";
import { PLATFORMS, TONES, LANGUAGES } from "@/lib/catalog";
import { useStore, setState, type AppProfile } from "@/lib/store";

export const Route = createFileRoute("/apps")({
  head: () => pageMeta("Your apps · Riffli", "Personalize your tone, language and reply style for messaging, social, dating and work apps."),
  component: Apps,
});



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
      <p className="font-semibold text-muted-foreground">Your apps. Your way of replying.</p>
      <div className="mt-5 flex items-center gap-2 rounded-xl border border-border bg-card px-4 py-3">
        <Search className="size-4 text-muted-foreground" />
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search apps" aria-label="Search apps" className="min-w-0 flex-1 bg-transparent font-semibold outline-hidden" />
      </div>
      <Button variant="ghost" onClick={enableAll} className="btn-3d mt-4 h-12 w-full rounded-full font-black">Enable all profiles</Button>
      {Object.entries(PLATFORMS).map(([cat, list]) => {
        const items = list.filter((p) => p.toLowerCase().includes(q.toLowerCase()));
        if (!items.length) return null;
        return (
          <section key={cat} className="mt-6">
            <h2 className="mb-2 text-xs font-extrabold uppercase tracking-wider text-muted-foreground">{cat}</h2>
            <div className="divide-y divide-border">
              {items.map((p) => (
                <Button variant="ghost" key={p} onClick={() => setOpen(p)} className="flex h-auto min-h-18 w-full items-center gap-3 px-4 py-3.5 text-left active:bg-muted">
                  <PlatformIcon name={p} className="size-11" />
                  <span className="min-w-0 flex-1">
                    <span className="block truncate font-bold">{p}</span>
                    <span className="text-xs font-semibold text-muted-foreground">{s.profiles[p] ? `${s.profiles[p].tone} · ${s.profiles[p].language}` : "Uses your default style"}</span>
                  </span>
                  <ChevronRight className="size-4 text-muted-foreground" />
                </Button>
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
        <Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto flex max-h-[85dvh] max-w-md flex-col rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3">
          <div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" />
          <div className="flex items-center gap-3">{app && <PlatformIcon name={app} className="size-12" />}<Drawer.Title className="text-2xl font-bold">{app}</Drawer.Title></div>
          <Drawer.Description className="mt-2 text-sm text-muted-foreground">Personal reply style</Drawer.Description>
          <div className="min-h-0 flex-1 overflow-y-auto pb-4">
          <p className="mt-4 mb-2 text-xs font-extrabold uppercase text-muted-foreground">Tone</p>
          <div className="flex flex-wrap gap-2">{TONES.map((t) => <Chip key={t} active={p.tone === t} onClick={() => set({ tone: t })}>{t}</Chip>)}</div>
          <p className="mt-5 mb-2 text-xs font-extrabold uppercase text-muted-foreground">Language</p>
          <SheetPicker
            title={`${app ?? "App"} language`}
            description="Choose default reply language for this app"
            value={p.language}
            options={LANGUAGES.map((l) => ({ value: l, label: l === "Auto" ? "Auto-match conversation" : l }))}
            onChange={(v) => set({ language: v })}
            triggerClassName="w-full h-12"
          />
          <p className="mt-5 mb-2 text-xs font-extrabold uppercase text-muted-foreground">Length</p>
          <div className="flex gap-2">{["Short", "Medium", "Detailed"].map((l) => <Chip key={l} active={p.length === l} onClick={() => set({ length: l })}>{l}</Chip>)}</div>
          <p className="mt-5 mb-2 text-xs font-extrabold uppercase text-muted-foreground">Emoji</p>
          <div className="flex flex-wrap gap-2">{["None", "Minimal", "Match conversation"].map((l) => <Chip key={l} active={p.emoji === l} onClick={() => set({ emoji: l })}>{l}</Chip>)}</div>
          </div>
          <Drawer.Close asChild><Button variant="tactile" className="mt-3 h-12 w-full shrink-0" onClick={() => set({})}>Save profile</Button></Drawer.Close>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
