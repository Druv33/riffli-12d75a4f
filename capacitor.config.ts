import type { CapacitorConfig } from "@capacitor/cli";

// The Android app loads the live Riffli web app (AI runs server-side). Change APP_URL to your published URL.
const APP_URL = process.env["RIFFLI_URL"] ?? "https://riffli.vercel.app";
const origin = new URL(APP_URL);
if (
  origin.protocol !== "https:" ||
  origin.username ||
  origin.password ||
  origin.pathname !== "/" ||
  origin.search ||
  origin.hash
) {
  throw new Error("RIFFLI_URL must be an HTTPS origin");
}

const config: CapacitorConfig = {
  appId: "com.savageselfe.app",
  appName: "Riffli",
  webDir: "cap-shell",
  server: {
    url: origin.origin,
    androidScheme: "https",
    // Google sign-in uses the phone browser; only the app origin remains inside the WebView.
    allowNavigation: [origin.hostname],
  },
  backgroundColor: "#FFFBF5",
};
export default config;
