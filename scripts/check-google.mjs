// Inspect Google and Supabase's public redirects without an account, cookies or secret values.
// Sensitive redirect query strings and provider response bodies must stay out of the logs.
import { createClient } from "@supabase/supabase-js";

const site = new URL(process.env.RIFFLI_URL || "https://riffli.vercel.app").origin;
const base = process.env.VITE_SUPABASE_URL?.replace(/\/+$/, "");
const key = process.env.VITE_SUPABASE_PUBLISHABLE_KEY;
const fail = (message) => {
  console.error(message);
  process.exitCode = 1;
};
const request = async (input, headers = {}) =>
  fetch(input, {
    headers,
    cache: "no-store",
    redirect: "manual",
    signal: AbortSignal.timeout(20000),
  });
const location = (r) => {
  if (![301, 302, 303, 307, 308].includes(r.status) || !r.headers.get("location")) return null;
  return new URL(r.headers.get("location"));
};

async function check() {
  if (!base?.startsWith("https://") || !key?.startsWith("sb_publishable_")) {
    return fail("Set the public Supabase URL and publishable key in .env.local.");
  }
  const sdk = createClient(base, key, {
    auth: {
      flowType: "pkce",
      persistSession: false,
      detectSessionInUrl: false,
      autoRefreshToken: false,
    },
  });
  const settings = await request(base + "/auth/v1/settings", { apikey: key });
  if (!settings.ok || !(await settings.json()).external?.google) {
    return fail("Google provider unavailable. Check the project and enable Google in Supabase.");
  }
  console.log("Google provider enabled");
  let checkedGoogle = false;
  for (const path of ["/auth/callback", "/auth/native"]) {
    const result = await sdk.auth.signInWithOAuth({
      provider: "google",
      options: {
        redirectTo: site + path,
        skipBrowserRedirect: true,
        queryParams: { prompt: "select_account" },
      },
    });
    if (!result.data?.url) return fail("The SDK could not start Google sign-in.");
    const next = location(await request(result.data.url));
    if (
      next?.origin !== "https://accounts.google.com" ||
      next.searchParams.get("redirect_uri") !== base + "/auth/v1/callback" ||
      !next.searchParams.has("state")
    ) {
      return fail("Unexpected Google authorization endpoint or Supabase callback.");
    }
    if (!checkedGoogle) {
      checkedGoogle = true;
      let target = next;
      let verified = false;
      for (let n = 0; n < 6 && target?.origin === "https://accounts.google.com"; n++) {
        if (target.pathname.includes("/error")) {
          const detail = Buffer.from(
            target.searchParams.get("authError") || "",
            "base64url",
          ).toString();
          const cause = [
            "invalid_client",
            "redirect_uri_mismatch",
            "deleted_client",
            "invalid_request",
          ].find((code) => detail.includes(code));
          fail(
            "Google rejected the OAuth request (" + (cause || "check Google Cloud settings") + ").",
          );
          break;
        }
        const page = await request(target);
        if (page.status === 200) {
          const body = await page.text();
          if (/id="identifierId"|id="identifierNext"|data-identifier=/.test(body)) verified = true;
          break;
        }
        target = location(page);
      }
      if (verified)
        console.log("Google sign-in screen reached. Account consent has not been tested.");
      else if (!process.exitCode)
        fail("Could not confirm the Google sign-in screen. Check in a browser.");
    }
    const cancel = new URL(base + "/auth/v1/callback");
    cancel.search = new URLSearchParams({
      error: "access_denied",
      error_description: "Cancelled test",
      state: next.searchParams.get("state"),
    });
    const returned = location(await request(cancel));
    if (returned?.origin !== site || returned?.pathname !== path) {
      fail("Review the Supabase redirect allow list for " + path);
    } else console.log("Cancellation returned to " + path);
  }
}
check().catch(() => fail("The OAuth check could not complete. Check the network and retry."));
