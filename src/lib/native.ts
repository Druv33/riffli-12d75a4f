import { Capacitor, registerPlugin, type PluginListenerHandle } from "@capacitor/core";

export type RiffStatus = { overlay: boolean; reader: boolean; running: boolean; background?: boolean };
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
  notify(o: { title: string; body: string }): Promise<void>;
  start(o: { apiBase: string; tone: string; language: string; accessToken: string; userId: string; apps?: NativeAppControl[] }): Promise<void>;
  stop(): Promise<void>;
  openBrowser(o: { url: string }): Promise<void>;
  takeSharedText(): Promise<{ text: string | null }>;
  addListener(eventName: "appResumed", listenerFunc: () => void): Promise<PluginListenerHandle>;
};

export const Riff = registerPlugin<RiffNative>("Riff");
export const isAndroidApp = () => typeof window !== "undefined" && Capacitor.getPlatform() === "android";
