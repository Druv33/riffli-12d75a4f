import { useState, useEffect } from "react";
import { Riff, isAndroidApp } from "@/lib/native";
import { DEFAULT_PACKAGES } from "@/lib/app-packages";
const lookups = new Map<string, Promise<string | undefined>>();
import { BriefcaseBusiness, Heart } from "lucide-react";
import { PLATFORM_ICONS } from "@/lib/platform-icons";

const CUSTOM_ICON_STORAGE = "riffli-custom-app-icons-v1";
const memIconCache = new Map<string, string>();

export function saveCustomAppIcon(appName: string, iconDataUrl: string): void {
  if (!appName || !iconDataUrl) return;
  const key = appName.trim().toLowerCase();
  memIconCache.set(key, iconDataUrl);
  if (typeof window === "undefined") return;
  try {
    const map = JSON.parse(localStorage.getItem(CUSTOM_ICON_STORAGE) || "{}") as Record<
      string,
      string
    >;
    map[key] = iconDataUrl;
    localStorage.setItem(CUSTOM_ICON_STORAGE, JSON.stringify(map));
  } catch {
    /* In-memory cache keeps the icon available even if localStorage is full. */
  }
}

export function getCustomAppIcon(appName: string): string | null {
  const key = appName.trim().toLowerCase();
  const inMem = memIconCache.get(key);
  if (inMem) return inMem;
  if (typeof window === "undefined") return null;
  try {
    const map = JSON.parse(localStorage.getItem(CUSTOM_ICON_STORAGE) || "{}") as Record<
      string,
      string
    >;
    const found = map[key] || null;
    if (found) memIconCache.set(key, found);
    return found;
  } catch {
    return null;
  }
}

const CUSTOM_BRAND_STYLES: Record<string, { bg: string; fg: string; text: string }> = {
  yubo: { bg: "linear-gradient(135deg, #FFE135 0%, #FFB800 100%)", fg: "#1C1917", text: "Y" },
  spotify: { bg: "linear-gradient(135deg, #1ED760 0%, #1DB954 100%)", fg: "#FFFFFF", text: "♪" },
  happn: { bg: "linear-gradient(135deg, #00A8E8 0%, #007EA7 100%)", fg: "#FFFFFF", text: "h" },
  boo: { bg: "linear-gradient(135deg, #4FE3C1 0%, #2EC4B6 100%)", fg: "#0F172A", text: "B" },
  "dil mil": { bg: "linear-gradient(135deg, #FF4D6D 0%, #C9184A 100%)", fg: "#FFFFFF", text: "DM" },
  trulymadly: {
    bg: "linear-gradient(135deg, #FF5E7E 0%, #E63946 100%)",
    fg: "#FFFFFF",
    text: "TM",
  },
  quackquack: {
    bg: "linear-gradient(135deg, #FF7B54 0%, #E04F26 100%)",
    fg: "#FFFFFF",
    text: "QQ",
  },
  schmooze: { bg: "linear-gradient(135deg, #8B5CF6 0%, #6D28D9 100%)", fg: "#FFFFFF", text: "S" },
  grindr: { bg: "linear-gradient(135deg, #FFB703 0%, #FB8500 100%)", fg: "#1C1917", text: "G" },
  notion: { bg: "linear-gradient(135deg, #27272A 0%, #18181B 100%)", fg: "#FFFFFF", text: "N" },
  reddit: { bg: "linear-gradient(135deg, #FF5700 0%, #E03D00 100%)", fg: "#FFFFFF", text: "r/" },
  twitch: { bg: "linear-gradient(135deg, #9146FF 0%, #6441A5 100%)", fg: "#FFFFFF", text: "Tw" },
  swiggy: { bg: "linear-gradient(135deg, #FC8019 0%, #E86A00 100%)", fg: "#FFFFFF", text: "Sw" },
  zomato: { bg: "linear-gradient(135deg, #E23744 0%, #B81D29 100%)", fg: "#FFFFFF", text: "Z" },
  uber: { bg: "linear-gradient(135deg, #27272A 0%, #09090B 100%)", fg: "#FFFFFF", text: "U" },
  netflix: { bg: "linear-gradient(135deg, #E50914 0%, #B20710 100%)", fg: "#FFFFFF", text: "N" },
};

