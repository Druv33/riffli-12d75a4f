# Runtime and account boundaries

- The reversible bloom slider and the seven onboarding steps work before sign-in. The chat and reel in onboarding use local practice examples and never spend credits.
- Web OAuth returns to /auth/callback. Android opens /auth/native in a Custom Tab. Chrome exchanges its own PKCE code, then returns a sealed session to the initiating WebView. The old code-only handoff remains for 3.0.2.
- The signed-in app reads its own profile, consent, app controls, contacts, saved drafts, wallet and credit history through Supabase row-level security. First-time setup preserves completed device preferences. Server wallet functions issue 20 welcome credits once for a new Google identity in this database.
- Reply requests use an authenticated server function or POST /api/reply. Assistant uses POST /api/reply. Auth checks include issuer and provider. A per-request server reference reserves credits. Failed generations have a refund path. The browser does not receive the Gemini key. Text Reply requests return three choices, Assistant returns a single answer. The app does not execute arbitrary model actions.
- Optional Google Play purchases require verified Play tokens, a server-only GOOGLE_PLAY_SERVICE_ACCOUNT_JSON and SUPABASE_SERVICE_ROLE_KEY for the purchase grant. Verification fails closed without configuration. Test in a signed Play testing track before enabling sales.
- Log only non-sensitive diagnostic information. Do not log bearer credentials, prompts, screenshots, receipts, authorization codes or service keys.
