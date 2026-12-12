# Riffli 1.1 for Android

Use this source update in the existing Riffli project. Keep its Supabase settings, Google login and Lovable AI connector. No AI provider key is requested from the person using the app. The APK loads your published web app. Publish the synced web changes in Lovable before testing the Android build from the same GitHub commit.

## How it works

- Tap the bubble inside an enabled app. In a supported chat with a composer, Reply starts automatically. It offers three separate drafts. Type a style request or choose a tone. Select a card to insert into an unchanged, empty composer, then review and send yourself. In uncertain contexts, use Copy.
- Assistant gives one answer. It can use the last exchange in that panel for follow-up questions. Switching tabs keeps the drafts and answers separate. Closing the panel discards them. A request already sent to the server may complete and consume one credit even if you change tabs.
- Use the copy or bookmark icon beside a card. Bookmarks sync to Saved on the current Google account. Copy, Save, local scrolling and other direct navigation commands do not consume a generation credit.
- Try “Short summary”, “What is the difference between RAM and storage?”, “પાંચ મુદ્દામાં સમજાવો”, “YouTube kholo”, “scroll up”, “type Hi” or “auto scroll every 6 seconds”. Tap Stop or the bubble to stop auto-scroll. The app inserts drafts only. It cannot carry out every phone task. AI-suggested actions require confirmation. Supported direct commands run immediately.
- Dragging to the cross hides the bubble for this app until another enabled app is active. Use Turn Off in the notification to stop the service.
- Android 14+ captures a selected window for visual tasks. Android 11–13 masks the overlay on a single-app display, so the covered region may be missing. Protected screens and older devices may provide only accessible text. Photo and profile reviews can read up to four views when the app exposes scrolling. Exact return position depends on the app. Use a screenshot in Riffli for a specific frame. Avoid sensitive screens.

## Cloud and device text

Auto starts with the existing Lovable service. Its quota is separate from the Riffli wallet. Changing the wallet cannot refill the provider. The server checks the signed-in wallet for each generation. On a cloud generation error it requests a refund. A failure to confirm the refund is surfaced separately. Check your wallet after a timeout before trying again.

For an optional backup open Settings → Device text model. Use Wi-Fi, keep the app open, and allow 520 MB free space. After the verified 328 MiB download, choose “Use device first for text” to generate supported text locally. The model needs available RAM and a 64-bit Android system. The initial load can take several seconds. The APK does not bundle the model itself. The installer checks the pinned SHA-256. Remove the model from Settings at any time.

Cloud vision is still required for images. Auto may send text to the cloud before local fallback. Device-first text does not send the prompt to cloud AI. Login, saving and wallet verification still need internet. A completed local AI answer uses one server-verified Riffli credit. Labelled phrase suggestions and source extracts are simple free helpers. Cloud and local model accuracy varies across languages. Verify output, especially numbers, before using it.

The optional model is the pretrained [Qwen3 0.6B INT4](https://huggingface.co/litert-community/Qwen3-0.6B/tree/8d42ab5f1db14cad987fac57aeb17d070f9e180d) from LiteRT Community, using [Google LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) 0.19.1. Both use the Apache 2.0 license. No new model training was performed.

## Verification

From the repo root with Node 24, Bun, JDK 21 and Android SDK 37 installed, run the following commands.

~~~bash
bun install --frozen-lockfile
bun run build
node node_modules/typescript/bin/tsc --noEmit
bun run test
bash scripts/test-native.sh
npx cap sync android
cd android && bash gradlew assembleDebug
~~~

Test on a real phone after publishing.

1. On WhatsApp, switch to Assistant before the three replies finish. Only Assistant content should appear. Switch back and check Reply. Bookmark an answer, open Saved and check it is present.
2. On a product page, use Short summary. Check total price, payment period and dates against the page. Ask a follow-up. Test a manual scroll, the keyboard and Stop. The bubble should stay visible throughout the request.
3. Change to another conversation before selecting an older reply. Riff should refuse insertion if visible messages changed. Test dragging to the cross, switching enabled apps and turning off the notification.
4. Test a valid login, an expired access token with a valid refresh token and a revoked session. Revocation requires signing in again. Validate credit movement for success, provider failure, a device answer and a save.
5. Try Device first with a short text question. Check the model works within your phone's available memory. Return to Auto for detailed writing or stronger reasoning.
