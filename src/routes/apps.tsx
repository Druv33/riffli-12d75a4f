import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute } from "@tanstack/react-router";
import { useState } from "react";
import { Drawer } from "vaul";
import { Search, ChevronRight, Plus, X, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { PlatformIcon } from "@/components/PlatformIcon";
import { SheetPicker } from "@/components/SheetPicker";
import { Shell, Chip } from "@/components/Shell";
import { AppGate } from "@/components/AppGate";
import { Switch } from "@/components/ui/switch";
import { PLATFORMS, TONES, LANGUAGES, toneLabel } from "@/lib/catalog";
import { useStore, setState, type AppProfile } from "@/lib/store";
import { deleteAppControl, saveAppControl, useAccount, useRefreshAccount } from "@/lib/account";

export const Route = createFileRoute("/apps")({
  head: () => pageMeta("Apps & bubble controls · Riffli", "Choose where Floating Riff appears and personalize its language, tone and smart mode for each app."),
  component: AppsPage,
});
function AppsPage() { return <AppGate><Shell><Apps /></Shell></AppGate>; }

const DEFAULT_PACKAGES: Record<string, string> = {
  WhatsApp: "com.whatsapp",
  "WhatsApp Business": "com.whatsapp.w4b",
  Telegram: "org.telegram.messenger",
  Signal: "org.thoughtcrime.securesms",
  "Google Messages": "com.google.android.apps.messaging",
  Messenger: "com.facebook.orca",
  Discord: "com.discord",
  Instagram: "com.instagram.android",
  Snapchat: "com.snapchat.android",
  X: "com.twitter.android",
  Facebook: "com.facebook.katana",
  Tinder: "com.tinder",
  Bumble: "com.bumble.app",
  Hinge: "co.hinge.app",
  OkCupid: "com.okcupid.okcupid",
  Badoo: "com.badoo.mobile",
  Aisle: "com.aisle.app",
  Yubo: "co.yellw.yellowapp",
  Spotify: "com.spotify.music",
  LinkedIn: "com.linkedin.android",
  Slack: "com.Slack",
  Teams: "com.microsoft.teams",
  Gmail: "com.google.android.gm",
  Chrome: "com.android.chrome",
  ChatGPT: "com.openai.chatgpt",
  Gemini: "com.google.android.apps.bard",
  Claude: "com.anthropic.claude",
  Gallery: "com.miui.gallery",
  "Google Photos": "com.google.android.apps.photos",
  YouTube: "com.google.android.youtube",
  Threads: "com.instagram.barcelona",
  Pinterest: "com.pinterest",
  Files: "com.google.android.apps.nbu.files",
  "Google Keep": "com.google.android.keep",
  "Google Docs": "com.google.android.apps.docs",
  Amazon: "in.amazon.mShop.android.shopping",
  Flipkart: "com.flipkart.android",
};
const ALL_APPS = Object.values(PLATFORMS).flat().filter((a) => a !== "Other App");
const BUILTIN_SET = new Set(ALL_APPS);

function inferPackageForName(name: string): string | undefined {
  const trimmed = name.trim();
  if (DEFAULT_PACKAGES[trimmed]) return DEFAULT_PACKAGES[trimmed];
  const lower = trimmed.toLowerCase();
  for (const [k, v] of Object.entries(DEFAULT_PACKAGES)) {
    if (k.toLowerCase() === lower) return v;
  }
  return undefined;
}

function Apps() {
  const s = useStore();
  const account = useAccount();
  const refresh = useRefreshAccount();
  const [q, setQ] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const [add, setAdd] = useState(false);
  const [customName, setCustomName] = useState("");
  const [customPackage, setCustomPackage] = useState("");
  const customApps = (account.data?.apps ?? []).map((a) => a.app_name);
  const visibleApps = [...new Set([...ALL_APPS, ...customApps])];
  const isEnabled = (app: string) => account.data?.apps.find((a) => a.app_name === app)?.enabled ?? true;
  const toggle = async (app: string, enabled: boolean) => {
    try {
      const existingPkg = account.data?.apps.find((a) => a.app_name === app)?.package_name ?? undefined;
      await saveAppControl(
        app,
        enabled,
        account.data?.apps.find((a) => a.app_name === app)?.mode || "reply",
        existingPkg || inferPackageForName(app),
      );
      refresh();
      toast.success(`${app} bubble ${enabled ? "on" : "off"}`);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not save");
    }
  };
  const removeCustomApp = async (app: string) => {
    try {
      await deleteAppControl(app);
      setOpen(null);
      refresh();
      toast.success(`Removed ${app}`);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not remove app");
    }
  };

  return <>
    <div className="flex items-center justify-between">
      <div>
        <h1 className="text-[30px] font-black">Apps</h1>
        <p className="font-semibold text-muted-foreground">Riff appears only where you want.</p>
      </div>
      <Button variant="ghost" onClick={() => setAdd(true)} aria-label="Add custom app" className="grid size-11 place-items-center rounded-full bg-primary text-primary-foreground shadow-xs">
        <Plus className="size-5" />
      </Button>
    </div>

    <div className="mt-5 flex items-center gap-2 rounded-2xl border border-border bg-card px-4 py-3">
      <Search className="size-4 text-muted-foreground" />
      <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search apps" aria-label="Search apps" className="min-w-0 flex-1 bg-transparent font-semibold outline-hidden" />
    </div>

    <div className="mt-4 rounded-2xl border border-border bg-accent/80 p-3.5 text-xs font-bold leading-relaxed text-accent-foreground">
      Everything is on by default. In Gallery, YouTube, Spotify or any dating app, tap Riff for instant replies, comments, profile tips, or hands-free commands.
    </div>

    {visibleApps.filter((app) => app.toLowerCase().includes(q.toLowerCase())).map((app) => (
      <div key={app} className="flex min-h-[74px] items-center gap-3 border-b border-border py-3">
        <button onClick={() => setOpen(app)} className="flex min-w-0 flex-1 items-center gap-3 text-left">
          <PlatformIcon name={app} className="size-11" />
          <span className="min-w-0 flex-1">
            <span className="block truncate font-bold">{app}</span>
            <span className="text-xs font-semibold text-muted-foreground">
              {s.profiles[app]
                ? `${toneLabel(s.profiles[app].tone)} · ${s.profiles[app].language}`
                : account.data?.apps.find((a) => a.app_name === app)?.mode === "assistant"
                  ? "Smart screen assistant"
                  : "Auto-tone · Auto language"}
            </span>
          </span>
          <ChevronRight className="size-4 text-muted-foreground" />
        </button>
        <Switch checked={isEnabled(app)} onCheckedChange={(v) => toggle(app, v)} aria-label={`${app} floating bubble`} />
      </div>
    ))}

    <ProfileSheet
      app={open}
      isCustom={Boolean(open && !BUILTIN_SET.has(open))}
      onClose={() => setOpen(null)}
      enabled={open ? isEnabled(open) : false}
      onToggle={(v) => open && toggle(open, v)}
      onDelete={() => open && void removeCustomApp(open)}
    />

    <Drawer.Root open={add} onOpenChange={setAdd}>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" />
        <Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto max-w-md rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3">
          <div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" />
          <div className="flex items-center justify-between">
            <div>
              <Drawer.Title className="text-2xl font-black">Add any app</Drawer.Title>
              <Drawer.Description className="text-sm text-muted-foreground">Just type the app name — Riff detects it automatically.</Drawer.Description>
            </div>
            <Drawer.Close className="grid size-9 place-items-center rounded-full bg-muted"><X className="size-4" /></Drawer.Close>
          </div>
          <label className="mt-5 block text-sm font-bold">
            App name
            <input value={customName} onChange={(e) => setCustomName(e.target.value.slice(0, 40))} placeholder="e.g. Yubo, Spotify, Notion" className="mt-2 h-12 w-full rounded-2xl border border-border bg-card px-4 outline-hidden" />
          </label>
          <label className="mt-4 block text-sm font-bold">
            Android package (optional)
            <input value={customPackage} onChange={(e) => setCustomPackage(e.target.value.slice(0, 100))} placeholder="Auto-detected if left blank" className="mt-2 h-12 w-full rounded-2xl border border-border bg-card px-4 outline-hidden" />
          </label>
          <Button
            variant="tactile"
            disabled={!customName.trim()}
            className="mt-5 h-13 w-full"
            onClick={async () => {
              try {
                const name = customName.trim();
                const pkg = customPackage.trim() || inferPackageForName(name);
                await saveAppControl(name, true, "assistant", pkg);
                refresh();
                setAdd(false);
                setCustomName("");
                setCustomPackage("");
                toast.success(`${name} added & bubble enabled`);
              } catch (e) {
                toast.error(e instanceof Error ? e.message : "Could not add app");
              }
            }}
          >
            Add &amp; enable bubble
          </Button>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  </>;
}

function ProfileSheet({
  app,
  isCustom,
  onClose,
  enabled,
  onToggle,
  onDelete,
}: {
  app: string | null;
  isCustom: boolean;
  onClose: () => void;
  enabled: boolean;
  onToggle: (v: boolean) => void;
  onDelete: () => void;
}) {
  const s = useStore();
  const account = useAccount();
  const p: AppProfile = (app && s.profiles[app]) || { tone: s.style, language: s.language, length: s.length, emoji: s.emoji };
  const set = (patch: Partial<AppProfile>) => app && setState((st) => ({ profiles: { ...st.profiles, [app]: { ...p, ...patch } } }));

  return (
    <Drawer.Root open={!!app} onOpenChange={(o) => !o && onClose()}>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" />
        <Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto flex max-h-[88dvh] max-w-md flex-col rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3">
          <div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" />
          <div className="flex items-center gap-3">
            {app && <PlatformIcon name={app} className="size-12" />}
            <div className="flex-1">
              <Drawer.Title className="text-2xl font-bold">{app}</Drawer.Title>
              <Drawer.Description className="text-sm text-muted-foreground">Personal style &amp; floating controls</Drawer.Description>
            </div>
            {isCustom && (
              <Button
                variant="ghost"
                onClick={onDelete}
                aria-label={`Remove ${app}`}
                className="press flex items-center gap-1.5 rounded-full bg-destructive/10 px-3 py-2 text-xs font-extrabold text-destructive"
              >
                <Trash2 className="size-3.5" />
                Delete
              </Button>
            )}
          </div>
          <div className="mt-4 flex items-center justify-between rounded-2xl bg-muted p-3">
            <span className="text-sm font-extrabold">Floating Riff bubble</span>
            <Switch checked={enabled} onCheckedChange={onToggle} />
          </div>
          <div className="min-h-0 flex-1 overflow-y-auto pb-4">
            <p className="mb-2 mt-4 text-xs font-extrabold uppercase text-muted-foreground">Default smart mode</p>
            <SheetPicker
              title="Default mode"
              description="You can change it in the popup anytime"
              value={account.data?.apps.find((a) => a.app_name === app)?.mode || "reply"}
              options={[
                { value: "reply", label: "Reply to chats" },
                { value: "assistant", label: "Smart screen assistant" },
                { value: "summary", label: "Summarize & explain" },
                { value: "guide", label: "Guide me" },
              ]}
              onChange={(v) =>
                app &&
                saveAppControl(app, enabled, v, inferPackageForName(app))
                  .then(() => toast.success("Default mode saved"))
                  .catch(() => toast.error("Could not save mode"))
              }
              triggerClassName="w-full"
            />
            <p className="mb-2 mt-5 text-xs font-extrabold uppercase text-muted-foreground">Tone</p>
            <div className="flex flex-wrap gap-2">
              {TONES.map((t) => (
                <Chip key={t} active={p.tone === t} onClick={() => set({ tone: t })}>
                  {toneLabel(t)}
                </Chip>
              ))}
            </div>
            <p className="mb-2 mt-5 text-xs font-extrabold uppercase text-muted-foreground">Language</p>
            <SheetPicker
              title={`${app ?? "App"} language`}
              description="Choose default reply language"
              value={p.language}
              options={LANGUAGES.map((l) => ({ value: l, label: l === "Auto" ? "Auto-match conversation" : l }))}
              onChange={(v) => set({ language: v })}
              triggerClassName="w-full h-12"
            />
            <p className="mb-2 mt-5 text-xs font-extrabold uppercase text-muted-foreground">Length</p>
            <div className="flex gap-2">
              {["Short", "Medium", "Detailed"].map((l) => (
                <Chip key={l} active={p.length === l} onClick={() => set({ length: l })}>
                  {l}
                </Chip>
              ))}
            </div>
          </div>
          <Drawer.Close asChild>
            <Button variant="tactile" className="mt-3 h-12 w-full shrink-0" onClick={() => set({})}>
              Done
            </Button>
          </Drawer.Close>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
