# Riffli for Android

Package `com.savageselfe.app`, version 3.0.9 (51). The build targets Android 37 and includes arm64-v8a libraries. Minimum API is 26. Use Node 24, JDK 21, Android SDK Platform 37 and the matching build tools. Run these steps in the extracted project root with ANDROID_HOME set.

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

Tap Assistant in an enabled app to request the microphone and an optional Android single-frame capture. Short spoken requests go through Gemini transcription when the local command recognizer cannot resolve them. The foreground listening session continues while Assistant is visible in an enabled app with a positive balance. Say “stop listening”, use the notification, tap the mic or switch to Reply to end it. Locking the device also stops listening. A cast still expires in 30 seconds or on app change and is eligible for one screen question.

The flower uses visible conversation context. Tap a card to insert a draft only when the original conversation and empty editor can be matched. Gmail uses the body editor and subject separately. Close and reopen to recover results in the same app. Clear removes them. Locking, stopping or changing apps clears stored results. Only the user sends a message.

For a form, try “fill name with Ravi Shah” or “email mein ravi@example.com add karo”. Review the exact value and select Fill. Only one visible, empty, matching field can be filled at a time. No submit action is available. For “Blinkit mein milk ko cart mein add karo”, review the item and price in the supported shopping flow. Never proceed to checkout automatically.

For a composer check, type “Draft an email to hello@example.com in Gmail about moving our meeting to Friday” or “Draft a WhatsApp message to Rahul asking if he is free tomorrow.” Riffli asks you to choose the recipient in WhatsApp unless you provide one international number starting with +. The phone opens a draft for review. Sending remains manual. Riffli cannot confirm that a third-party app saved a draft.

## Install and release

Use `app/build/outputs/apk/debug/app-debug.apk` for testing. Existing installations require a matching signing certificate for an in-place update. Back up local data before removing an old app. A local release build produces `app/build/outputs/bundle/release/app-release.aab`. Without signing variables the bundle is unsigned. Sign with the existing upload key and use an unused version code before sending a build to Play.

The GitHub workflow builds the debug APK. For a signed bundle configure the repository secrets ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASS, ANDROID_KEY_ALIAS and ANDROID_KEY_PASS privately. For a local signed build use ANDROID_KEYSTORE_PATH instead of the encoded keystore. No private keys belong in this folder.

On a physical phone verify opening and cancelling the Google picker, returning with the same account, allowing and revoking the overlay and Accessibility permissions, switching from Reply to Assistant, inserting a draft without sending it, stopping the bubble and signing out. Check an app restart and a fresh sign-in after a backend change.
