# Riffli Android APK
1. Publish the web app in Lovable, then in GitHub → Settings → Variables add `RIFFLI_URL` = your published URL.
2. Push to `main` (or Actions → "Build Riffli APK" → Run). Download `riffli-debug-apk` from the run.
3. On the phone: install, open Riffli → Floating Riff → allow "Display over other apps" and "Riff screen reading" (Accessibility) → Start.
4. Open a WhatsApp/Instagram/dating chat, tap Riff, tap a reply — it's typed into the message box. You press Send.
Local build: Node 24, JDK 21, `npx cap sync android && cd android && ./gradlew assembleDebug`.
