import { useRef, useState, type CSSProperties } from "react";
import { ArrowRight, Sparkles, Sun } from "lucide-react";
import { Character, Wordmark } from "./PhoneStory";
import { haptic } from "./Shell";
import "./bloom.css";

const PETALS = [
  { x: 18, delay: 0, dur: 1.6, size: 10, color: "#ffe28a" },
  { x: 34, delay: 0.12, dur: 1.9, size: 12, color: "#ff9d6c" },
  { x: 50, delay: 0.05, dur: 1.7, size: 11, color: "#fff2a8" },
  { x: 66, delay: 0.2, dur: 1.85, size: 13, color: "#ffb786" },
  { x: 82, delay: 0.08, dur: 1.65, size: 10, color: "#ffe28a" },
  { x: 26, delay: 0.28, dur: 2.0, size: 9, color: "#ff7d4d" },
  { x: 74, delay: 0.24, dur: 1.75, size: 9, color: "#fff7c2" },
];

export function BloomIntro({ onDone }: { onDone: () => void }) {
  const [sun, move] = useState(0);
  const lastTick = useRef(0);
  const open = sun === 100;

  const grow = (v: number) => {
    if (open) return;
    if (v >= 88) {
      haptic(28);
      move(100);
      return;
    }
    const bucket = Math.floor(v / 22);
    if (bucket > lastTick.current) {
      lastTick.current = bucket;
      haptic(10);
    }
    move(v);
  };

  const slideLabel =
    sun >= 60 ? "Almost blooming!" : sun >= 18 ? "Keep sliding the sun…" : "Slide the sun to bloom";

  return (
    <main
      className={"rt-shell rb-garden" + (open ? " bloomed" : "") + (sun > 6 ? " sliding" : "")}
      style={{ "--sun": sun / 100 } as CSSProperties}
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
        <div className="rb-rays" aria-hidden="true" />
        <div className="rb-light" aria-hidden="true" />
        <div className="rb-particles" aria-hidden="true">
          {PETALS.map((p, idx) => (
            <span
              key={idx}
              className="rb-petal"
              style={
                {
                  left: `${p.x}%`,
                  width: `${p.size}px`,
                  height: `${p.size}px`,
                  background: p.color,
                  animationDelay: `${p.delay}s`,
                  animationDuration: `${p.dur}s`,
                } as CSSProperties
              }
            />
          ))}
        </div>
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
            <linearGradient id="rb-fill" x2=".35" y2=".98">
              <stop stopColor="#fffbe6" />
              <stop offset=".46" stopColor="#ffb786" />
              <stop offset="1" stopColor="#f0693a" />
            </linearGradient>
          </defs>
          <ellipse
            cx="174"
            cy="303"
            rx="81"
            ry="10"
            fill="#A03609"
            opacity=".17"
            style={{ filter: "blur(6px)" }}
          />
          <g className="rb-stalk">
            <path
              d="M175 293 Q182 256 174 230 T176 146"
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
          <path d="M121 267 Q175 277 229 267 L219 303 Q175 318 131 303Z" fill="url(#rb-fill)" />
          <rect x="114" y="257" width="122" height="23" rx="11" fill="url(#rb-fill)" />
          <ellipse cx="175" cy="260" rx="51" ry="6" fill="#8c4926" />
          <path d="M176 260v-11" stroke="url(#rb-stem)" strokeWidth="10" />
          <g fill="#fff9d9" className="rb-sparks">
            <path d="M52 108q0 16 12 16-12 1-12 16-1-15-13-16 12 0 13-16M286 44q1 17 14 18-13 0-14 17-1-17-13-17 12 0 13-18" />
            <circle cx="79" cy="77" r="4" />
            <circle cx="292" cy="161" r="4" />
          </g>
        </svg>
        <div className="rb-bloom">
          <Character size={178} />
          {open && <b>Reply</b>}
        </div>
        {open && (
          <div className="rb-arrow">
            <Character red size={137} />
            <b>Assistant</b>
          </div>
        )}
      </div>
      <footer>
        {open ? (
          <button type="button" className="rt-next" onClick={onDone}>
            See how it works <ArrowRight />
          </button>
        ) : (
          <>
            <label className="rb-slide">
              <div className="rb-slide-fill" aria-hidden="true" />
              <span className="rb-slide-text">{slideLabel}</span>
              {sun >= 60 ? <Sparkles size={17} className="rb-slide-icon" /> : <ArrowRight size={18} className="rb-slide-icon" />}
              <i>
                <Sun />
              </i>
              <input
                type="range"
                aria-label="Slide the sun to bloom"
                min="0"
                max="100"
                value={sun}
                onChange={(e) => grow(Number(e.target.value))}
              />
            </label>
            <button className="rb-alt" type="button" onClick={() => grow(100)}>
              Or tap to bloom
            </button>
          </>
        )}
      </footer>
    </main>
  );
}
