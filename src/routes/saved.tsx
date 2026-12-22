import { copyText } from "@/lib/clipboard";
import { pageMeta } from "@/lib/page-meta";
import { Button } from "@/components/ui/button";
import { createFileRoute } from "@tanstack/react-router";
import { Copy, Trash2, Plus, X, Sparkles, Bell } from "lucide-react";
import { Riff as RiffNative, isAndroidApp } from "@/lib/native";
import { encodeMemoryNotes, formatReminderSummary, parseMemoryNotes, type ReminderType } from "@/lib/reminders";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { Shell } from "@/components/Shell";
import { Riff } from "@/components/Riff";
import { AppGate } from "@/components/AppGate";
import {
  deleteCloudReply,
  deleteContact,
  saveContact,
  useAccount,
  useRefreshAccount,
} from "@/lib/account";

export const Route = createFileRoute("/saved")({
  head: () =>
    pageMeta(
      "Saved & memory · Riffli",
      "Your private saved replies and contact memory, synced securely to your Google account.",
    ),
  component: SavedPage,
});

function SavedPage() {
  return (
    <AppGate>
      <Shell>
        <Saved />
      </Shell>
    </AppGate>
  );
}

const CONTACT_ROLES = [
  "Client",
  "Boss",
  "Colleague",
  "Friend",
  "Partner",
  "Family",
  "Customer",
  "Other",
] as const;

