import { copyText } from "@/lib/clipboard";
import { useState, useEffect, type ReactNode } from "react";
import {
  ArrowLeft,
  ArrowUp,
  BatteryFull,
  Bookmark,
  Check,
  CheckCheck,
  ChevronLeft,
  ChevronRight,
  Copy,
  EllipsisVertical,
  Heart,
  MessageCircle,
  Phone,
  Play,
  Send,
  Signal,
  Video,
  Wifi,
} from "lucide-react";
import friend from "../../android/app/src/main/res/drawable-nodpi/riff_bloom.webp";
import assistant from "../../android/app/src/main/res/drawable-nodpi/riff_arrow.webp";
import { photo, type Scene } from "@/lib/tour";
import { haptic } from "./Shell";

export function Character({ red = false, size = 44 }: { red?: boolean; size?: number }) {
  return (
    <img
      aria-hidden="true"
      alt=""
      width={size}
      height={size}
      src={red ? assistant : friend}
      draggable={false}
      className="rt-character"
      style={{ width: size, height: size }}
    />
  );
}

export function HintHand({ label = "Tap here" }: { label?: string }) {
  return (
    <span className="rt-hand" aria-hidden="true">
      <b>{label}</b>
      <svg width="45" height="37" viewBox="0 0 54 44" fill="none">
        <path
          d="M5 17c-3 0-4-6 1-7l21-1-6-4c-3-3 0-6 4-5l16 7c6 3 9 9 9 14v6c0 9-6 14-14 14H22c-6 0-8-5-4-8-7 0-8-6-3-8-6 0-7-7 0-7z"
          transform="translate(1 2) scale(.97)"
          fill="#FFC558"
          stroke="#703713"
          strokeWidth="2"
          strokeLinejoin="round"
        />
        <path
          d="M14 19h10m-9 7h10m-7 8h8M5 15l16-1"
          stroke="#A95116"
          strokeWidth="1.6"
          strokeLinecap="round"
        />
      </svg>
    </span>
  );
}

export function Wordmark() {
  return (
    <span className="rt-logo">
      riffli<span>.</span>
    </span>
  );
}

export function PhoneFrame({ children, kind = "" }: { children: ReactNode; kind?: string }) {
  return (
    <div className={"rt-device " + kind}>
      <div className="rt-glass">
        <div className="rt-status" aria-hidden="true">
          <span>9:41</span>
          <i />
          <span>
            <Signal size={12} />
            <Wifi size={12} />
            <BatteryFull size={15} />
          </span>
        </div>
        {children}
        <span className="rt-gesture" aria-hidden="true" />
      </div>
    </div>
  );
}

function Header({ scene }: { scene: Scene }) {
  return (
    <div className="rt-thread-head">
      <ArrowLeft size={17} />
      <img src={photo(scene)} alt="" />
      <div>
        <strong>{scene.person}</strong>
        <small>{scene.channel}</small>
      </div>
      <Video size={16} />
      <Phone size={14} />
      <EllipsisVertical size={16} />
    </div>
  );
}

function ModeBar({ red }: { red: boolean }) {
  return (
    <div className="rt-modes">
      <Character red={red} size={25} />
      <div>
        <span className={!red ? "lit" : ""}>Reply</span>
        <span className={red ? "lit" : ""}>Assistant</span>
      </div>
      <span>×</span>
    </div>
  );
}

function Thread({ scene, cover = false }: { scene: Scene; cover?: boolean }) {
  return (
    <>
      <Header scene={scene} />
      {cover && <img className="rt-thread-image" src={photo(scene)} alt="" />}
      <div className="rt-sent">
        {scene.outgoing} <CheckCheck size={13} />
      </div>
      <div className="rt-received">
        {scene.line}
        <time>9:41</time>
      </div>
    </>
  );
}

function Reel({ scene }: { scene: Scene }) {
  return (
    <div
      className="rt-reel"
      style={{
        backgroundImage:
          "linear-gradient(to bottom,#1c120637,transparent 30%,#29180dac),url(" +
          photo(scene) +
          ")",
      }}
    >
      <b>Reels</b>
      <span className="rt-reel-icons">
        <Heart />
        <MessageCircle />
        <Send />
        <Bookmark />
      </span>
      <div>
        <strong>{scene.context}</strong>
        <p>{scene.detail}</p>
      </div>
    </div>
  );
}

export function CoverPhone({ scene }: { scene: Scene }) {
  const red = scene.key === "creator";
  const answer = scene.examples[red ? 0 : scene.key === "client" ? 1 : 0]!;
  return (
    <div className="rt-cover-product" aria-label="Example in a phone">
      <PhoneFrame kind="rt-hero-phone">
        {red ? <Reel scene={scene} /> : <Thread scene={scene} cover />}
      </PhoneFrame>
      <div className={"rt-preview-panel rt-float " + (red ? "is-red" : "")}>
        <div className="rt-hero-orb">
          <Character red={red} size={50} />
        </div>
        <ModeBar red={red} />
        <div className="rt-draft">
          <div>
            <b>{red ? "Reel hook" : answer[0] + "  ·  1/3"}</b>
            <Copy size={14} />
            <Bookmark size={14} />
          </div>
          {red ? scene.result : answer[1]}
        </div>
      </div>
    </div>
  );
}

