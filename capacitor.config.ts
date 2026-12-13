import type { CapacitorConfig } from "@capacitor/cli";

// The Android app loads the live Riffli web app (AI runs server-side). Change APP_URL to your published URL.
const APP_URL = process.env["RIFFLI_URL"] ?? "https://riffli.lovable.app";

const config: CapacitorConfig = {
  appId: "com.savageselfe.app",
  appName: "Riffli",
  webDir: "cap-shell",
  server: {
    url: APP_URL,
    androidScheme: "https",
    // Google sign-in uses the phone browser; only the app origin remains inside the WebView.
    allowNavigation: [new URL(APP_URL).hostname],
  },
  backgroundColor: "#FFFBF5",
};
export default config;
