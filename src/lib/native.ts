import { Capacitor, registerPlugin, type PluginListenerHandle } from "@capacitor/core";

export type RiffStatus = {
  overlay: boolean;
  reader: boolean;
  running: boolean;
  bubbleEnabled?: boolean;
  background?: boolean;
  mic?: boolean;
  voiceActive?: boolean;
  voiceConsent?: boolean;
  sealedAuth?: boolean;
  notifications?: boolean;
  version?: string;
};
export type NativeAppControl = {
  app_name: string;
  package_name: string | null;
  enabled: boolean;
  mode: string;
};
export type InstalledAppInfo = { name: string; packageName: string; icon: string };

type RiffNative = {
  readClipboard(): Promise<{ text: string }>;
  writeClipboard(o: { text: string }): Promise<void>;
  systemChrome(o: { photo: boolean }): Promise<void>;
  status(): Promise<RiffStatus>;
  openOverlaySettings(): Promise<void>;
  openReaderSettings(): Promise<void>;
  openAppInfo(): Promise<void>;
  showSetupGuide(o: { title: string; body: string }): Promise<void>;
  hideSetupGuide(): Promise<void>;
  pinWidget(): Promise<void>;
  addTile(): Promise<void>;
  requestBackground(): Promise<void>;

  requestNotifications(): Promise<void>;
  requestCorePermissions(): Promise<void>;
  syncReminders(o: {
    reminders: Array<{
      id: string;
      name: string;
      type: string;
      date: string;
      time: string;
      repeat: string;
      note?: string;
    }>;
  }): Promise<void>;
  notify(o: { title: string; body: string }): Promise<void>;
  start(o: {
    apiBase: string;
    tone: string;
    replyStyle?: string;
    replyLength?: string;
    emojiStyle?: string;
    language: string;
    accessToken: string;
    refreshToken?: string;
    supabaseUrl?: string;
    supabaseKey?: string;

    userId: string;
    autoMemory?: boolean;
    apps?: NativeAppControl[];
  }): Promise<void>;
  setAutoMemory(o: { enabled: boolean }): Promise<void>;
  syncCredits(o: { balance: number }): Promise<void>;
  stop(): Promise<void>;
  openBrowser(o: { url: string }): Promise<void>;
  getAppIcon(o: { packageName: string }): Promise<{ icon?: string }>;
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
  purchase(o: {
    productId: string;
    expectedPrice: string;
    obfuscatedAccountId?: string;
  }): Promise<PlayPurchaseResult>;
  consumePurchase(o: { purchaseToken: string }): Promise<{ ok: boolean; purchaseToken: string }>;
  getPendingPurchases(): Promise<{ purchases: PlayPurchaseResult[] }>;
};

export const Riff = registerPlugin<RiffNative>("Riff");
export const PlayBilling = registerPlugin<PlayBillingNative>("PlayBilling");
export const isAndroidApp = () =>
  typeof window !== "undefined" && Capacitor.getPlatform() === "android";

export function getSupabasePublicConfig(): { supabaseUrl: string; supabaseKey: string } {
  return {
    supabaseUrl: String(import.meta.env["VITE_SUPABASE_URL"] || ""),
    supabaseKey: String(import.meta.env["VITE_SUPABASE_PUBLISHABLE_KEY"] || ""),
  };
}
