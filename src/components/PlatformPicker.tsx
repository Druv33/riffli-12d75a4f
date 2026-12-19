import { useState } from "react";
import { Drawer } from "vaul";
import { Check, ChevronDown, Search, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { PlatformIcon } from "./PlatformIcon";
import { PLATFORMS } from "@/lib/catalog";
import { setState, useStore } from "@/lib/store";

export function PlatformPicker() {
  const s = useStore();
  const [open, setOpen] = useState(false);
  const [q, setQ] = useState("");
  const count = Object.values(PLATFORMS)
    .flat()
    .filter((p) => p.toLowerCase().includes(q.toLowerCase())).length;
  return (
    <Drawer.Root open={open} onOpenChange={setOpen}>
      <Drawer.Trigger asChild>
        <Button
          variant="ghost"
          aria-label={`Choose platform, ${s.platform}`}
          className="h-11 gap-2 rounded-xl border border-border bg-card pl-1 pr-3 font-bold"
        >
          <PlatformIcon name={s.platform} className="size-8" />
          {s.platform}
          <ChevronDown className="size-4 text-muted-foreground" />
        </Button>
      </Drawer.Trigger>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/25" />
        <Drawer.Content className="sheet-panel fixed inset-x-0 bottom-0 z-50 mx-auto flex max-h-[85dvh] max-w-md flex-col rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1.5rem)] pt-3">
          <div className="mx-auto mb-5 h-1 w-10 rounded-full bg-border" />
          <div className="flex items-center justify-between">
            <Drawer.Title className="text-2xl font-bold">Choose an app</Drawer.Title>
            <Drawer.Close asChild>
              <Button size="icon" variant="ghost" aria-label="Close platform chooser">
                <X />
              </Button>
            </Drawer.Close>
          </div>
          <Drawer.Description className="mt-1 text-sm text-muted-foreground">
            Your conversation
          </Drawer.Description>
          <label className="my-4 flex h-12 items-center gap-2 rounded-xl border border-border bg-card px-3">
            <Search className="size-4 text-muted-foreground" />
            <input
              autoComplete="off"
              aria-label="Search platforms"
              placeholder="Search apps"
              value={q}
              onChange={(e) => setQ(e.target.value)}
              className="min-w-0 flex-1 bg-transparent outline-hidden"
            />
          </label>
          <div className="overflow-y-auto">
            {Object.entries(PLATFORMS).map(([category, platforms]) => {
              const matches = platforms.filter((p) => p.toLowerCase().includes(q.toLowerCase()));
              if (!matches.length) return null;
              return (
                <section key={category} className="mb-5">
                  <h3 className="mb-2 text-xs font-bold uppercase text-muted-foreground">
                    {category}
                  </h3>
                  <div className="grid grid-cols-2 gap-2">
                    {matches.map((p) => (
                      <Button
                        key={p}
                        variant="ghost"
                        aria-pressed={s.platform === p}
                        onClick={() => {
                          setState({ platform: p });
                          setOpen(false);
                          setQ("");
                        }}
                        className={`h-14 justify-start rounded-xl border px-2 text-left ${s.platform === p ? "border-accent-foreground/40 bg-accent" : "border-border bg-card"}`}
                      >
                        <PlatformIcon name={p} className="size-8" />
                        <span className="min-w-0 flex-1 whitespace-normal text-xs font-semibold leading-tight">
                          {p}
                        </span>
                        {s.platform === p && <Check className="size-3" />}
                      </Button>
                    ))}
                  </div>
                </section>
              );
            })}
            {!count && <p className="py-8 text-center text-muted-foreground">No apps found</p>}
          </div>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
