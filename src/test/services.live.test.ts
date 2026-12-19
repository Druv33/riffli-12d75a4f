// Optional, read-only checks. Never print an API response, a token or a provider's exception.
import { it } from "vitest";
import { checkPlayCatalog } from "@/lib/play-billing.server";

const live = it.runIf(process.env["RIFFLI_CHECK_SERVICES"] === "1");
live(
  "all four products are readable through the Android Publisher API",
  async () => {
    const report = await checkPlayCatalog();
    for (const line of report) console.log("Play catalog", line.id, line.status);
    if (report.length !== 4 || report.some((e) => e.status !== "active"))
      throw new Error("Check Play catalog, activation and Android Publisher permissions.");
  },
  60000,
);
live(
  "Supabase Google sign-in and server wallet access",
  async () => {
    const server = process.env["SUPABASE_URL"]?.trim();
    const pub = process.env["SUPABASE_PUBLISHABLE_KEY"]?.trim();
    const key = process.env["SUPABASE_SERVICE_ROLE_KEY"]?.trim();
    if (
      !server ||
      !pub ||
      !key ||
      key === pub ||
      !/^https:\/\/[a-z0-9]+\.supabase\.co$/.test(server) ||
      server !== process.env["VITE_SUPABASE_URL"]?.trim() ||
      pub !== process.env["VITE_SUPABASE_PUBLISHABLE_KEY"]?.trim()
    )
      throw new Error("Check Supabase project variables");
    const cfg = await fetch(server + "/auth/v1/settings", {
      redirect: "error",
      headers: { apikey: pub },
      signal: AbortSignal.timeout(8000),
    });
    if (!cfg.ok || !(await cfg.json()).external?.google)
      throw new Error("Check Google OAuth provider");
    // An empty result tests PostgREST access without reading any customer's record.
    const headers: Record<string, string> = { apikey: key };
    if (!key.startsWith("sb_secret_")) {
      let valid = false;
      try {
        valid =
          JSON.parse(Buffer.from(key.split(".")[1] || "", "base64url").toString()).role ===
          "service_role";
      } catch {
        valid = false;
      }
      if (!valid) throw new Error("Invalid server role");
      headers["Authorization"] = "Bearer " + key;
    }
    const res = await fetch(server + "/rest/v1/credit_wallets?select=balance&limit=0", {
      method: "HEAD",
      redirect: "error",
      headers,
      signal: AbortSignal.timeout(8000),
    });
    if (!res.ok) throw new Error("Wallet access rejected (" + res.status + ")");
    console.log("Riffli Supabase settings verified");
  },
  25000,
);
