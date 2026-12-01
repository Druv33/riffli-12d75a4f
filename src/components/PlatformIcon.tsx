import { BriefcaseBusiness, Heart, MessageCircle } from "lucide-react";
import { PLATFORM_ICONS } from "@/lib/platform-icons";

export function PlatformIcon({ name, className = "size-10" }: { name: string; className?: string }) {
  const src = PLATFORM_ICONS[name];
  const Fallback = name === "Business chat" ? BriefcaseBusiness : name === "Other dating" ? Heart : MessageCircle;
  return <span className={`inline-flex shrink-0 items-center justify-center rounded-xl bg-card ${className}`}>
    {src ? <img src={src} alt={`${name} icon`} className="size-full rounded-[inherit] object-contain p-1" /> : <Fallback className="size-5 text-muted-foreground" />}
  </span>;
}