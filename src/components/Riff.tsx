import happy from "@/assets/riff-happy.webp.asset.json";
import thinking from "@/assets/riff-thinking.webp.asset.json";
import wink from "@/assets/riff-wink.webp.asset.json";
import sleep from "@/assets/riff-sleep.webp.asset.json";
import pro from "@/assets/riff-pro.webp.asset.json";

export type Mood = "happy" | "thinking" | "wink" | "success" | "pro" | "sleep" | "curious";

const SRC: Record<Mood, string> = { happy: happy.url, curious: happy.url, thinking: thinking.url, wink: wink.url, success: wink.url, pro: pro.url, sleep: sleep.url };
const ANIM: Record<Mood, string> = {
  happy: "riff-breathe 3.2s ease-in-out infinite",
  curious: "riff-tilt 2.4s ease-in-out infinite",
  thinking: "riff-think 1.1s ease-in-out infinite",
  wink: "riff-hop 700ms cubic-bezier(.34,1.56,.64,1) both",
  success: "riff-hop 800ms cubic-bezier(.34,1.56,.64,1) both",
  pro: "riff-breathe 2.6s ease-in-out infinite",
  sleep: "riff-breathe 4.5s ease-in-out infinite",
};

/** Riff — Riffli's original 3D clay mascot. */
export function Riff({ mood = "happy", size = 120, className = "" }: { mood?: Mood; size?: number; className?: string }) {
  return (
    <span className={`relative inline-block shrink-0 ${className}`} style={{ width: size, height: size }}>
      <span className="absolute inset-x-[18%] bottom-[2%] h-[8%] rounded-[50%] bg-foreground/10 blur-[3px]" />
      <img
        src={SRC[mood]}
        alt="Riff"
        width={size}
        height={size}
        draggable={false}
        loading="eager"
        decoding="sync"
        className="relative size-full select-none object-contain"
        style={{ animation: ANIM[mood], transformOrigin: "50% 90%" }}
      />
      {/* preload the other poses */}
      <link rel="preload" as="image" href={thinking.url} />
    </span>
  );
}
