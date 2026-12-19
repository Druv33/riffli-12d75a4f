# Riffli for Android

Package `com.savageselfe.app`, version 3.0.3 (45). The build targets Android 37 and includes arm64-v8a libraries. Minimum API is 26. Use Node 24, JDK 21, Android SDK Platform 37 and the matching build tools. Run these steps in the extracted project root with ANDROID_HOME set.

```sh
npm ci
bash scripts/check-native.sh
npx cap sync android
cd android
chmod +x gradlew
./gradlew assembleDebug bundleRelease
```

The default host is https://riffli.vercel.app. Set RIFFLI_URL to a full HTTPS origin before syncing if you own and configure a different production host. Update the Google / Supabase URLs together. A site change requires another sync and native build.

The APK contains the tour photos, both local fonts and both mascots. The native WebView serves those resources for matching paths on the bundled origin. It still needs the network for the live shell, sign-in and AI. Sign-in opens a Custom Tab. The WebView creates a one-time state and temporary key pair. The Custom Tab keeps the PKCE verifier and exchanges the Google login code with Supabase. Only an encrypted session envelope and state travel back through `riffli://auth`. The initiating WebView validates the state, opens the envelope, sets its session and synchronizes with the bubble. The existing 3.0.2 code return remains compatible.

Open Assistant in an enabled Android app. Choose hands-free, tap-to-speak or text. Tap Mic for one command using the Android recognizer. Partial text is a preview. The final utterance can trigger one supported command. Languages and language switching vary by speech service and installed models. Use Share screen for a separately approved still. Stop the bubble to stop listening.

For a composer check, type “Draft an email to hello@example.com in Gmail about moving our meeting to Friday” or “Draft a WhatsApp message to Rahul asking if he is free tomorrow.” Riffli asks you to choose the recipient in WhatsApp unless you provide one international number starting with +. The phone opens a draft for review. Sending remains manual. Riffli cannot confirm that a third-party app saved a draft.

## Install and release

Use `app/build/outputs/apk/debug/app-debug.apk` for testing. Existing installations require a matching signing certificate for an in-place update. Back up local data before removing an old app. A local release build produces `app/build/outputs/bundle/release/app-release.aab`. Without signing variables the bundle is unsigned. Sign with the existing upload key and use an unused version code before sending a build to Play.

The GitHub workflow builds the debug APK. For a signed bundle configure the repository secrets ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASS, ANDROID_KEY_ALIAS and ANDROID_KEY_PASS privately. For a local signed build use ANDROID_KEYSTORE_PATH instead of the encoded keystore. No private keys belong in this folder.

On a physical phone verify opening and cancelling the Google picker, returning with the same account, allowing and revoking the overlay and Accessibility permissions, switching from Reply to Assistant, inserting a draft without sending it, stopping the bubble and signing out. Check an app restart and a fresh sign-in after a backend change.
