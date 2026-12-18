import { useState } from "react";
import { Drawer } from "vaul";
import {
  Check,
  ChevronDown,
  X,
  Search,
  Languages,
  Sparkles,
  Smile,
  Leaf,
  Heart,
  Laugh,
  Lightbulb,
  PartyPopper,
  Zap,
  HandHeart,
  BriefcaseBusiness,
  HeartHandshake,
  Target,
  Waves,
  Feather,
  type LucideIcon,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import { haptic } from "./Shell";

export type PickerOption = { value: string; label: string; hint?: string };
const tones: Record<string, LucideIcon> = {
  Auto: Sparkles,
  Natural: Leaf,
  Friendly: Smile,
  Funny: Laugh,
  Witty: Lightbulb,
  Playful: PartyPopper,
  Confident: Zap,
  Romantic: Heart,
  Caring: HandHeart,
  Professional: BriefcaseBusiness,
  Polite: HeartHandshake,
  Direct: Target,
  Calm: Waves,
  Mature: Feather,
};
const scripts: Record<string, string> = {
  English: "English",
  Hindi: "हिन्दी",
  Gujarati: "ગુજરાતી",
  Marathi: "मराठी",
  Punjabi: "ਪੰਜਾਬੀ",
  Bengali: "বাংলা",
  Tamil: "தமிழ்",
  Telugu: "తెలుగు",
  Kannada: "ಕನ್ನಡ",
  Malayalam: "മലയാളം",
  Urdu: "اردو",
  Arabic: "العربية",
  Spanish: "Español",
  French: "Français",
  German: "Deutsch",
  Portuguese: "Português",
  Indonesian: "Bahasa Indonesia",
  Korean: "한국어",
  Japanese: "日本語",
};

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
  const [query, search] = useState("");
  const items = options.map((o): PickerOption =>
    typeof o === "string" ? { value: o, label: o } : o,
  );
  const current = items.find((i) => i.value === value)?.label ?? value;
  const tone =
    items.some((i) => i.value === "Natural") && items.some((i) => i.value === "Confident");
  const lang = items.some((i) => i.value === "English") && items.some((i) => i.value === "Hindi");
  const Leading = lang ? Languages : tone ? (tones[value] ?? Sparkles) : null;
  const matches = items.filter((i) =>
    (i.label + " " + (lang ? (scripts[i.value] ?? "") : ""))
      .toLowerCase()
      .includes(query.trim().toLowerCase()),
  );
  return (
    <Drawer.Root
      open={open}
      onOpenChange={(v) => {
        setOpen(v);
        search("");
      }}
    >
      <Drawer.Trigger asChild>
        <Button
          type="button"
          variant="ghost"
          aria-label={ariaLabel ?? title + " · " + current}
          onClick={() => haptic()}
          className={
            "press flex h-11 min-w-0 max-w-full items-center justify-between gap-2 overflow-hidden rounded-2xl border border-[#efd3c0] bg-[#fff7ed] px-3.5 font-semibold text-[#3d2920] " +
            triggerClassName
          }
        >
          {Leading && <Leading className="size-[19px] shrink-0 text-[#c64a22]" />}
          <span className="min-w-0 flex-1 truncate text-left">{current}</span>
          <ChevronDown className="size-4 shrink-0 text-[#bb4827]" />
        </Button>
      </Drawer.Trigger>
      <Drawer.Portal>
        <Drawer.Overlay className="fixed inset-0 z-[80] bg-[#23170e]/40 backdrop-blur-[3px]" />
        <Drawer.Content className="picker-sheet fixed inset-x-0 bottom-0 z-[81] mx-auto flex max-h-[84dvh] max-w-md flex-col rounded-t-[32px] bg-[#fffbf5] px-5 pt-3 pb-[max(env(safe-area-inset-bottom),1.25rem)] text-[#261e1b] outline-none">
          <div className="mx-auto mb-4 h-[5px] w-11 shrink-0 rounded-full bg-[#e7dcd2]" />
          <div className="flex shrink-0 items-center justify-between">
            <Drawer.Title className="font-display text-[26px] leading-tight font-extrabold tracking-tight">
              {title}
            </Drawer.Title>
            <Drawer.Close asChild>
              <button
                className="grid size-10 place-items-center rounded-full bg-[#f4ede6]"
                aria-label={"Close " + title}
              >
                <X size={19} />
              </button>
            </Drawer.Close>
          </div>
          <Drawer.Description className="mb-4 mt-1 text-[14px] text-[#716054]">
            {description ??
              (tone
                ? "Choose how your replies should sound."
                : lang
                  ? "Pick a default or let Riff follow each chat."
                  : "Choose one option.")}
          </Drawer.Description>
          {!tone && items.length > 10 && (
            <label className="mb-3 flex min-h-12 shrink-0 items-center gap-2 rounded-2xl border border-[#e6dcd2] bg-white px-4">
              <Search size={17} />
              <input
                aria-label={"Search " + title}
                placeholder={lang ? "Search languages" : "Search options"}
                type="search"
                value={query}
                onChange={(e) => search(e.target.value)}
                className="w-full min-w-0 bg-transparent text-base outline-none"
              />
            </label>
          )}
          <div className={"picker-list " + (tone ? "tone-list" : "")} key={query}>
            {matches.map((item, i) => {
              const active = item.value === value;
              const Icon = tone ? tones[item.value] : null;
              const hint =
                item.hint ??
                (lang && scripts[item.value] !== item.label ? scripts[item.value] : undefined);
              return (
                <button
                  key={item.value}
                  type="button"
                  aria-pressed={active}
                  onClick={() => {
                    haptic(12);
                    onChange(item.value);
                    setOpen(false);
                    search("");
                  }}
                  className={item.value === "Auto" ? "is-auto" : ""}
                >
                  {Icon && (
                    <i data-shade={i % 4}>
                      <Icon size={17} />
                    </i>
                  )}
                  <span>
                    {item.label}
                    {hint && <small dir="auto">{hint}</small>}
                  </span>
                  {active && (
                    <b>
                      <Check size={13} strokeWidth={3.5} />
                    </b>
                  )}
                </button>
              );
            })}
            {!matches.length && (
              <p className="py-6 text-center text-[#716054]">No matches. Try another spelling.</p>
            )}
          </div>
        </Drawer.Content>
      </Drawer.Portal>
    </Drawer.Root>
  );
}
