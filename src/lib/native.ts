import { Capacitor, registerPlugin, type PluginListenerHandle } from "@capacitor/core";

export type RiffStatus = {
  overlay: boolean;
  reader: boolean;
  running: boolean;
  background?: boolean;
};
export type NativeAppControl = {
  app_name: string;
  package_name: string | null;
  enabled: boolean;
  mode: string;
};
export type ModelStatus = {
  ready: boolean;
  supported: boolean;
  preferred: boolean;
  busy: boolean;
  progress: number;
};
type RiffNative = {
  modelStatus(): Promise<ModelStatus>;
  changeModel(o: { action: "download" | "remove" | "auto" | "device" }): Promise<ModelStatus>;
  generateText(o: {
    mode: string;
    text: string;
    goal: string;
    custom: string;
    tone: string;
    language: string;
    quick: boolean;
  }): Promise<{ instant?: boolean; suggestions: { label: string; text: string }[] }>;
  clearSession(): Promise<void>;
  status(): Promise<RiffStatus>;
  openOverlaySettings(): Promise<void>;
  openReaderSettings(): Promise<void>;
  openAppInfo(): Promise<void>;
  showSetupGuide(o: { title: string; body: string }): Promise<void>;
  hideSetupGuide(): Promise<void>;
  requestBackground(): Promise<void>;
  requestNotifications(): Promise<void>;
  notify(o: { title: string; body: string }): Promise<void>;
  start(o: {
    apiBase: string;
    tone: string;
    language: string;
    accessToken: string;
    refreshToken?: string;
    supabaseUrl?: string;
    supabaseKey?: string;
    profiles?: Record<string, unknown>;
    syncOnly?: boolean;
    userId: string;
    apps?: NativeAppControl[];
  }): Promise<void>;
  stop(): Promise<void>;
  openBrowser(o: { url: string }): Promise<void>;
  takeSharedText(): Promise<{ text: string | null }>;
  addListener(eventName: "appResumed", listenerFunc: () => void): Promise<PluginListenerHandle>;
};

export const Riff = registerPlugin<RiffNative>("Riff");
export const isAndroidApp = () =>
  typeof window !== "undefined" && Capacitor.getPlatform() === "android";

export function getSupabasePublicConfig(): { supabaseUrl: string; supabaseKey: string } {
  return {
    supabaseUrl: String(import.meta.env["VITE_SUPABASE_URL"] || ""),
    supabaseKey: String(import.meta.env["VITE_SUPABASE_PUBLISHABLE_KEY"] || ""),
  };
}
