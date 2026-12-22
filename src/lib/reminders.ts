export type ReminderType = "Birthday" | "Anniversary" | "Festival" | "Event" | "Reminder";

export type MemoryReminder = {
  id?: string;
  name?: string;
  type: ReminderType;
  date: string; // YYYY-MM-DD
  time: string; // HH:MM
  repeat: "yearly" | "once";
  note?: string;
};

const TAG_RE = /\n?\[RIFF_REMINDER:(\{[^\n]+\})\]/;

export function parseMemoryNotes(rawNotes: string | null | undefined): {
  cleanNotes: string;
  reminder: MemoryReminder | null;
} {
  const src = rawNotes ?? "";
  const m = TAG_RE.exec(src);
  if (!m) return { cleanNotes: src.trim(), reminder: null };
  const cleanNotes = src.replace(TAG_RE, "").trim();
  try {
    const parsed = JSON.parse(m[1]!) as Partial<MemoryReminder>;
    if (parsed && typeof parsed.date === "string" && /^\d{4}-\d{2}-\d{2}$/.test(parsed.date)) {
      return {
        cleanNotes,
        reminder: {
          type: (parsed.type as ReminderType) || "Reminder",
          date: parsed.date,
          time:
            typeof parsed.time === "string" && /^\d{2}:\d{2}$/.test(parsed.time)
              ? parsed.time
              : "09:00",
          repeat: parsed.repeat === "yearly" ? "yearly" : "once",
          note: typeof parsed.note === "string" ? parsed.note : "",
        },
      };
    }
  } catch {
    // Ignore malformed metadata
  }
  return { cleanNotes, reminder: null };
}

export function encodeMemoryNotes(cleanNotes: string, reminder: MemoryReminder | null): string {
  const base = cleanNotes.replace(TAG_RE, "").trim();
  if (!reminder || !reminder.date) return base;
  const payload = JSON.stringify({
    type: reminder.type,
    date: reminder.date,
    time: reminder.time || "09:00",
    repeat: reminder.repeat,
    ...(reminder.note?.trim() ? { note: reminder.note.trim().slice(0, 120) } : {}),
  });
  return base ? `${base}\n[RIFF_REMINDER:${payload}]` : `[RIFF_REMINDER:${payload}]`;
}

export function formatReminderSummary(rem: MemoryReminder): {
  emoji: string;
  headline: string;
  daysUntil: number | null;
} {
  const emoji =
    rem.type === "Birthday"
      ? "🎂"
      : rem.type === "Anniversary"
        ? "💐"
        : rem.type === "Festival"
          ? "🎉"
          : rem.type === "Event"
            ? "📅"
            : "🔔";

  const [yStr, mStr, dStr] = rem.date.split("-");
  const origYear = Number(yStr);
  const month = Number(mStr) - 1;
  const day = Number(dStr);
  if (!Number.isFinite(origYear) || !Number.isFinite(month) || !Number.isFinite(day)) {
    return { emoji, headline: `${rem.type} · ${rem.date}`, daysUntil: null };
  }

  const now = new Date();
  const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
  let targetYear = rem.repeat === "yearly" ? now.getFullYear() : origYear;
  let nextDate = new Date(targetYear, month, day);
  if (rem.repeat === "yearly" && nextDate.getTime() < todayStart) {
    targetYear += 1;
    nextDate = new Date(targetYear, month, day);
  }

  const diffDays = Math.round((nextDate.getTime() - todayStart) / 86_400_000);
  const monthLabel = nextDate.toLocaleDateString("en-US", { month: "short", day: "numeric" });
  const yearsCount = targetYear - origYear;

  let suffix = "";
  if (rem.type === "Birthday" && yearsCount > 0) suffix = ` · Turns ${yearsCount}`;
  else if (rem.type === "Anniversary" && yearsCount > 0) suffix = ` · ${yearsCount} yrs`;

  const when =
    diffDays === 0
      ? "Today!"
      : diffDays === 1
        ? "Tomorrow"
        : diffDays > 1
          ? `in ${diffDays}d`
          : `${rem.date}`;

  return {
    emoji,
    headline: `${rem.type} · ${monthLabel} (${when})${suffix} · ${rem.time}`,
    daysUntil: diffDays >= 0 ? diffDays : null,
  };
}
