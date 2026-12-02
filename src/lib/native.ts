import { Capacitor, registerPlugin } from "@capacitor/core";

export type RiffStatus = { overlay: boolean; reader: boolean; running: boolean; background?: boolean };
type RiffNative = {
  status(): Promise<RiffStatus>;
  openOverlaySettings(): Promise<void>;
  openReaderSettings(): Promise<void>;
  openAppInfo(): Promise<void>;
  requestBackground(): Promise<void>;
  start(o: { apiBase: string; tone: string; language: string }): Promise<void>;
  stop(): Promise<void>;
  takeSharedText(): Promise<{ text: string | null }>;
};

export const Riff = registerPlugin<RiffNative>("Riff");
export const isAndroidApp = () => typeof window !== "undefined" && Capacitor.getPlatform() === "android";
