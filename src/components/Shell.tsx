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
        <div className="nav-glass grid grid-cols-4 rounded-[22px] p-1.5">
          {tabs.map(({ to, label, Icon }) => (
            <Link
              key={to}
              to={to}
              className="press flex flex-col items-center gap-0.5 rounded-2xl py-2 text-[11px] font-bold text-muted-foreground transition-colors"
              activeProps={{ className: "bg-foreground text-background shadow-xs" }}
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
          ? "border-foreground bg-foreground text-background shadow-xs"
          : "border-border bg-card text-foreground/80 hover:border-foreground/25"
      }`}
    >
      {children}
    </Button>
  );
}

export function haptic(ms = 12) {
  if (typeof navigator !== "undefined" && "vibrate" in navigator) navigator.vibrate(ms);
}