const PALETTES = [
  { bg: "linear-gradient(135deg, #FF6B4A 0%, #E84A27 100%)", fg: "#FFFFFF" },
  { bg: "linear-gradient(135deg, #6366F1 0%, #4338CA 100%)", fg: "#FFFFFF" },
  { bg: "linear-gradient(135deg, #0EA5E9 0%, #0369A1 100%)", fg: "#FFFFFF" },
  { bg: "linear-gradient(135deg, #EC4899 0%, #BE185D 100%)", fg: "#FFFFFF" },
  { bg: "linear-gradient(135deg, #F59E0B 0%, #D97706 100%)", fg: "#FFFFFF" },
  { bg: "linear-gradient(135deg, #14B8A6 0%, #0F766E 100%)", fg: "#FFFFFF" },
  { bg: "linear-gradient(135deg, #8B5CF6 0%, #6D28D9 100%)", fg: "#FFFFFF" },
];

function hashName(name: string): number {
  let h = 0;
  for (let i = 0; i < name.length; i++) h = (h * 31 + name.charCodeAt(i)) >>> 0;
  return h;
}

function getInitials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length >= 2) return `${parts[0]![0] || ""}${parts[1]![0] || ""}`.toUpperCase();
  return (name.trim().slice(0, 2) || "A").toUpperCase();
}

export function PlatformIcon({
  name,
  packageName,
  className = "size-10",
}: {
  name: string;
  packageName?: string;
  className?: string;
}) {
  const [broken, setBroken] = useState<string>();
  const [installed, setInstalled] = useState<{ name: string; icon: string } | null>(null);
  useEffect(() => {
    const pkg = packageName || DEFAULT_PACKAGES[name];
    if (!isAndroidApp() || !pkg || pkg === "riffli.device.home") return;
    let active = true;
    if (!lookups.has(pkg))
      lookups.set(
        pkg,
        Riff.getAppIcon({ packageName: pkg })
          .then((r) => r.icon)
          .catch(() => undefined),
      );
    void lookups.get(pkg)!.then((icon) => {
      if (!active || !icon?.startsWith("data:image/png;base64,")) return;
      if (getCustomAppIcon(name) !== icon) saveCustomAppIcon(name, icon);
      setInstalled({ name, icon });
    });
    return () => {
      active = false;
    };
  }, [name, packageName]);
  const cachedNativeIcon = installed?.name === name ? installed.icon : getCustomAppIcon(name);
  if (cachedNativeIcon && broken !== cachedNativeIcon) {
    return (
      <span
        className={`inline-flex shrink-0 items-center justify-center overflow-hidden rounded-xl ${className}`}
      >
        <img
          onError={() => setBroken(cachedNativeIcon)}
          src={cachedNativeIcon}
          alt={`${name} icon`}
          className="size-full object-contain"
        />
      </span>
    );
  }
  const src = PLATFORM_ICONS[name];
  if (src) {
    return (
      <span
        className={`inline-flex shrink-0 items-center justify-center rounded-xl bg-card ${className}`}
      >
        <img
          src={src}
          alt={`${name} icon`}
          className="size-full rounded-[inherit] object-contain p-1"
        />
      </span>
    );
  }
  if (name === "Business chat") {
    return (
      <span
        className={`inline-flex shrink-0 items-center justify-center rounded-xl bg-[#2B2623] text-white shadow-xs ${className}`}
      >
        <BriefcaseBusiness className="size-5" />
      </span>
    );
  }
  if (name === "Other dating") {
    return (
      <span
        className={`inline-flex shrink-0 items-center justify-center rounded-xl text-white shadow-xs ${className}`}
        style={{ background: "linear-gradient(135deg, #FF5A7A 0%, #E11D48 100%)" }}
      >
        <Heart className="size-5 fill-current" />
      </span>
    );
  }
  const key = name.trim().toLowerCase();
  const brand = CUSTOM_BRAND_STYLES[key];
  const palette = brand || PALETTES[hashName(key) % PALETTES.length]!;
  const text = brand ? brand.text : getInitials(name);
  return (
    <span
      className={`inline-flex shrink-0 items-center justify-center rounded-xl font-display text-sm font-black tracking-tight shadow-xs ${className}`}
      style={{ background: palette.bg, color: palette.fg }}
      aria-hidden="true"
    >
      {text}
    </span>
  );
}
