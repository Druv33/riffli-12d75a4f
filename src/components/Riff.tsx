export type Mood = "happy" | "thinking" | "wink" | "success" | "pro" | "sleep" | "curious";

/** Riff — Riffli's original peach speech-bubble mascot. */
export function Riff({ mood = "happy", size = 120, className = "" }: { mood?: Mood; size?: number; className?: string }) {
  const body =
    mood === "success" ? "riff-hop 900ms ease both" : mood === "thinking" ? "riff-think 1.2s ease-in-out infinite" : "riff-breathe 3.2s ease-in-out infinite";
  const closed = mood === "sleep";
  return (
    <svg viewBox="0 0 160 160" width={size} height={size} className={className} role="img" aria-label="Riff">
      <defs>
        <radialGradient id="rb" cx="38%" cy="30%" r="75%">
          <stop offset="0" stopColor="#FFE3C4" />
          <stop offset=".55" stopColor="#FFC08E" />
          <stop offset="1" stopColor="#F59E6B" />
        </radialGradient>
        <radialGradient id="rs" cx="50%" cy="50%" r="50%">
          <stop offset="0" stopColor="#7A5A3C" stopOpacity=".22" />
          <stop offset="1" stopColor="#7A5A3C" stopOpacity="0" />
        </radialGradient>
      </defs>
      <ellipse cx="80" cy="148" rx="40" ry="6" fill="url(#rs)" />
      <g style={{ animation: body, transformOrigin: "80px 140px" }}>
        <ellipse cx="62" cy="138" rx="11" ry="7" fill="#F59E6B" />
        <ellipse cx="98" cy="138" rx="11" ry="7" fill="#F59E6B" />
        <path d="M80 22c34 0 58 22 58 52s-24 52-58 52c-8 0-15-1-22-3l-20 12 5-19C31 107 22 91 22 74c0-30 24-52 58-52z" fill="url(#rb)" />
        <ellipse cx="60" cy="42" rx="16" ry="8" fill="#fff" opacity=".55" transform="rotate(-20 60 42)" />
        {mood === "pro" && <path d="M48 26l10 10 22-18 22 18 10-10-4 22H52z" fill="#E4DAFF" stroke="#B9A6F2" strokeWidth="2" />}
        <ellipse cx="50" cy="86" rx="9" ry="5" fill="#FF8FA3" opacity=".45" />
        <ellipse cx="110" cy="86" rx="9" ry="5" fill="#FF8FA3" opacity=".45" />
        {closed ? (
          <>
            <path d="M54 72q8 6 16 0M90 72q8 6 16 0" stroke="#3A2A33" strokeWidth="4" fill="none" strokeLinecap="round" />
            <text x="118" y="40" fontSize="16" fill="#B9A6F2" fontWeight="800">z</text>
          </>
        ) : (
          <g style={{ animation: "riff-blink 4s infinite", transformOrigin: "80px 70px" }}>
            <ellipse cx="62" cy="70" rx="9" ry="11" fill="#2A1E26" />
            {mood === "wink" ? (
              <path d="M90 72q8-7 16 0" stroke="#2A1E26" strokeWidth="4" fill="none" strokeLinecap="round" />
            ) : (
              <ellipse cx="98" cy={mood === "curious" ? 67 : 70} rx="9" ry="11" fill="#2A1E26" />
            )}
            <circle cx="65" cy="65" r="3.5" fill="#fff" />
            {mood !== "wink" && <circle cx="101" cy="65" r="3.5" fill="#fff" />}
          </g>
        )}
        {mood === "thinking" ? (
          <ellipse cx="80" cy="94" rx="5" ry="4" fill="#7A3B3B" />
        ) : (
          <path d={mood === "success" ? "M66 88q14 16 28 0z" : "M70 90q10 9 20 0"} stroke="#7A3B3B" strokeWidth="4" fill={mood === "success" ? "#7A3B3B" : "none"} strokeLinecap="round" />
        )}
        <circle cx="132" cy="44" r="7" fill="#E4DAFF" />
        <circle cx="144" cy="30" r="4" fill="#C3EEDC" />
      </g>
    </svg>
  );
}
