import type { CapacitorConfig } from "@capacitor/cli";

// The APK loads the live Riffli web app (AI runs server-side). Change APP_URL to your published URL.
const APP_URL = process.env["RIFFLI_URL"] ?? "https://id-preview--6ce23b74-269f-4d08-8d5d-2c7e15190eba.lovable.app";

const config: CapacitorConfig = {
  appId: "app.riffli",
  appName: "Riffli",
  webDir: "cap-shell",
  server: { url: APP_URL, androidScheme: "https" },
  backgroundColor: "#FAF8F2",
};
export default config;
