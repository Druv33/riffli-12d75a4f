import { useState } from "react";
import { Drawer } from "vaul";
import { Check, ChevronDown, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { haptic } from "./Shell";

export type PickerOption = { value: string; label: string; hint?: string };

/** Native-feeling bottom sheet picker — replaces HTML <select> so Android never shows a web radio dialog. */
export function SheetPicker({
  title,
  description,
  value,
  options,
  onChange,
  ariaLabel,
  triggerClassName = "",
}: {
  title: string;
  description?: string;
  value: string;
  options: (string | PickerOption)[];
  onChange: (value: string) => void;
  ariaLabel?: string;
  triggerClassName?: string;
}) {
  const [open, setOpen] = useState(false);
  const items: PickerOption[] = options.map((o) => (typeof o === "string" ? { value: o, label: o } : o));
  const current = items.find((i) => i.value === value)?.label ?? value;
  const hasSelection = Boolean(value && value.trim().length > 0);

  return (
    <Drawer.Root open={open} onOpenChange={setOpen}>
      <Drawer.Trigger asChild>
        <Button
          type="button"
          variant="ghost"
          aria-label={ariaLabel ?? `${title}: ${current}`}
          onClick={() => haptic()}
          className={`press h-11 min-w-0 max-w-full justify-between gap-2 overflow-hidden rounded-2xl border px-3.5 text-sm font-bold transition-colors ${
            hasSelection
              ? "border-[#F1C7B6] bg-[#FFF6F1] text-[#1C1917] shadow-[0_2px_6px_rgba(238,83,54,0.08)]"
              : "border-border bg-card text-foreground"
          } ${triggerClassName}`}
        >
          <span className="min-w-0 flex-1 truncate text-left">{current}</span>
          <ChevronDown className={`size-4 shrink-0 ${hasSelection ? "text-[#EE5336]" : "text-muted-foreground"}`} />
        </Button>
      </Drawer.Trigger>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-50 bg-foreground/30 backdrop-blur-[2px]" />
        <Drawer.Content className="sheet-panel fixed inset-x-0 bottom-0 z-50 mx-auto flex max-h-[82dvh] max-w-md flex-col rounded-t-[28px] bg-background px-5 pb-[max(env(safe-area-inset-bottom),1.25rem)] pt-3">
          <div className="mx-auto mb-4 h-1.5 w-11 rounded-full bg-border" />
          <div className="flex items-center justify-between">
            <Drawer.Title className="font-display text-2xl font-extrabold">{title}</Drawer.Title>
            <Drawer.Close asChild>
              <Button size="icon" variant="ghost" aria-label={`Close ${title}`} className="rounded-full">
                <X className="size-5" />
              </Button>
            </Drawer.Close>
          </div>
          {description && <Drawer.Description className="mt-1 text-sm font-medium text-muted-foreground">{description}</Drawer.Description>}
          <div className="mt-4 min-h-0 flex-1 space-y-2 overflow-y-auto pb-2">
            {items.map((item, i) => {
              const active = item.value === value;
              return (
                <Button
                  key={item.value}
                  type="button"
                  variant="ghost"
                  aria-pressed={active}
                  style={{ animationDelay: `${Math.min(i, 8) * 28}ms` }}
                  onClick={() => {
                    haptic(12);
                    onChange(item.value);
                    setOpen(false);
                  }}
                  className={`anim-pop press flex h-auto w-full items-center justify-between rounded-2xl border-2 px-4 py-3.5 text-left transition-colors ${
                    active
                      ? "border-[#EE5336] bg-[#FFF1EB] text-[#1C1917] shadow-[0_2px_10px_rgba(238,83,54,0.12)]"
                      : "border-border bg-card text-foreground"
                  }`}
                >
                  <span className="min-w-0 flex-1 pr-3">
                    <span className="block text-[15px] font-bold leading-snug">{item.label}</span>
                    {item.hint && <span className="mt-0.5 block text-xs font-medium text-muted-foreground">{item.hint}</span>}
                  </span>
                  <span className={`grid size-6 shrink-0 place-items-center rounded-full border-2 transition-all ${active ? "scale-110 border-[#EE5336] bg-[#EE5336] text-white" : "border-border"}`}>
                    {active && <Check className="size-3.5" strokeWidth={3.5} />}
                  </span>
                </Button>
              );
            })}
          </div>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}