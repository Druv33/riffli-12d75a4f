import { Link } from "@tanstack/react-router";
import { MessageCircleHeart, LayoutGrid, Bookmark, Settings2 } from "lucide-react";
import type { ReactNode } from "react";
import { Button } from "@/components/ui/button";

const tabs = [
  { to: "/", label: "Reply", Icon: MessageCircleHeart },
  { to: "/apps", label: "Apps", Icon: LayoutGrid },
  { to: "/saved", label: "Saved", Icon: Bookmark },
  { to: "/you", label: "Settings", Icon: Settings2 },
] as const;

export function Shell({ children }: { children: ReactNode }) {
  return (
    <div className="mx-auto min-h-dvh max-w-md bg-background pb-28">
      <div className="px-5 pt-[max(env(safe-area-inset-top),1.25rem)]">{children}</div>
      <nav className="fixed inset-x-0 bottom-0 z-40 mx-auto max-w-md px-4 pb-[max(env(safe-area-inset-bottom),0.75rem)]">
        <div className="nav-glass grid grid-cols-4 gap-1 rounded-[22px] p-1.5">
          {tabs.map(({ to, label, Icon }) => (
            <Link
              key={to}
              to={to}
              className="press flex flex-col items-center gap-0.5 rounded-2xl border border-transparent py-2 text-[11px] font-bold text-muted-foreground transition-all"
              activeProps={{
                className:
                  "border-[#EBE1D6] bg-white text-[#1C1917] shadow-[0_3px_10px_rgba(28,25,23,0.08)] [&_svg]:text-[#EE5336]",
              }}
              activeOptions={{ exact: true }}
            >
              <Icon className="size-5" strokeWidth={2.3} />
              {label}
            </Link>
          ))}
        </div>
      </nav>
    </div>
  );
}

export function Chip({ active, onClick, children }: { active?: boolean; onClick?: () => void; children: ReactNode }) {
  return (
    <Button
      variant="ghost"
      type="button"
      onClick={onClick}
      className={`press h-auto shrink-0 whitespace-nowrap rounded-full border px-3.5 py-2 text-sm font-bold transition-all ${
        active
          ? "border-[#E5C8B5] bg-gradient-to-b from-white to-[#FFF7EF] text-[#1C1917] shadow-[0_2px_8px_rgba(238,83,54,0.14),inset_0_1px_0_rgba(255,255,255,0.95)] ring-1 ring-[#EE5336]/20"
          : "border-border/80 bg-card text-foreground/75 hover:border-[#E5C8B5]/80 hover:text-foreground"
      }`}
    >
      {children}
    </Button>
  );
}

export function haptic(ms = 12) {
  if (typeof navigator !== "undefined" && "vibrate" in navigator) navigator.vibrate(ms);
}
