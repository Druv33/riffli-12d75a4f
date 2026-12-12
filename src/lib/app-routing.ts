import type { NativeAppControl } from "./native";
export const DEFAULT_PACKAGES: Record<string, string> = {
  WhatsApp: "com.whatsapp",
  "WhatsApp Business": "com.whatsapp.w4b",
  Telegram: "org.telegram.messenger",
  Signal: "org.thoughtcrime.securesms",
  "Google Messages": "com.google.android.apps.messaging",
  Messenger: "com.facebook.orca",
  Discord: "com.discord",
  Instagram: "com.instagram.android",
  Snapchat: "com.snapchat.android",
  X: "com.twitter.android",
  Facebook: "com.facebook.katana",
  Tinder: "com.tinder",
  OkCupid: "com.okcupid.okcupid",
  Badoo: "com.badoo.mobile",
  Aisle: "com.aisle.app",
  Bumble: "com.bumble.app",
  Hinge: "co.hinge.app",
  LinkedIn: "com.linkedin.android",
  Slack: "com.Slack",
  Teams: "com.microsoft.teams",
  Gmail: "com.google.android.gm",
  Chrome: "com.android.chrome",
  ChatGPT: "com.openai.chatgpt",
  Gemini: "com.google.android.apps.bard",
  Claude: "com.anthropic.claude",
  Gallery: "com.miui.gallery",
  "Google Photos": "com.google.android.apps.photos",
  YouTube: "com.google.android.youtube",
  Threads: "com.instagram.barcelona",
  Pinterest: "com.pinterest",
  Files: "com.google.android.apps.nbu.files",
  "Google Keep": "com.google.android.keep",
  "Google Docs": "com.google.android.apps.docs",
  Amazon: "in.amazon.mShop.android.shopping",
  Flipkart: "com.flipkart.android",
};

// Expand the local directory before syncing so an app does not need a database row
// to inherit its tone, language or group controls.
export function nativeControls(saved: NativeAppControl[]): NativeAppControl[] {
  const byName = new Map(saved.map((a) => [a.app_name, a]));
  const defaults = [...Object.keys(DEFAULT_PACKAGES), "Other dating"];
  return Array.from(new Set([...defaults, ...byName.keys()]), (name) => {
    const a = byName.get(name);
    return {
      app_name: name,
      enabled: a?.enabled ?? true,
      mode: a?.mode || "reply",
      package_name: a?.package_name || DEFAULT_PACKAGES[name] || null,
    };
  });
}
