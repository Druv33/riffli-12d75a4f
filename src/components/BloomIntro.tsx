import { useState, type CSSProperties } from "react";
import { ArrowRight, Sun } from "lucide-react";
import { Character, Wordmark } from "./PhoneStory";
import { haptic } from "./Shell";
import "./bloom.css";

export function BloomIntro({ onDone }: { onDone: () => void }) {
  const [sun, move] = useState(0);
  const open = sun === 100;
  const grow = (v: number) => {
    if (open) return;
    if (v >= 88) haptic();
    move(v >= 88 ? 100 : v);
  };
  return (
    <main
      className={"rt-shell rb-garden" + (open ? " bloomed" : "")}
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
        <div className="rb-light" />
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
              <span>Slide the sun to bloom</span>
              <ArrowRight size={18} />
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
