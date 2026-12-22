# Runtime and account boundaries

- The reversible bloom slider and the seven onboarding steps work before sign-in. The chat and reel in onboarding use local practice examples and never spend credits.
- Web OAuth returns to /auth/callback. Android opens /auth/native in a Custom Tab. Chrome exchanges its own PKCE code, then returns a sealed session to the initiating WebView. The old code-only handoff remains for 3.0.2.
- The signed-in app reads its own profile, consent, app controls, contacts, saved drafts, wallet and credit history through Supabase row-level security. First-time setup preserves completed device preferences. Server wallet functions issue 5 welcome credits once for a new Google identity in this database.
- Reply requests use an authenticated server function or POST /api/reply. Assistant uses POST /api/reply. Auth checks include issuer and provider. A per-request server reference reserves credits. Failed generations have a refund path. The browser does not receive the Gemini key. Text Reply requests return three choices, Assistant returns a single answer. The app does not execute arbitrary model actions.
- Optional Google Play purchases require verified Play tokens, a server-only GOOGLE_PLAY_SERVICE_ACCOUNT_JSON and SUPABASE_SERVICE_ROLE_KEY for the purchase grant. Verification fails closed without configuration. Test in a signed Play testing track before enabling sales.
- Log only non-sensitive diagnostic information. Do not log bearer credentials, prompts, screenshots, receipts, authorization codes or service keys.

## Device commands in 3.0.12

A successful standalone device command costs one credit. A server reservation precedes dispatch. A failed operation requests a refund in the device-only namespace. A reply set costs one credit, an explicit Gmail or WhatsApp composer draft costs two, and other AI requests cost one to three. A spoken command pays for its task once. Stop, clear and reviewing an existing paid result remain available at zero. Ordinary reply and assistant responses never dispatch model actions.

## Optional Live sessions

The Live route verifies the Supabase identity, reserves two wallet units with account-scoped receipts and requests a one-use Gemini credential. One Android foreground session lasts up to 30 seconds from setup. It neither reconnects nor renews. The model, instructions and tool declarations are bound at issuance. The Android service streams 16 kHz microphone input and plays 24 kHz speech. Screen images require an active task. The guest app’s raw UI tree stays on the device.

An action suggestion opens a single-use review. The app validates the target and screen again after approval. A proposal expires in eight seconds. Cancellations invalidate outstanding callbacks. The session limits requests to 18 tool calls and eight approved steps. Unknown controls, disabled apps, credential screens and automatic submission are denied. Some apps expose no usable controls, so the user must finish there. Camera capture, sharing, posting, sending, deletion, checkout and payment remain manual. A gesture that Android has already dispatched cannot be undone by Stop.
