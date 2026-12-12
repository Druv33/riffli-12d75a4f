import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute } from "@tanstack/react-router";
import { useState } from "react";
import { Drawer } from "vaul";
import { Search, ChevronRight, Plus, X } from "lucide-react";
import { toast } from "sonner";
import { PlatformIcon } from "@/components/PlatformIcon";
import { SheetPicker } from "@/components/SheetPicker";
import { Shell, Chip } from "@/components/Shell";
import { AppGate } from "@/components/AppGate";
import { Switch } from "@/components/ui/switch";
import { Riff, isAndroidApp } from "@/lib/native";
import { DEFAULT_PACKAGES } from "@/lib/app-routing";
import { PLATFORMS, TONES, LANGUAGES } from "@/lib/catalog";
import { useStore, setState, type AppProfile } from "@/lib/store";
import { savePersonalisation, saveAppControl, useAccount, useRefreshAccount } from "@/lib/account";

export const Route = createFileRoute("/apps")({
  head: () =>
    pageMeta(
      "Apps & bubble controls · Riffli",
      "Choose where Floating Riff appears and personalize its language, tone and smart mode for each app.",
    ),
  component: AppsPage,
});
function AppsPage() {
  return (
    <AppGate>
      <Shell>
        <Apps />
      </Shell>
    </AppGate>
  );
}

const ALL_APPS = Object.values(PLATFORMS)
  .flat()
  .filter((a) => a !== "Other App");

function Apps() {
  const s = useStore();
  const account = useAccount();
  const refresh = useRefreshAccount();
  const [q, setQ] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const [add, setAdd] = useState(false);
  const [customName, setCustomName] = useState("");
  const [customPackage, setCustomPackage] = useState("");
  const openTool = (action: "dating" | "interests" | "album") => {
    const userId = account.session?.user.id;
    if (userId)
      Riff.localControls({ userId, action }).catch(() =>
        toast.error("Install the latest Riffli APK to open this tool."),
      );
  };
  const customApps = (account.data?.apps ?? []).map((a) => a.app_name);
  const visibleApps = [...new Set([...ALL_APPS, ...customApps])];
  const isEnabled = (app: string) =>
    account.data?.apps.find((a) => a.app_name === app)?.enabled ?? true;
  const toggle = async (app: string, enabled: boolean) => {
    try {
      await saveAppControl(
        app,
        enabled,
        account.data?.apps.find((a) => a.app_name === app)?.mode || "reply",
        DEFAULT_PACKAGES[app] ||
          account.data?.apps.find((a) => a.app_name === app)?.package_name ||
          undefined,
      );
      refresh();
      toast.success(`${app} bubble ${enabled ? "on" : "off"}`);
    } catch (e) {
      toast.error(e instanceof Error ? e.message : "Could not save");
    }
  };
  return (
    <>
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-[30px] font-black">Apps</h1>
          <p className="font-semibold text-muted-foreground">Riff appears only where you want.</p>
        </div>
        <Button
          variant="ghost"
          onClick={() => setAdd(true)}
          aria-label="Add custom app"
          className="grid size-11 place-items-center rounded-full bg-primary text-primary-foreground"
        >
          <Plus className="size-5" />
        </Button>
      </div>
      <div className="mt-5 flex items-center gap-2 rounded-2xl border border-border bg-card px-4 py-3">
        <Search className="size-4 text-muted-foreground" />
        <input
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder="Search apps"
          aria-label="Search apps"
          className="min-w-0 flex-1 bg-transparent font-semibold outline-hidden"
        />
      </div>
      {isAndroidApp() && (
        <section className="mt-4 rounded-[22px] bg-card p-4 shadow-sm">
          <h2 className="font-display text-lg font-extrabold">On this phone</h2>
          <p className="mt-1 text-sm text-muted-foreground">
            Other dating recognizes many new apps by name. Add any it misses and choose what matters
            to you.
          </p>
          <div className="mt-3 flex flex-wrap gap-2">
            <Button variant="secondary" onClick={() => openTool("dating")}>
              Add dating apps
            </Button>
            <Button variant="secondary" onClick={() => openTool("interests")}>
              My interests
            </Button>
          </div>
          <div className="mt-4 border-t border-border pt-4">
            <h3 className="font-bold">Album review</h3>
            <p className="my-2 text-sm text-muted-foreground">
              Find exact copies and shortlist clear shots. Originals stay untouched.
            </p>
            <Button className="w-full" onClick={() => openTool("album")}>
              Choose an album
            </Button>
          </div>
        </section>
      )}
      {visibleApps
        .filter((app) => app.toLowerCase().includes(q.toLowerCase()))
        .map((app) => (
          <div
            key={app}
            className="flex min-h-[74px] items-center gap-3 border-b border-border py-3"
          >
            <button
              onClick={() => setOpen(app)}
              className="flex min-w-0 flex-1 items-center gap-3 text-left"
            >
              <PlatformIcon name={app} className="size-11" />
              <span className="min-w-0 flex-1">
                <span className="block truncate font-bold">{app}</span>
                <span className="text-xs font-semibold text-muted-foreground">
                  {s.profiles[app]
                    ? `${s.profiles[app].tone} · ${s.profiles[app].language}`
                    : account.data?.apps.find((a) => a.app_name === app)?.mode === "assistant"
                      ? "Smart screen assistant"
                      : "Auto-tone · Auto language"}
                </span>
              </span>
              <ChevronRight className="size-4 text-muted-foreground" />
            </button>
            <Switch
              checked={isEnabled(app)}
              onCheckedChange={(v) => toggle(app, v)}
              aria-label={`${app} floating bubble`}
            />
          </div>
        ))}
      <ProfileSheet
        app={open}
        onClose={() => setOpen(null)}
        enabled={open ? isEnabled(open) : false}
        onToggle={(v) => open && toggle(open, v)}
      />
      <Drawer.Root open={add} onOpenChange={setAdd}>
        <Drawer.Portal>
          <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" />
          <Drawer.Content className="fixed inset-x-0 bottom-0 z-50 mx-auto max-w-md rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3">
            <div className="mx-auto mb-4 h-1.5 w-12 rounded-full bg-border" />
            <div className="flex items-center justify-between">
              <div>
                <Drawer.Title className="text-2xl font-black">Add any app</Drawer.Title>
                <Drawer.Description className="text-sm text-muted-foreground">
                  Use its Android package name for reliable detection.
                </Drawer.Description>
              </div>
              <Drawer.Close className="grid size-9 place-items-center rounded-full bg-muted">
                <X className="size-4" />
              </Drawer.Close>
            </div>
            <label className="mt-5 block text-sm font-bold">
              App name
              <input
                value={customName}
                onChange={(e) => setCustomName(e.target.value.slice(0, 40))}
                placeholder="e.g. Notion"
                className="mt-2 h-12 w-full rounded-2xl border border-border bg-card px-4 outline-hidden"
              />
            </label>
            <label className="mt-4 block text-sm font-bold">
              Android package (optional)
              <input
                value={customPackage}
                onChange={(e) => setCustomPackage(e.target.value.slice(0, 100))}
                placeholder="e.g. notion.id"
                className="mt-2 h-12 w-full rounded-2xl border border-border bg-card px-4 outline-hidden"
              />
            </label>
            <Button
              variant="tactile"
              disabled={!customName.trim()}
              className="mt-5 h-13 w-full"
              onClick={async () => {
                try {
                  await saveAppControl(customName, true, "assistant", customPackage);
                  refresh();
                  setAdd(false);
                  setCustomName("");
                  setCustomPackage("");
                  toast.success("Custom app added");
                } catch (e) {
                  toast.error(e instanceof Error ? e.message : "Could not add app");
                }
              }}
            >
              Add & enable bubble
            </Button>
          </Drawer.Content>
        </Drawer.Portal>
      </Drawer.Root>
    </>
  );
}

