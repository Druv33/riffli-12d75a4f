import type { CapacitorConfig } from "@capacitor/cli";

// The APK loads the live Riffli web app (AI runs server-side). Change APP_URL to your published URL.
const APP_URL = process.env["RIFFLI_URL"] ?? "https://rifflix.lovable.app";

const config: CapacitorConfig = {
  appId: "app.riffli",
  appName: "Riffli",
  webDir: "cap-shell",
  server: {
    url: APP_URL,
    androidScheme: "https",
    // Keep Google sign-in inside the app so it returns to Riffli instead of an external browser.
    allowNavigation: ["*.lovable.app", "*.lovable.dev", "accounts.google.com", "*.google.com", "*.googleusercontent.com", "*.gstatic.com", "*.supabase.co"],
  },
  backgroundColor: "#FFFBF5",
};
export default config;
