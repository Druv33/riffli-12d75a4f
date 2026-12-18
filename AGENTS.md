# Riffli project rules

Preserve published Git history. Keep private credentials out of version control. The production services are Vercel, Supabase, Google OAuth and direct Gemini. Use Node 24 and npm ci. Keep the deployment and Android HTTPS origin in sync. Never hand-edit a generated route tree.

- Google is the only app login. Keep PKCE in the initiating browser or WebView. Never put credentials into a custom-scheme URL.
- Save completed pre-login onboarding before hydrating account defaults. Existing completed profiles remain authoritative.
- Keep prompts and model calls server-side. Verify identity, reserve credits on the server and refund failed generations. Never trust a client-supplied account ID, balance or payment flag.
- Android permission flow lives in src/routes/setup.tsx. Keep the overlay, background and Accessibility disclosures. Preserve explicit requests, safe screen checks and per-app controls.
- Preserve the speaker attribution, latest incoming target and uncertainty safeguards in ChatSnapshot. The bubble inserts a draft and the user sends it. Do not allow AI output to control the phone directly.
- Respect bubbleEnabled. Accessibility events must never restart a user-stopped bubble. Debounce bubble hides with setChatVisible. A native start must resolve its PluginCall once.
- Keep platform icons local through PlatformIcon. Use pageMeta for route metadata.
- Run npm test, npm run typecheck and npm run build. For native changes also run bash scripts/check-native.sh, npx cap sync android and Android builds.
