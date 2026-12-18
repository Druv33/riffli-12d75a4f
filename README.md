# Riffli 3.0.2

Riffli is an Android writing assistant with a web companion at [riffli.vercel.app](https://riffli.vercel.app). The Android shell runs the same TanStack Start UI hosted on Vercel. The app uses Supabase for Google sign-in and user data, and the server calls Gemini directly.

## Run the app

Use Node 24. Copy `.env.example` to `.env.local` and supply the public Supabase configuration. Only the URL and publishable key belong in the two VITE variables. Store GEMINI_API_KEY only in the server environment. Never commit the local file.

```sh
npm ci
npm test
npm run typecheck
npm run dev
```

Run `npm run build` to build for production. For a local production check, use `node --env-file=.env.local .output/server/index.mjs`. On Vercel the Nitro adapter emits a Node function plus static assets. Use the package lockfile with Node 24. Deploy from the updated repository root or this exact web source. The build imports the two mascots from the Android drawable-nodpi directory. Keep those files in the build.

## Connect services

The current production database already has the schema. For a brand-new empty Supabase project only, run [supabase/setup.sql](supabase/setup.sql) once. Update both pairs of environment variables for the new project and configure the Supabase dashboard.

1. Create a Web OAuth client in Google Cloud with the Supabase Auth callback `https://<project-ref>.supabase.co/auth/v1/callback`. Put its client ID and secret in the Supabase Google provider. Enable Google.
2. Set the Supabase Site URL to `https://riffli.vercel.app`. Allow the exact redirects `https://riffli.vercel.app/auth/callback` and `https://riffli.vercel.app/auth/native`. If testing locally add only the web callback for the actual local origin.
3. Add the five required environment values in Vercel and redeploy. The direct Gemini model can be overridden through GEMINI_MODEL if your account has a different supported text and vision model. Check quota and billing separately for images and speech.
4. Open `/api/reply` to check for version 3.0.2. POST requests require a valid Google session. The public version probe does not verify the provider keys.

## App and Android

See [APP.md](APP.md) for the account and AI request paths, [ANDROID.md](ANDROID.md) for the build and tests, and [docs/icons.md](docs/icons.md) and [docs/joyride-LICENSE.txt](docs/joyride-LICENSE.txt) for credits. The setup script initializes empty tables. Data from a different project requires a separate export, a verified mapping of identities and a reviewed import.

## Verify the integration

With the public Supabase settings in `.env.local`, run `node --env-file=.env.local scripts/check-google.mjs`. It starts disposable PKCE flows, checks the provider and both cancellation paths, and attempts to reach the Google sign-in screen. It never signs in. Google rejection with `invalid_client` before account selection means you should check the active Web client in Google Auth Platform and save the matched credentials directly in Supabase. Never put its secret in this repository.

To run two synthetic AI requests with a server-side Gemini key available in the process environment, use `RIFFLI_CHECK_AI=1 npm test -- src/test/gemini.live.test.ts`. This consumes model quota. The regular test suite skips this external check.

Use a real Google account on a phone for the final test. Accept the privacy screen, check that a new account receives 20 credits once, request three drafts in Reply, and ask Assistant how many minutes are in two hours. Check the balance and sign out. On a second sign-in confirm that the same preferences and balance return.