function ProfileSheet({
  app,
  onClose,
  enabled,
  onToggle,
}: {
  app: string | null;
  onClose: () => void;
  enabled: boolean;
  onToggle: (v: boolean) => void;
}) {
  const s = useStore();
  const account = useAccount();
  const refresh = useRefreshAccount();
  const p: AppProfile = (app && s.profiles[app]) || {
    tone: s.style,
    language: s.language,
    length: s.length,
    emoji: s.emoji,
  };
  const set = (patch: Partial<AppProfile>) =>
    app && setState((st) => ({ profiles: { ...st.profiles, [app]: { ...p, ...patch } } }));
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
              <Drawer.Description className="text-sm text-muted-foreground">
                Personal style & floating controls
              </Drawer.Description>
            </div>
          </div>
          <div className="mt-4 flex items-center justify-between rounded-2xl bg-muted p-3">
            <span className="text-sm font-extrabold">Floating Riff bubble</span>
            <Switch checked={enabled} onCheckedChange={onToggle} />
          </div>
          <div className="min-h-0 flex-1 overflow-y-auto pb-4">
            <p className="mb-2 mt-4 text-xs font-extrabold uppercase text-muted-foreground">
              Default smart mode
            </p>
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
                saveAppControl(
                  app,
                  enabled,
                  v,
                  DEFAULT_PACKAGES[app] ||
                    account.data?.apps.find((a) => a.app_name === app)?.package_name ||
                    undefined,
                )
                  .then(async () => {
                    await refresh();
                    toast.success("Default mode saved");
                  })
                  .catch(() => toast.error("Could not save mode"))
              }
              triggerClassName="w-full"
            />
            <p className="mb-2 mt-5 text-xs font-extrabold uppercase text-muted-foreground">Tone</p>
            <div className="flex flex-wrap gap-2">
              {TONES.map((t) => (
                <Chip key={t} active={p.tone === t} onClick={() => set({ tone: t })}>
                  {t}
                </Chip>
              ))}
            </div>
            <p className="mb-2 mt-5 text-xs font-extrabold uppercase text-muted-foreground">
              Language
            </p>
            <SheetPicker
              title={`${app ?? "App"} language`}
              description="Choose default reply language"
              value={p.language}
              options={LANGUAGES.map((l) => ({
                value: l,
                label: l === "Auto" ? "Auto-match conversation" : l,
              }))}
              onChange={(v) => set({ language: v })}
              triggerClassName="w-full h-12"
            />
            <p className="mb-2 mt-5 text-xs font-extrabold uppercase text-muted-foreground">
              Length
            </p>
            <div className="flex gap-2">
              {["Short", "Medium", "Detailed"].map((l) => (
                <Chip key={l} active={p.length === l} onClick={() => set({ length: l })}>
                  {l}
                </Chip>
              ))}
            </div>
          </div>
          <Drawer.Close asChild>
            <Button
              variant="tactile"
              className="mt-3 h-12 w-full shrink-0"
              onClick={async () => {
                if (!app) return;
                set({});
                try {
                  await savePersonalisation();
                  await saveAppControl(
                    app,
                    enabled,
                    account.data?.apps.find((a) => a.app_name === app)?.mode || "reply",
                    DEFAULT_PACKAGES[app] ||
                      account.data?.apps.find((a) => a.app_name === app)?.package_name ||
                      undefined,
                  );
                  await refresh();
                } catch {
                  toast.error("Could not sync your app preferences.");
                }
              }}
            >
              Done
            </Button>
          </Drawer.Close>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
