import { useSyncExternalStore } from "react";

/** Legacy demo-only fields remain readable so older local backups do not crash. */
export const PRO_PRICE = 99;
export const FREE_LIMIT = 20;
export const PRO_LIMIT = 1000;
const MONTH_MS = 30 * 24 * 60 * 60 * 1000;

export type Saved = { id: string; text: string; label: string; at: number };
export type AppProfile = { tone: string; language: string; length: string; emoji: string };

export type State = {
  installId: string;
  onboarded: boolean;
  focus: string;
  language: string;
  style: string;
  emoji: string;
  length: string;
  formality: number;
  playfulness: number;
  directness: number;
  custom: string;
  platform: string;
  autoMemory: boolean;
  saved: Saved[];
  profiles: Record<string, AppProfile>;
  freeUsed: number;
  pro: { activatedAt: number; expiresAt: number; used: number } | null;
};

const KEY = "riffli-state-v1";
const defaults = (): State => ({
  installId:
    typeof crypto !== "undefined" && "randomUUID" in crypto
      ? crypto.randomUUID()
      : String(Date.now()),
  onboarded: false,
  focus: "Everything",
  language: "Auto",
  style: "Auto",
  emoji: "Minimal",
  length: "Short",
  formality: 2,
  playfulness: 3,
  directness: 3,
  custom: "",
  platform: "Tinder",
  autoMemory: false,
  saved: [],
  profiles: {},
  freeUsed: 0,
  pro: null,
});

let state: State | null = null;
const listeners = new Set<() => void>();
const SERVER = defaults();

function load(): State {
  if (state) return state;
  if (typeof window === "undefined") return SERVER;
  try {
    const raw = localStorage.getItem(KEY);
    state = raw ? { ...defaults(), ...(JSON.parse(raw) as Partial<State>) } : defaults();
  } catch {
    state = defaults();
  }
  return state;
}

export function setState(patch: Partial<State> | ((s: State) => Partial<State>)) {
  const cur = load();
  state = { ...cur, ...(typeof patch === "function" ? patch(cur) : patch) };
  localStorage.setItem(KEY, JSON.stringify(state));
  listeners.forEach((l) => l());
}

export function useStore(): State {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    load,
    () => SERVER,
  );
}

export function useHydrated() {
  return useSyncExternalStore(
    () => () => {},
    () => true,
    () => false,
  );
}

/** Demo entitlement logic (no real payment). */
export function isPro(s: Pick<State, "pro">, now = Date.now()) {
  return !!s.pro && s.pro.expiresAt > now;
}
export function remaining(s: Pick<State, "pro" | "freeUsed">, now = Date.now()) {
  return isPro(s, now)
    ? Math.max(0, PRO_LIMIT - s.pro!.used)
    : Math.max(0, FREE_LIMIT - s.freeUsed);
}
export function activatePro(now = Date.now()) {
  setState({ pro: { activatedAt: now, expiresAt: now + MONTH_MS, used: 0 } });
}
export function consumeGeneration() {
  setState((s) =>
    isPro(s) ? { pro: { ...s.pro!, used: s.pro!.used + 1 } } : { freeUsed: s.freeUsed + 1 },
  );
}
export function exportBackup() {
  return btoa(unescape(encodeURIComponent(JSON.stringify(load()))));
}
export function importBackup(code: string) {
  const data = JSON.parse(decodeURIComponent(escape(atob(code.trim())))) as Partial<State>;
  setState({ ...data });
}
export function resetAll() {
  localStorage.removeItem(KEY);
  state = defaults();
  listeners.forEach((l) => l());
}
