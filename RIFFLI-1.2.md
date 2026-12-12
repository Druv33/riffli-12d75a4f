# Riffli 1.2 for Android

This update targets Druv33/riffli-12d75a4f main at 391dcaf4f0c72ea451c0d2cdb5f46a562f348e06.
The patch in the ZIP applies to the existing repository. The source directory includes
the updated files for inspection. Environment files, private keys, build products and
model weights are excluded. Keep the current Lovable project, Google login, wallet
functions and Supabase settings. The APK loads the published site.

## Start here

1. Publish the new web revision and install the matching Android build.
2. Sign in with Google. Set up the floating bubble and Android permissions. Under Apps, check the app toggles.
3. Open a chat and tap Riff. Reply offers three drafts. Select one to fill an unchanged, empty chat field. You review and send. In an uncertain chat use the copy icon. The bookmark icon adds an answer to Saved on your account.
4. Switch to Assistant for screen analysis, drafting or commands. Its own recent turns stay in the panel until it closes. Returning to Reply restores its separate result. A request already transmitted may use a credit after a tab change.
5. Drag to the cross to hide in the current app. Use the notification to stop Riff completely.

## Commands to try

| Where | Request or action | What happens |
| --- | --- | --- |
| Pinterest or Instagram | Is pin ka detailed image prompt banao | Describes the visible artwork, composition, light, texture and exclusions. Choose Image prompt in the app with an uploaded screenshot if the screen is protected. |
| Gmail | Draft a short professional follow-up in English | Creates editable copy with an email handoff when available. |
| Any enabled app | WhatsApp: Kal 4 baje call karein? | Opens the WhatsApp recipient picker with the exact draft. You select the chat and press Send. |
| Instagram | Share this reel on WhatsApp | Opens the app’s visible Share control if exposed. Choose WhatsApp yourself. Riff cannot extract a hidden link. |
| Post or Reel | Comment: Great timing! | Attempts to fill an empty comment box. Review before posting. |
| A product page | આ ઓફરનું ત્રણ મુદ્દામાં વિશ્લેષણ કરો | Uses visible facts and preserves the requested script. Check amounts and dates. |
| Public information | Research the latest Android accessibility documentation | Uses the gateway’s web search if available. Search sends the typed query and language. It does not include the current screen, profile notes or previous messages. Missing citations count as a failed search. |
| A scrollable list | scroll down 3 times, upar scroll karo, scroll to bottom | Runs a defined command. Counted scrolls support 1–12 steps. Edge requests stop at the exposed end or 40 steps. |
| A feed | auto scroll every 6 seconds | Tap Stop or the bubble to end. Changing apps stops the loop. |
| Any enabled app | Gallery kholo, YouTube kholo, search YouTube for woodworking | Opens the specified app or results, where supported. |

## Compare an album

Use Apps → Choose an album, or ask the bubble “Meri gallery mein duplicate photos select karo”.
Select a folder in the Android picker. The scan checks every readable photo in the granted
folder and its subfolders. Use Choose photos if the app only exposes individual images.
The granted album may differ from a virtual album in a gallery app. There is no unrestricted
background scan. A cloud storage provider may fetch a file from the internet.

- Best and Top 4 create an editable shortlist using exposure, detail and resolution. A high technical score does not guarantee artistic quality.
- Exact copies use SHA-256 of file bytes. Similar photos use visual fingerprints and require your review. The duplicate selection leaves a representative of each exact set unselected.
- Select boxes to change the shortlist. Tap a thumbnail to open it. Share selected opens Android’s chooser. Riffli never deletes originals or guesses coordinates in another app’s grid.
- Optional AI comparison appears for 2–4 selected images. Start the signed-in bubble first. Confirm the previews and describe the intended use. Only these previews and your request are sent for visual comparison. The result selects one of those photos locally. It cannot choose an index outside the supplied set.

## Dating

Other dating uses package names and launcher labels to recognize additional apps. Android
does not guarantee that every app can be classified this way. From Apps → Add dating apps,
pick a missed app locally and leave Other dating enabled. The installed-app inventory is
not uploaded. Use My interests to set a short account-specific note stored on this phone.
Clear it by saving a blank value. It is included in relevant dating advice requests.

Open a profile and choose Compare interests. Riff separates shared interests from unknowns.
On readable profile screens, confirm a single left or right swipe. A changed screen cancels
the confirmation. No unattended liking, bulk swiping or automatic messaging. For “Meri profile
analysis karo” Riff looks for a visible profile control and ownership hints. If the app hides
them, open your own profile and type “Review this profile”. A profile review reads up to
four views when vertical scrolling is exposed. It cannot inspect unseen profiles or an entire
video from a still. Follow each platform’s rules.

## AI, account and privacy

The app calls the managed Lovable gateway through its server. There is no user AI key field,
third-party public relay, embedded language model or model installer. A successful generation
or regeneration consumes one Riffli credit. A failed cloud generation requests a refund.
Service quota and your personal wallet are independent. Direct navigation, copy, save, local
album ranking and labelled quick helpers do not cost a generation credit. A network timeout
can leave the outcome uncertain. Check the wallet before repeating the request.

Cloud text and visual tasks require a working published backend. Token refresh gets one
retry when the session is still valid. A revoked sign-in requires login again. Quick replies
and screen excerpts cover only a few common cases when the service is unavailable. Content,
language quality and supported gestures depend on the device, app and provider. Android 14+
supports single-window captures. Android 11–13 may mask visible overlays. Protected windows
can block capture. Avoid sensitive screens. Riffli does not train a model on your private data.

## Engineering checks

Run in a configured checkout with Node 24, Bun, JDK 21 and Android SDK 37.

~~~bash
bun install --frozen-lockfile
node node_modules/typescript/bin/tsc --noEmit
bun run test
bash scripts/test-native.sh
bun run build
npx cap sync android
cd android && bash gradlew assembleDebug
~~~

The test suite covers message direction, stale results, shortcuts, source validation, wallet
and refund paths, typed handoffs, selection logic and the installed gateway SDK with simulated
HTTP responses. On a real phone, verify permissions, session refresh, overlay position,
folder selection, app-specific gestures and account balance with the deployed service.