function Saved() {
  const account = useAccount();
  const refresh = useRefreshAccount();
  const [tab, setTab] = useState<"replies" | "people">("replies");
  const [add, setAdd] = useState(false);

  useEffect(() => {
    const contacts = account.data?.contacts;
    if (!contacts || !isAndroidApp()) return;
    const reminders = contacts
      .map((c) => {
        const { cleanNotes, reminder } = parseMemoryNotes(c.notes);
        if (!reminder) return null;
        return {
          id: c.id,
          name: c.name,
          type: reminder.type,
          date: reminder.date,
          time: reminder.time,
          repeat: reminder.repeat,
          note: reminder.note || cleanNotes || c.goal || "",
        };
      })
      .filter((x): x is NonNullable<typeof x> => Boolean(x));
    void RiffNative.syncReminders({ reminders }).catch(() => {});
  }, [account.data?.contacts]);

  return (
    <>
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-[30px] font-black">Your library</h1>
          <p className="font-semibold text-muted-foreground">Private to your Google account.</p>
        </div>
        {tab === "people" && (
          <Button
            variant="ghost"
            onClick={() => setAdd(true)}
            aria-label="Add contact or memory"
            className="press grid size-11 place-items-center rounded-full bg-primary text-primary-foreground shadow-sm"
          >
            <Plus className="size-5" />
          </Button>
        )}
      </div>

      <div className="mt-5 grid grid-cols-2 rounded-full bg-muted p-1">
        <button
          type="button"
          onClick={() => setTab("replies")}
          className={`rounded-full py-2.5 text-sm font-extrabold transition-all ${
            tab === "replies" ? "bg-white text-[#1C1917] shadow-sm" : "text-muted-foreground"
          }`}
        >
          Saved replies
        </button>
        <button
          type="button"
          onClick={() => setTab("people")}
          className={`rounded-full py-2.5 text-sm font-extrabold transition-all ${
            tab === "people" ? "bg-white text-[#1C1917] shadow-sm" : "text-muted-foreground"
          }`}
        >
          People &amp; memory
        </button>
      </div>

      {tab === "replies" &&
        ((account.data?.saved.length ?? 0) === 0 ? (
          <Empty text="Tap the bookmark on any answer you love." />
        ) : (
          <div className="mt-5 space-y-3">
            {account.data!.saved.map((r) => (
              <article key={r.id} className="anim-pop card-soft rounded-[18px] p-4">
                <span className="rounded-full bg-butter px-2.5 py-0.5 text-xs font-extrabold">
                  {r.label}
                </span>
                <p className="mt-2 text-[17px] font-semibold">{r.text}</p>
                <div className="mt-3 flex gap-2">
                  <Button
                    variant="ghost"
                    onClick={async () => {
                      try {
                        await copyText(r.text);
                        toast.success("Copied!");
                      } catch {
                        toast.error("Couldn’t copy. Hold the reply to select text.");
                      }
                    }}
                    className="press flex items-center gap-1.5 rounded-full bg-primary px-4 py-2 text-sm font-extrabold text-primary-foreground shadow-xs"
                  >
                    <Copy className="size-4" />
                    Copy
                  </Button>
                  <Button
                    variant="ghost"
                    aria-label="Delete"
                    onClick={async () => {
                      try {
                        await deleteCloudReply(r.id);
                        refresh();
                        toast("Saved reply deleted");
                      } catch {
                        toast.error("Could not delete");
                      }
                    }}
                    className="press grid size-9 place-items-center rounded-full bg-muted"
                  >
                    <Trash2 className="size-4" />
                  </Button>
                </div>
              </article>
            ))}
          </div>
        ))}

      {tab === "people" && (
        <>
          <div className="mt-4 flex items-center gap-2 rounded-2xl border border-border/80 bg-card/80 px-3.5 py-2.5 text-xs font-semibold text-muted-foreground">
            <Sparkles className="size-4 shrink-0 text-[#EE5336]" />
            <span>
              Riff automatically remembers key people &amp; preferences as you chat. Add or delete
              anything anytime.
            </span>
          </div>
          {(account.data?.contacts.length ?? 0) === 0 ? (
            <Empty text="Add a client, friend, partner or personal preference. Riff uses this memory to make every reply and action smarter." />
          ) : (
            <div className="mt-4 space-y-3">
              {account.data!.contacts.map((c) => {
                const isAuto = c.role === "Auto-Memory";
                return (
                  <article key={c.id} className="card-soft rounded-[20px] p-4">
                    <div className="flex items-center gap-3">
                      <span className="grid size-11 shrink-0 place-items-center rounded-full bg-secondary font-display text-lg font-black text-secondary-foreground">
                        {isAuto ? (
                          <Sparkles className="size-5 text-[#EE5336]" />
                        ) : (
                          c.name.slice(0, 1).toUpperCase()
                        )}
                      </span>
                      <div className="min-w-0 flex-1">
                        <h2 className="truncate font-black">{c.name}</h2>
                        <p className="text-xs font-bold text-primary">{c.role}</p>
                      </div>
                      <Button
                        variant="ghost"
                        aria-label={`Delete ${c.name}`}
                        onClick={async () => {
                          try {
                            await deleteContact(c.id);
                            refresh();
                            toast("Memory deleted");
                          } catch {
                            toast.error("Could not delete memory");
                          }
                        }}
                        className="press grid size-9 shrink-0 place-items-center rounded-full bg-muted text-muted-foreground hover:text-destructive"
                      >
                        <Trash2 className="size-4" />
                      </Button>
                    </div>
                    {c.goal && (
                      <p className="mt-3 rounded-xl bg-butter/60 p-3 text-sm font-bold">
                        Goal: {c.goal}
                      </p>
                    )}
                    {(() => {
                      const { cleanNotes, reminder } = parseMemoryNotes(c.notes);
                      const info = reminder ? formatReminderSummary(reminder) : null;
                      return (
                        <>
                          {info && (
                            <div className="mt-2.5 flex items-center gap-2 rounded-xl border border-[#E5C8B5] bg-[#FFF7EF] px-3 py-2 text-xs font-extrabold text-[#7B4633]">
                              <Bell className="size-3.5 shrink-0 text-[#EE5336]" />
                              <span>
                                {info.emoji} {info.headline}
                              </span>
                            </div>
                          )}
                          {cleanNotes && (
                            <p className="mt-2 text-sm font-semibold text-muted-foreground">
                              {cleanNotes}
                            </p>
                          )}
                        </>
                      );
                    })()}
                  </article>
                );
              })}
            </div>
          )}
        </>
      )}

      <ContactModal
        open={add}
        onClose={() => setAdd(false)}
        onSaved={() => {
          setAdd(false);
          refresh();
        }}
      />
    </>
  );
}

