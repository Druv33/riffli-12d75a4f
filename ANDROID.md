# Riffli Android APK

## Build from your remix
1. In Lovable, publish **this remix** with a Public audience and copy its published HTTPS URL. Do not use the original project's URL or an editor preview.
2. Connect GitHub in **Project settings → Git → GitHub**. Lovable creates a new repository for the remix. Wait until the current code is synced there.
3. In that repository, open **Settings → Secrets and variables → Actions → Variables → New repository variable**. Set `RIFFLI_URL` to your new published URL. This is a public address, not a secret.
4. Open **Actions → Build Riffli APK → Run workflow** on the branch containing the Android code. If Actions is disabled, enable it. A push to `main` also starts the workflow.
5. After a successful run, download **riffli-debug-apk** under Artifacts. Unzip it; the installable file is `app-debug.apk`.

## On your phone
1. Transfer and open `app-debug.apk`. Allow installing from your browser/Files app only if Android asks. This is a test/debug app, not a Play Store release.
2. Tap **Continue with Google**, accept the privacy consent and finish the 5-step personalisation. Your 20 welcome credits, preferences, saved replies and contact memory sync to that account.
3. In Floating Riff setup, allow **Display over other apps → Background → Accessibility**, returning to Riffli after each Android settings screen.
4. Read the Accessibility disclosure before accepting. Android may request notifications when you start the floating service.
5. Tap **Start Floating Riff**, then open an enabled app from **Apps**. The icon should remain above the chat while the service runs.
6. Tap Riff to request replies, meaning, a summary, guidance or a custom answer. Each successful generation/regeneration costs one credit; failed requests are refunded. Tap a chosen reply to attempt insertion into the message box. **You always press Send.** Internet is required.

## Compatibility and troubleshooting
- Native permissions, chat reading and insertion are not verified on a physical phone yet. WhatsApp, Instagram and dating-app compatibility depends on their accessibility support; it is not guaranteed.
- If an app hides message text or refuses insertion, copy/paste into Riffli or upload a screenshot, generate a reply, and copy it back manually.
- If no bubble appears, check **Riffli → Settings → Permissions**, then stop/start the service. Some phones also need Auto-start or Unrestricted battery enabled in their app settings.
- For sideloaded apps, Android may disable accessibility until you choose **Android Settings → Apps → Riffli → three-dot menu → Allow restricted settings** (if available). Only do this for your trusted APK.
- If replies fail, verify the published website works independently, its AI replies succeed, and `RIFFLI_URL` points to this remix. Publishing updates the web experience; rebuild the APK for native-code or URL changes.
- Sign in with the same Google account after reinstalling or changing phones to restore credits, preferences, saved replies and contact memory. Current top-ups are demo-only; no real payment is collected.

## Local build
Use Node 24 and JDK 21, set `RIFFLI_URL`, then run `npx cap sync android && cd android && ./gradlew assembleDebug`.

The in-app guide is at **Settings → Install Riffli on Android**. Lovable publishes the web app; the included GitHub Actions workflow builds the native wrapper separately.
