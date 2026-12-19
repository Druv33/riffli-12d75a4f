import { useEffect, useRef, useState, type CSSProperties } from "react";
import { ArrowRight, Sun } from "lucide-react";
import { Character, Wordmark } from "./PhoneStory";
import { haptic } from "./Shell";
import "./bloom.css";

export function BloomIntro({
  onDone,
  onLogin,
}: {
  onDone: () => void;
  onLogin?: (() => void) | undefined;
}) {
  const [sun, move] = useState(0);
  const [open, finish] = useState(false);
  const dragging = useRef(false);
  const frame = useRef(0);
  const current = useRef(0);
  const advance = useRef<number | undefined>(undefined);
  const stop = () => {
    cancelAnimationFrame(frame.current);
    window.clearTimeout(advance.current);
  };
  useEffect(
    () => () => {
      cancelAnimationFrame(frame.current);
      window.clearTimeout(advance.current);
    },
    [],
  );
  function doneSoon() {
    advance.current = window.setTimeout(onDone, 760);
  }
  function position(v: number) {
    const next = Math.max(0, Math.min(100, v));
    if (dragging.current && Math.floor(next / 25) !== Math.floor(current.current / 25)) haptic(7);
    current.current = next;
    move(next);
  }
  function bloom() {
    stop();
    finish(true);
    haptic(24);
    const from = current.current;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches || from === 100) {
      position(100);
      doneSoon();
      return;
    }
    const start = performance.now();
    const tick = (now: number) => {
      const p = Math.min(1, (now - start) / Math.max(160, (100 - from) * 8.4));
      position(from + (100 - from) * p * p * (3 - 2 * p));
      if (p < 1) frame.current = requestAnimationFrame(tick);
      else doneSoon();
    };
    frame.current = requestAnimationFrame(tick);
  }
  function grow(v: number) {
    stop();
    position(v);
    if (v < 90) finish(false);
    if (!dragging.current && v >= 90) bloom();
  }
  const t = sun / 100,
    split = t * t * (3 - 2 * t);
  return (
    <main
      className={"rt-shell rb-garden" + (open ? " bloomed" : "")}
      style={{ "--sun": t, "--split": split, "--rise": Math.sin(Math.PI * t) } as CSSProperties}
    >
      <header>
        <Wordmark />
        <button type="button" onClick={onDone}>
          Skip intro
        </button>
      </header>
      <section aria-live="polite">
        <h1>
          {open ? (
            <>
              One Riff.
              <br />
              Two ways to help.
            </>
          ) : (
            <>
              A little help
              <br />
              that <em>grows.</em>
            </>
          )}
        </h1>
        <p>
          {open
            ? "Tap the flower for a reply. Ask the arrow to help with a task."
            : "Meet Riff, the little flower that lives on your screen."}
        </p>
      </section>
      <div className="rb-stage">
        <div className="rb-light" />
        <div className="rb-rays" aria-hidden="true" />
        <svg viewBox="0 0 350 340" aria-hidden="true">
          <defs>
            <linearGradient id="rb-stem">
              <stop stopColor="#62894e" />
              <stop offset=".7" stopColor="#a5c257" />
              <stop offset="1" stopColor="#708c31" />
            </linearGradient>
            <linearGradient id="rb-leaf" x2=".72" y2=".85">
              <stop stopColor="#f7ffb0" />
              <stop offset=".5" stopColor="#aaca59" />
              <stop offset="1" stopColor="#467332" />
            </linearGradient>
            <linearGradient id="rb-fill">
              <stop stopColor="#1e6048" />
              <stop offset=".11" stopColor="#529364" />
              <stop offset=".31" stopColor="#b8d68b" />
              <stop offset=".5" stopColor="#84b775" />
              <stop offset=".8" stopColor="#3c875f" />
              <stop offset="1" stopColor="#134c40" />
            </linearGradient>
            <linearGradient id="rb-glaze" x2="0" y2="1">
              <stop stopColor="#073c27" stopOpacity=".76" />
              <stop offset=".38" stopColor="#1c5740" stopOpacity=".2" />
              <stop offset=".6" stopColor="#cbffbd" stopOpacity=".09" />
              <stop offset="1" stopColor="#06392d" stopOpacity=".59" />
            </linearGradient>
            <linearGradient id="rb-rim" x2="0" y2="1">
              <stop stopColor="#e4ffba" />
              <stop offset=".22" stopColor="#e8ffb3" stopOpacity=".42" />
              <stop offset=".6" stopColor="#fff" stopOpacity="0" />
              <stop offset="1" stopColor="#0a4733" stopOpacity=".74" />
            </linearGradient>
            <radialGradient id="rb-soil">
              <stop stopColor="#915533" />
              <stop offset="1" stopColor="#502b1c" />
            </radialGradient>
            <path id="rb-pot" d="M114 263 L236 263 L225 308 Q224 318 175 319 Q126 318 125 308Z" />
            <clipPath id="rb-clip">
              <use href="#rb-pot" />
            </clipPath>
            <pattern id="rb-speck" width="27" height="16" patternUnits="userSpaceOnUse">
              <path
                d="M2 3h.4 M18 9h.35 M8 12h.1 M24 14h.1"
                stroke="#143124"
                opacity=".46"
                strokeWidth="1"
                strokeLinecap="round"
              />
              <path
                d="M12 5h.65 M3 9h.15 M24 2h.3"
                stroke="#ffffd9"
                opacity=".66"
                strokeWidth="1.15"
                strokeLinecap="round"
              />
            </pattern>
          </defs>
          <ellipse
            cx="174"
            cy="316"
            rx="81"
            ry="9"
            fill="#a3411b"
            opacity=".21"
            style={{ filter: "blur(6px)" }}
          />
          <ellipse
            cx="175"
            cy="316"
            rx="48"
            ry="5"
            fill="#633922"
            opacity=".22"
            style={{ filter: "blur(2px)" }}
          />
          <use href="#rb-pot" fill="url(#rb-fill)" />
          <g clipPath="url(#rb-clip)">
            {Array.from({ length: 13 }, (_, i) => {
              const dx = (i - 6) * 9.6;
              return (
                <path
                  key={i}
                  d={`M${175 + dx} 278 l${-dx * 0.16} 34`}
                  strokeWidth={i % 2 ? 1.5 : 1}
                  strokeLinecap="round"
                  stroke={i % 2 ? "#f5ffbb" : "#153b2a"}
                  opacity={i % 2 ? 0.29 : 0.12}
                />
              );
            })}
          </g>
          <use href="#rb-pot" fill="url(#rb-speck)" />
          <use href="#rb-pot" fill="url(#rb-glaze)" />
          <ellipse cx="175" cy="260" rx="68" ry="12" fill="#aadc90" />
          <ellipse cx="175" cy="260" rx="58" ry="8" fill="url(#rb-soil)" />
          <g className="rb-stalk">
            <path
              d="M175 265 Q182 256 174 230 T176 146"
              fill="none"
              stroke="url(#rb-stem)"
              strokeWidth="10"
              strokeLinecap="round"
            />
            <path d="M176 253 Q123 257 101 213 Q161 193 176 253Z" fill="url(#rb-leaf)" />
            <path d="M176 253 Q147 223 101 213 Q158 193 176 253Z" fill="#d6ed76" opacity=".57" />
            <path d="M176 232 Q183 164 248 182 Q236 231 176 232Z" fill="url(#rb-leaf)" />
            <path d="M176 232 Q197 197 248 182 Q234 230 176 232Z" fill="#628431" opacity=".37" />
          </g>
          {["url(#rb-fill)", "url(#rb-rim)", "url(#rb-speck)"].map((fill) => (
            <path
              key={fill}
              fill={fill}
              d="M107 259 C109 273 241 273 243 259 L242 271 C241 286 109 286 108 271 Z"
            />
          ))}
          <path
            d="M111 263 C124 272 229 274 240 263 M119 257 Q140 252 161 253"
            fill="none"
            stroke="#f3ffce"
            strokeWidth="1.6"
            strokeLinecap="round"
            opacity=".77"
          />
          <path
            d="M131 273 q5 1 12 1"
            stroke="#fffdd4"
            strokeWidth="4"
            strokeLinecap="round"
            opacity=".68"
          />
          <path
            d="M129 288 l3 13"
            stroke="#fcffc4"
            strokeWidth="3"
            strokeLinecap="round"
            opacity=".44"
          />
          <g fill="#fff9d9" className="rb-sparks">
            <path d="M52 108q0 16 12 16-12 1-12 16-1-15-13-16 12 0 13-16M286 44q1 17 14 18-13 0-14 17-1-17-13-17 12 0 13-18" />
            <circle cx="79" cy="77" r="4" />
            <circle cx="292" cy="161" r="4" />
          </g>
        </svg>
        {Array.from({ length: 15 }, (_, i) => {
          const u = Math.min(1, Math.max(0, (t - i * 0.035) * 2.25));
          return (
            <i
              aria-hidden="true"
              key={i}
              className="rb-seed"
              style={{
                left: 50 + Math.sin(i * 7.5) * u * 45 + "%",
                top: 74 - u * (37 + 3 * (i % 9)) + "%",
                opacity: Math.sin(u * Math.PI),
                transform: "rotate(" + (i * 38 + u * 200) + "deg)",
              }}
            />
          );
        })}
        <div className="rb-bloom">
          <Character size={178} />
        </div>
        <div className="rb-arrow" aria-hidden="true">
          <Character red size={137} />
        </div>
        <div className="rb-names" aria-hidden={!open}>
          <b>Reply</b>
          <b>Assistant</b>
        </div>
      </div>
      <footer>
        <label className="rb-slide">
          <span>
            {open ? "Welcome to Riffli" : "Slide the sun to bloom"} <ArrowRight size={16} />
          </span>
          <div className="rb-track" aria-hidden="true">
            <div />
          </div>
          <div className="rb-sun" aria-hidden="true">
            <Sun size={31} strokeWidth={2} />
          </div>
          <div className="rb-trail" aria-hidden="true">
            {Array.from({ length: 13 }, (_, i) => {
              const f = Math.min(1, Math.max(0, (t - 0.072 * i) * 4.4));
              return (
                <i
                  key={i}
                  style={{
                    left: 7.2 * i + "%",
                    opacity: Math.sin(Math.PI * f),
                    transform: `translate(${Math.sin(i * 69) * f * 26}px, ${-f * (36 + 14 * (i % 4))}px) rotate(${f * 180 + i * 23}deg) scale(${0.5 + 0.6 * f})`,
                  }}
                />
              );
            })}
          </div>
          <input
            type="range"
            aria-label="Slide the sun to bloom"
            aria-valuetext={open ? "Bloomed" : Math.round(sun) + "%"}
            onKeyDown={(e) => {
              if (e.key === "Enter" || e.key === " ") {
                e.preventDefault();
                bloom();
              }
            }}
            min="0"
            max="100"
            value={Math.round(sun)}
            onPointerDown={(e) => {
              stop();
              dragging.current = true;
              e.currentTarget.setPointerCapture?.(e.pointerId);
            }}
            onPointerUp={(e) => {
              dragging.current = false;
              grow(Number(e.currentTarget.value));
            }}
            onPointerCancel={() => {
              dragging.current = false;
              finish(false);
              position(0);
            }}
            onChange={(e) => grow(Number(e.target.value))}
          />
        </label>
        <div className="rb-links">
          <button type="button" className="rb-alt" onClick={open ? onDone : bloom}>
            {open ? "See how it works" : "Tap to bloom"}
          </button>
          {onLogin && (
            <button type="button" className="rb-login" onClick={onLogin}>
              Log in <ArrowRight size={16} />
            </button>
          )}
        </div>
      </footer>
    </main>
  );
}