export function TryReply({
  scene,
  selected,
  onPick,
  startAt,
}: {
  scene: Scene;
  selected: number | null;
  onPick: (value: number) => void;
  startAt: number;
}) {
  const [open, setOpen] = useState(false);
  const [index, setIndex] = useState(selected ?? startAt);
  const [touch, setTouch] = useState<number | null>(null);
  const [draft, setDraft] = useState(
    selected === null ? "" : (scene.examples[selected]![1] as string),
  );
  const active = scene.examples[index]!;
  function choose() {
    haptic(18);
    setDraft(active[1]);
    onPick(index);
    setOpen(false);
  }
  function slide(delta: number) {
    haptic();
    setIndex((n) => (n + delta + 3) % 3);
  }
  return (
    <PhoneFrame kind="rt-trial">
      <Thread scene={scene} />
      <div className="rt-live-space">
        {!open && (
          <button
            type="button"
            aria-label="Open Reply bubble"
            onClick={() => {
              haptic();
              setOpen(true);
            }}
            className="rt-bubble"
          >
            <Character size={52} />
            <HintHand label={draft ? "Try another" : "Tap Riff"} />
          </button>
        )}
        {open ? (
          <div className="rt-preview-panel rt-prompt">
            <ModeBar red={false} />
            <div
              className="rt-draft-row"
              onTouchStart={(e) => setTouch(e.touches[0]!.clientX)}
              onTouchEnd={(e) => {
                const delta =
                  e.changedTouches[0]!.clientX - (touch ?? e.changedTouches[0]!.clientX);
                if (Math.abs(delta) > 32) slide(delta < 0 ? 1 : -1);
                setTouch(null);
              }}
            >
              <button type="button" aria-label="Previous reply" onClick={() => slide(-1)}>
                <ChevronLeft size={19} />
              </button>
              <button
                className="rt-draft"
                type="button"
                onClick={choose}
                aria-label={"Insert " + active[0] + " draft"}
              >
                <b>
                  {active[0]} · {index + 1}/3
                </b>
                <span>{active[1]}</span>
              </button>
              <button type="button" aria-label="Next reply" onClick={() => slide(1)}>
                <ChevronRight size={19} />
              </button>
            </div>
            <small>Swipe to compare · Tap a reply to insert</small>
          </div>
        ) : draft ? (
          <div className="rt-draft-label">
            <Check size={16} />
            Draft inserted · Nothing sent
          </div>
        ) : null}
      </div>
      <div className="rt-input">
        <textarea
          aria-label="Practice draft"
          value={draft}
          placeholder="Message"
          maxLength={200}
          rows={draft ? 3 : 1}
          onChange={(e) => setDraft(e.target.value)}
        />
        <span>
          <Send size={16} />
        </span>
      </div>
    </PhoneFrame>
  );
}

export function TryAssistant({
  scene,
  done,
  onDone,
}: {
  scene: Scene;
  done: boolean;
  onDone: () => void;
}) {
  const [open, setOpen] = useState(done);
  const [answered, setAnswered] = useState(done);
  const [copied, setCopied] = useState(false);
  function reveal() {
    haptic();
    if (!open) setOpen(true);
    else {
      setAnswered(true);
      onDone();
    }
  }
  const creator = scene.key === "creator";
  return (
    <PhoneFrame kind={"rt-trial rt-assist " + (creator ? "is-reel" : "")}>
      {creator ? (
        <Reel scene={scene} />
      ) : (
        <>
          <img className="rt-assist-photo" src={photo(scene)} alt="" />
          <article>
            <small>{scene.by}</small>
            <h3>{scene.context}</h3>
            <p>{scene.detail}</p>
          </article>
        </>
      )}
      <div className="rt-live-space">
        {!open ? (
          <button
            type="button"
            className="rt-bubble rb-assist-demo"
            aria-label="Open Assistant bubble"
            onClick={reveal}
          >
            <Character red size={48} />
            <HintHand label="Tap Riff" />
            <span className="rb-status" aria-hidden="true">
              <i />
              Listening <b>▪</b>
            </span>
          </button>
        ) : (
          <div className="rt-preview-panel is-red rt-prompt">
            <ModeBar red />
            {answered ? (
              <div className="rt-draft" role="status">
                <b>Riff’s answer</b>
                {scene.result}
                <button
                  type="button"
                  className="rt-copy"
                  aria-label="Copy sample answer"
                  onClick={async () => {
                    try {
                      await copyText(scene.result);
                      setCopied(true);
                    } catch {
                      setCopied(false);
                    }
                  }}
                >
                  {copied ? <Check size={14} /> : <Copy size={14} />} {copied ? "Copied" : "Copy"}
                </button>
              </div>
            ) : (
              <>
                <button className="rt-ask" aria-label="Ask the sample question" onClick={reveal}>
                  {scene.ask}
                  <span>
                    <ArrowUp size={20} />
                  </span>
                </button>
                <small>Tap the question to see a sample answer</small>
              </>
            )}
          </div>
        )}
      </div>
    </PhoneFrame>
  );
}

export function VoiceSample() {
  const [play, setPlay] = useState(false);
  useEffect(() => {
    if (!play) return;
    const t = setTimeout(() => setPlay(false), 3400);
    return () => clearTimeout(t);
  }, [play]);
  return (
    <button
      className={"rt-voice" + (play ? " rb-playing" : "")}
      aria-label="Preview the voice command"
      onClick={() => {
        haptic();
        setPlay(!play);
      }}
      type="button"
    >
      <Character red size={42} />
      <span>
        <small>{play ? "Example response" : "Voice preview"}</small>
        {play ? "Opening Gemini…" : "“Hey Riff, open Gemini.”"}
      </span>
      {play ? (
        <span className="rt-wave" aria-hidden="true">
          {[0, 1, 2, 3, 4].map((i) => (
            <i style={{ animationDelay: i * 0.09 + "s" }} key={i} />
          ))}
        </span>
      ) : (
        <Play size={20} fill="currentColor" />
      )}
    </button>
  );
}
