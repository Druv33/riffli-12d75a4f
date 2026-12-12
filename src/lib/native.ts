import { Capacitor, registerPlugin, type PluginListenerHandle } from "@capacitor/core";

export type RiffStatus = {
  overlay: boolean;
  reader: boolean;
  running: boolean;
  background?: boolean;
  mic?: boolean;
  voiceEnabled?: boolean;
};
export type NativeAppControl = { app_name: string; package_name: string | null; enabled: boolean; mode: string };
type RiffNative = {
  status(): Promise<RiffStatus>;
  openOverlaySettings(): Promise<void>;
  openReaderSettings(): Promise<void>;
  openAppInfo(): Promise<void>;
  showSetupGuide(o: { title: string; body: string }): Promise<void>;
  hideSetupGuide(): Promise<void>;
  requestBackground(): Promise<void>;
  requestNotifications(): Promise<void>;
  requestMicrophone(): Promise<void>;
  setVoiceEnabled(o: { enabled: boolean }): Promise<void>;
  notify(o: { title: string; body: string }): Promise<void>;
  start(o: {
    apiBase: string;
    tone: string;
    language: string;
    accessToken: string;
    refreshToken?: string;
    supabaseUrl?: string;
    supabaseKey?: string;
    customApiKey?: string;
    userId: string;
    apps?: NativeAppControl[];
  }): Promise<void>;
  stop(): Promise<void>;
  openBrowser(o: { url: string }): Promise<void>;
  takeSharedText(): Promise<{ text: string | null }>;
  addListener(eventName: "appResumed", listenerFunc: () => void): Promise<PluginListenerHandle>;
};

export const Riff = registerPlugin<RiffNative>("Riff");
export const isAndroidApp = () => typeof window !== "undefined" && Capacitor.getPlatform() === "android";

const GEMINI_KEY_STORAGE = "riffli-gemini-api-key";
export function getSavedGeminiKey(): string {
  if (typeof window === "undefined") return "";
  try { return (localStorage.getItem(GEMINI_KEY_STORAGE) || "").trim(); } catch { return ""; }
}
export function saveGeminiKey(key: string): void {
  if (typeof window === "undefined") return;
  try {
    const clean = key.trim();
    if (clean) localStorage.setItem(GEMINI_KEY_STORAGE, clean);
    else localStorage.removeItem(GEMINI_KEY_STORAGE);
  } catch {}
}
export function detectKeyProvider(key: string): string {
  const k = key.trim();
  if (!k) return "";
  if (k.startsWith("gsk_")) return "Groq (Llama 3.3 / Vision)";
  if (k.startsWith("sk-or-")) return "OpenRouter";
  if (k.startsWith("nvapi-")) return "NVIDIA NIM";
  if (k.startsWith("AIza")) return "Google Gemini";
  if (k.startsWith("sk-")) return "OpenAI";
  return "Custom AI Key";
}
export function getSupabasePublicConfig(): { supabaseUrl: string; supabaseKey: string } {
  return {
    supabaseUrl: String(import.meta.env["VITE_SUPABASE_URL"] || ""),
    supabaseKey: String(import.meta.env["VITE_SUPABASE_PUBLISHABLE_KEY"] || ""),
  };
}
