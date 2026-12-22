# Riffli for Android

Package `com.savageselfe.app`, version 3.0.12 (54). The build targets Android 37 and includes arm64-v8a libraries. Minimum API is 26. Use Node 24, JDK 21, Android SDK Platform 37 and the matching build tools. Run these steps in the extracted project root with ANDROID_HOME set.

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

## Live device test plan (Android 11+)

Use a test account and non-private content for this checklist. The release APK is arm64. A device with the Google Play signed app may need the matching Play test track to update it.

1. In Riffli enable the bubble, Accessibility and a test app. Open that app, choose Assistant and tap Live. Alternatively hold the floating icon for 550 ms and release. Cancel the notice and verify that no credit was spent. Deny the microphone once and check the same thing.
2. Type a short request before tapping Live, or start with an empty box and speak when Listening appears. Allow microphone use. Verify the foreground service notification, Stop button and countdown. A short-lived grant uses 2 credits once, including a start with exactly 2 credits left. A token failure requests a refund. Check the wallet after an interruption before retrying. There is no automatic renewal or retry after a grant.
3. Say “What is on this screen?” on a test page. Verify that an inspection or active task can send up to one JPEG per second. Use a non-sensitive app. Android 14 and later use app-window capture. On Android 11–13 overlapping windows can prevent a safe capture. If images are unavailable, only permitted navigation labels and coordinates may be available. No Live image capture on the launcher or when idle.
4. Ask “Open YouTube, then go to Search”. Review each proposal separately. Try Skip, waiting eight seconds, scrolling the underlying app, changing the app and saying “stop”. A changed screen or stale proposal must not dispatch a new step. A confirmed navigation step should give coral arrow feedback. Check audio interruption while Riff is talking.
5. In an empty focused message field, ask to insert a short draft. Check the text before tapping Allow once. Confirm that Send remains manual. Try a stroke only in an editor exposing a named drawing surface. Review the path preview. Many third-party editors do not expose one. Riffli does not tap an arbitrary image coordinate as a fallback.
6. Lock the device, close the bubble or press the Stop control. Check that voice and frames stop. Try a restricted screen, a disabled app, a changed account, or a balance below 2. New Live sessions must fail closed. Check that normal Reply and typed Assistant controls still work outside Live.
7. Test user consent, Play permissions and billing on an internal track before a store rollout. Review current Play declarations for microphone use, Accessibility and screen data. Successful compilation does not validate a specific phone's app controls or Play review.

For JVM parser tests set RIFFLI_JSON_JAR to a local org.json jar and run bash scripts/check-native.sh with JDK 21. With no jar, the base tests and Live rules still run. The detailed provider test command is in README.md.