function Empty({ text }: { text: string }) {
  return (
    <div className="mt-14 flex flex-col items-center text-center">
      <Riff mood="sleep" size={120} />
      <p className="mt-4 max-w-xs text-base font-extrabold">{text}</p>
    </div>
  );
}

function ContactModal({
  open,
  onClose,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [name, setName] = useState("");
  const [role, setRole] = useState("Client");
  const [goal, setGoal] = useState("");
  const [notes, setNotes] = useState("");
  const [hasReminder, setHasReminder] = useState(false);
  const [remType, setRemType] = useState<ReminderType>("Birthday");
  const [remDate, setRemDate] = useState("");
  const [remTime, setRemTime] = useState("09:00");
  const [remRepeat, setRemRepeat] = useState<"yearly" | "once">("yearly");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!open) return;
    const prev = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.body.style.overflow = prev;
    };
  }, [open]);

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-foreground/25 backdrop-blur-[2px]"
      onClick={(e) => {
        if (e.target === e.currentTarget && !busy) onClose();
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Add a person or memory"
        className="flex max-h-[85dvh] w-full max-w-md flex-col rounded-t-[28px] bg-background shadow-2xl"
      >
        <div className="shrink-0 border-b border-border/60 px-5 pb-3 pt-3">
          <div className="mx-auto mb-3 h-1.5 w-11 rounded-full bg-border" />
          <div className="flex items-center justify-between gap-3">
            <div>
              <h2 className="font-display text-2xl font-black">Add person or memory</h2>
              <p className="text-sm font-medium text-muted-foreground">
                Context makes every future reply &amp; action smarter.
              </p>
            </div>
            <button
              type="button"
              onClick={onClose}
              aria-label="Close"
              className="press grid size-9 shrink-0 place-items-center rounded-full bg-muted"
            >
              <X className="size-4" />
            </button>
          </div>
        </div>

        <div className="min-h-0 flex-1 space-y-4 overflow-y-auto px-5 py-4">
          <label className="block text-sm font-bold">
            Name or topic
            <input
              value={name}
              onChange={(e) => setName(e.target.value.slice(0, 60))}
              placeholder="e.g. Alex, Design Client, My Style"
              className="mt-2 h-12 w-full rounded-2xl border border-border bg-card px-4 font-semibold outline-hidden focus:border-primary"
            />
          </label>

          <div>
            <p className="mb-2 text-sm font-bold">Relationship / role</p>
            <div className="flex flex-wrap gap-2">
              {CONTACT_ROLES.map((r) => {
                const active = role === r;
                return (
                  <button
                    key={r}
                    type="button"
                    onClick={() => setRole(r)}
                    className={`press rounded-full border px-3.5 py-2 text-xs font-extrabold transition-all ${
                      active
                        ? "border-[#E5C8B5] bg-gradient-to-b from-white to-[#FFF7EF] text-[#1C1917] shadow-[0_2px_8px_rgba(238,83,54,0.14)] ring-1 ring-[#EE5336]/20"
                        : "border-border bg-card text-foreground/75"
                    }`}
                  >
                    {r}
                  </button>
                );
              })}
            </div>
          </div>

          <label className="block text-sm font-bold">
            Goal (optional)
            <input
              value={goal}
              onChange={(e) => setGoal(e.target.value.slice(0, 180))}
              placeholder="e.g. Close the project deal cleanly"
              className="mt-2 h-12 w-full rounded-2xl border border-border bg-card px-4 font-semibold outline-hidden focus:border-primary"
            />
          </label>

          <label className="block text-sm font-bold">
            Memory &amp; context
            <textarea
              value={notes}
              onChange={(e) => setNotes(e.target.value.slice(0, 450))}
              rows={3}
              placeholder="e.g. Sent proposal last week; prefers short replies; loves coffee"
              className="mt-2 w-full rounded-2xl border border-border bg-card p-3.5 font-semibold outline-hidden focus:border-primary"
            />
          </label>

          <div className="rounded-2xl border border-border bg-card p-3.5">
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <Bell className="size-4 text-[#EE5336]" />
                <span className="text-sm font-extrabold">Add reminder notification</span>
              </div>
              <button
                type="button"
                onClick={() => setHasReminder((v) => !v)}
                className={`press rounded-full px-3 py-1 text-xs font-extrabold ${
                  hasReminder
                    ? "bg-[#EE5336] text-white"
                    : "bg-muted text-muted-foreground"
                }`}
              >
                {hasReminder ? "ON" : "OFF"}
              </button>
            </div>
            {hasReminder && (
              <div className="mt-3 space-y-3">
                <div className="flex flex-wrap gap-1.5">
                  {(["Birthday", "Anniversary", "Festival", "Event", "Reminder"] as const).map(
                    (t) => (
                      <button
                        key={t}
                        type="button"
                        onClick={() => {
                          setRemType(t);
                          setRemRepeat(
                            t === "Birthday" || t === "Anniversary" || t === "Festival"
                              ? "yearly"
                              : "once",
                          );
                        }}
                        className={`press rounded-full border px-3 py-1.5 text-xs font-extrabold ${
                          remType === t
                            ? "border-[#E5C8B5] bg-[#FFF7EF] text-[#1C1917] ring-1 ring-[#EE5336]/25"
                            : "border-border bg-background text-foreground/75"
                        }`}
                      >
                        {t === "Birthday"
                          ? "🎂 Birthday"
                          : t === "Anniversary"
                            ? "💐 Anniversary"
                            : t === "Festival"
                              ? "🎉 Festival"
                              : t === "Event"
                                ? "📅 Event"
                                : "🔔 Reminder"}
                      </button>
                    ),
                  )}
                </div>
                <div className="grid grid-cols-2 gap-2.5">
                  <label className="block text-xs font-bold text-muted-foreground">
                    Date
                    <input
                      type="date"
                      value={remDate}
                      onChange={(e) => setRemDate(e.target.value)}
                      className="mt-1 h-11 w-full rounded-xl border border-border bg-background px-3 text-sm font-bold text-foreground outline-hidden focus:border-primary"
                    />
                  </label>
                  <label className="block text-xs font-bold text-muted-foreground">
                    Time
                    <input
                      type="time"
                      value={remTime}
                      onChange={(e) => setRemTime(e.target.value)}
                      className="mt-1 h-11 w-full rounded-xl border border-border bg-background px-3 text-sm font-bold text-foreground outline-hidden focus:border-primary"
                    />
                  </label>
                </div>
                <div className="flex items-center justify-between text-xs font-bold">
                  <span className="text-muted-foreground">
                    {remRepeat === "yearly"
                      ? "Repeats every year (auto-calculates age/years)"
                      : "One-time reminder on this date"}
                  </span>
                  <button
                    type="button"
                    onClick={() => setRemRepeat((r) => (r === "yearly" ? "once" : "yearly"))}
                    className="rounded-full bg-muted px-2.5 py-1 font-extrabold text-foreground"
                  >
                    {remRepeat === "yearly" ? "Yearly" : "Once"}
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>

        <div className="shrink-0 border-t border-border/60 px-5 pb-[max(env(safe-area-inset-bottom),1rem)] pt-3">
          <Button
            variant="tactile"
            disabled={!name.trim() || busy}
            className="h-12 w-full"
            onClick={async () => {
              setBusy(true);
              try {
                const packedNotes = encodeMemoryNotes(
                  notes.trim(),
                  hasReminder && remDate
                    ? {
                        type: remType,
                        date: remDate,
                        time: remTime || "09:00",
                        repeat: remRepeat,
                        note: goal.trim() || notes.trim(),
                      }
                    : null,
                );
                await saveContact({
                  name: name.trim(),
                  role,
                  goal: goal.trim(),
                  notes: packedNotes,
                });
                setName("");
                setRole("Client");
                setGoal("");
                setNotes("");
                setHasReminder(false);
                setRemDate("");
                setRemTime("09:00");
                toast.success(
                  hasReminder && remDate
                    ? "Memory & reminder saved!"
                    : "Memory saved privately",
                );
                onSaved();
              } catch (e) {
                toast.error(e instanceof Error ? e.message : "Could not save");
              } finally {
                setBusy(false);
              }
            }}
          >
            {busy ? "Saving…" : "Save private memory"}
          </Button>
        </div>
      </div>
    </div>
  );
}
