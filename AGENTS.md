<!-- LOVABLE:BEGIN -->
> [!IMPORTANT]
> This project is connected to [Lovable](https://lovable.dev). Avoid rewriting
> published git history — force pushing, or rebasing/amending/squashing commits
> that are already pushed — as it rewrites history on Lovable's side and the
> user will likely lose their project history.
>
> Commits you push to the connected branch sync back to Lovable and show up in
> the editor, so keep the branch in a working state.

## What Lovable manages

Rules outside this block are the project's own. Change the pieces below in
Lovable, not by hand. With the [Lovable MCP](https://mcp.lovable.dev)
connected, `send_message` asks Lovable to do it; otherwise ask the user to
use the editor.

- **Database.** Do not add or edit `supabase/migrations/` or `drizzle/`.
  Ask Lovable to change the schema.
- **Generated files.** Do not edit a file whose header says it is automatically
  generated.
- **AI gateway.** Keep model calls on Lovable's gateway, and keep
  `LOVABLE_API_KEY` out of browser code.
- **Connectors.** Lovable provides native connectors. `list_connectors` shows
  which are enabled; `add_connector` only returns the dashboard link. When a
  connector is enabled, calls go through the connector gateway and need
  `LOVABLE_API_KEY`. When Lovable does not provide one, users can bring their
  own key and store it in Secrets.
- **Secrets.** Lovable manages them. Do not put secret values in the repo.
<!-- LOVABLE:END -->

## Project rules
- Google is the only login; `src/lib/auth.tsx` owns sessions and `src/lib/account.ts` syncs private profiles, saved replies, contacts, app controls and credits through Lovable Cloud.
- AI replies go through `src/lib/reply.functions.ts` → `reply.server.ts` (streamResponse + json_schema); keep prompts server-side. Every successful generation/regeneration spends one server-verified credit; failures are refunded automatically.
- Credit packs are demo-only top-ups with no subscriptions or real payments; never trust a local balance or payment flag.
- Android APK = Capacitor shell loading the live web URL (`capacitor.config.ts`, RIFFLI_URL) because AI runs server-side; native Java in `android/app/src/main/java/app/riffli/`.
- Android permission flow lives in `src/routes/setup.tsx` (overlay → background → accessibility with prominent disclosure), inspired by the reference flow but using original Riffli design.
- Floating bubble reads visible content only on explicit bubble tap and only inserts text (never sends). It uses bearer-authenticated `/api/reply` with account-scoped credit charging and per-app enable controls.
- Capacitor CLI needs Node 24: run it via `nix shell nixpkgs#nodejs_24 -c node node_modules/@capacitor/cli/bin/capacitor ...`.
- Platform icons share `src/lib/platform-icons.ts` and `PlatformIcon`; media uses asset pointers so directory rows and the reply picker show the same logos.
- Content route metadata uses `pageMeta` so each screen supplies its own title and description.
- Native DM extraction uses Android-independent ChatSnapshot rules with speaker attribution and a latest incoming target; reject uncertain captures and stale insertions to avoid replying in the wrong conversation.


- Android Google sign-in opens /auth/native in the phone browser (device accounts) and returns an encrypted, one-use, request-bound session via riffli://auth to /auth/callback, because WebViews cannot see phone Google accounts.
- Bubble hides are debounced in RiffBubbleService.setChatVisible to stop blinking; use hideNow only when Riffli itself is foreground.

- Native auth uses RSA-OAEP/AES-GCM in native-auth.ts; never send plaintext credentials in a custom-scheme URL because another app could intercept it.
- Save completed pre-login onboarding before hydrating account defaults; existing completed cloud profiles remain authoritative.
- The Android bubble must respect bubbleEnabled, including stop from notifications; accessibility events cannot restart a user-stopped bubble.
- Native start must resolve its PluginCall once; request Android notifications without resolving the start call early.
