import { Capacitor, registerPlugin, type PluginListenerHandle } from "@capacitor/core";

export type RiffStatus = { overlay: boolean; reader: boolean; running: boolean; background?: boolean; mic?: boolean };
export type NativeAppControl = { app_name: string; package_name: string | null; enabled: boolean; mode: string };
export type InstalledAppInfo = { name: string; packageName: string; icon: string };

type RiffNative = {
  status(): Promise<RiffStatus>;
  openOverlaySettings(): Promise<void>;
  openReaderSettings(): Promise<void>;
  openAppInfo(): Promise<void>;
  showSetupGuide(o: { title: string; body: string }): Promise<void>;
  hideSetupGuide(): Promise<void>;
  requestBackground(): Promise<void>;
  requestMicrophone(): Promise<void>;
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
    customApiKey?: string;
    userId: string;
    autoMemory?: boolean;
    apps?: NativeAppControl[];
  }): Promise<void>;
  setAutoMemory(o: { enabled: boolean }): Promise<void>;
  syncCredits(o: { balance: number }): Promise<void>;
  stop(): Promise<void>;
  openBrowser(o: { url: string }): Promise<void>;
  getInstalledApps(): Promise<{ apps: InstalledAppInfo[] }>;
  getAuthTokens(): Promise<{ accessToken: string; refreshToken: string }>;
  syncAuthTokens(o: { accessToken: string; refreshToken: string }): Promise<void>;
  clearAuthTokens(): Promise<void>;
  takeSharedText(): Promise<{ text: string | null }>;
  addListener(eventName: "appResumed", listenerFunc: () => void): Promise<PluginListenerHandle>;
};

export type PlayProductInfo = {
  productId: string;
  title?: string;
  name?: string;
  description?: string;
  formattedPrice?: string;
  currencyCode?: string;
  priceAmountMicros?: number;
};

export type PlayPurchaseResult = {
  productId: string;
  purchaseToken: string;
  orderId?: string;
  packageName?: string;
  purchaseTime?: number;
  purchaseState?: number;
  acknowledged?: boolean;
};

type PlayBillingNative = {
  getProducts(o: { productIds: string[] }): Promise<{ products: PlayProductInfo[] }>;
  purchase(o: { productId: string; obfuscatedAccountId?: string }): Promise<PlayPurchaseResult>;
  consumePurchase(o: { purchaseToken: string }): Promise<{ ok: boolean; purchaseToken: string }>;
  getPendingPurchases(): Promise<{ purchases: PlayPurchaseResult[] }>;
};

export const Riff = registerPlugin<RiffNative>("Riff");
export const PlayBilling = registerPlugin<PlayBillingNative>("PlayBilling");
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
export function getSupabasePublicConfig(): { supabaseUrl: string; supabaseKey: string } {
  return {
    supabaseUrl: String(import.meta.env["VITE_SUPABASE_URL"] || ""),
    supabaseKey: String(import.meta.env["VITE_SUPABASE_PUBLISHABLE_KEY"] || ""),
  };
}
