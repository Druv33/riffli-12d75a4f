import { useRef, useState, type CSSProperties } from "react";
import { ArrowRight, Sun } from "lucide-react";
import { Character, Wordmark } from "./PhoneStory";
import { haptic } from "./Shell";
import "./bloom.css";

export function BloomIntro({ onDone }: { onDone: () => void }) {
  const [sun, move] = useState(0);
  const [open, finish] = useState(false);
  const dragging = useRef(false);
  const grow = (v: number) => {
    if (!dragging.current && v >= 88) {
      haptic();
      finish(true);
      move(100);
    } else move(v);
  };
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
              <stop stopColor="#265b49" />
              <stop offset=".19" stopColor="#76ad81" />
              <stop offset=".37" stopColor="#b7dca0" />
              <stop offset=".65" stopColor="#69ad81" />
              <stop offset="1" stopColor="#20534a" />
            </linearGradient>
            <linearGradient id="glaze" x2="0" y2="1">
              <stop stopColor="#113627" stopOpacity=".55" />
              <stop offset=".48" stopColor="#ffffff" stopOpacity="0" />
              <stop offset="1" stopColor="#153f32" stopOpacity=".38" />
            </linearGradient>
            <pattern id="flecks" width="13" height="9" patternUnits="userSpaceOnUse">
              <circle cx="3" cy="6" r=".75" fill="#18342b" opacity=".36" />
              <circle cx="10" cy="2" r=".9" fill="#ffffde" opacity=".55" />
            </pattern>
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
          {["url(#glaze)", "url(#flecks)"].map((fill) => (
            <path key={fill} d="M121 267 Q175 277 229 267 L219 303 Q175 318 131 303Z" fill={fill} />
          ))}
          <rect x="114" y="257" width="122" height="23" rx="11" fill="url(#rb-fill)" />
          <path
            d="M119 268 Q175 280 231 268"
            stroke="#f6ffdb"
            opacity=".65"
            fill="none"
            strokeWidth="2"
          />
          <ellipse cx="175" cy="260" rx="51" ry="6" fill="#8c4926" />
          <path d="M176 260v-11" stroke="url(#rb-stem)" strokeWidth="10" />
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
          {open && <b>Reply</b>}
        </div>
        <div className="rb-arrow" aria-hidden={!open}>
          <Character red size={137} />
          {open && <b>Assistant</b>}
        </div>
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
                onPointerDown={(e) => {
                  dragging.current = true;
                  e.currentTarget.setPointerCapture(e.pointerId);
                }}
                onPointerUp={(e) => {
                  dragging.current = false;
                  grow(Number(e.currentTarget.value));
                }}
                onPointerCancel={() => {
                  dragging.current = false;
                  move(0);
                }}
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
