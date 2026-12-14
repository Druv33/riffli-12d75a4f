import { createClient } from "@supabase/supabase-js";
import { createHash, createSign } from "node:crypto";
import type { Database } from "@/integrations/supabase/types";

export const PLAY_PACKAGE_NAME = "com.savageselfe.app";

export type PlayProductId = "riffli_starter_150" | "riffli_pro_500";

export interface PlayPackConfig {
  productId: PlayProductId;
  packId: "starter" | "pro";
  name: string;
  credits: number;
  priceInr: number;
  priceUsd: number;
}

export const PLAY_PACKS: Record<PlayProductId, PlayPackConfig> = {
  riffli_starter_150: {
    productId: "riffli_starter_150",
    packId: "starter",
    name: "Starter Pack",
    credits: 150,
    priceInr: 99,
    priceUsd: 1.49,
  },
  riffli_pro_500: {
    productId: "riffli_pro_500",
    packId: "pro",
    name: "Pro Pack",
    credits: 500,
    priceInr: 299,
    priceUsd: 3.99,
  },
};

interface GoogleServiceAccount {
  client_email: string;
  private_key: string;
  token_uri?: string;
}

function base64Url(input: Buffer | string): string {
  return Buffer.from(input)
    .toString("base64")
    .replace(/=/g, "")
    .replace(/\+/g, "-")
    .replace(/\//g, "_");
}

async function getGooglePlayAccessToken(sa: GoogleServiceAccount): Promise<string | null> {
  const now = Math.floor(Date.now() / 1000);
  const tokenUri = sa.token_uri || "https://oauth2.googleapis.com/token";
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = base64Url(
    JSON.stringify({
      iss: sa.client_email,
      scope: "https://www.googleapis.com/auth/androidpublisher",
      aud: tokenUri,
      iat: now,
      exp: now + 3600,
    }),
  );
  const signingInput = `${header}.${claim}`;
  const signer = createSign("RSA-SHA256");
  signer.update(signingInput);
  signer.end();
  const signature = base64Url(signer.sign(sa.private_key));
  const jwt = `${signingInput}.${signature}`;

  const resp = await fetch(tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: jwt,
    }),
  });
  if (!resp.ok) return null;
  const json = (await resp.json().catch(() => ({}))) as { access_token?: string };
  return json.access_token || null;
}

/**
 * Verifies a Google Play one-time product purchase token via Android Publisher API v3
 * whenever GOOGLE_PLAY_SERVICE_ACCOUNT_JSON is configured in server secrets.
 */
export async function verifyWithGooglePlayApi(params: {
  packageName: string;
  productId: string;
  purchaseToken: string;
}): Promise<{ verified: boolean; checkedRemotely: boolean; error?: string }> {
  const raw = (process.env["GOOGLE_PLAY_SERVICE_ACCOUNT_JSON"] || "").trim();
  if (!raw) {
    return { verified: true, checkedRemotely: false };
  }

  try {
    const cleaned = raw.replace(/^\uFEFF/, "").trim();
    const sa = JSON.parse(cleaned) as GoogleServiceAccount;
    if (!sa.client_email || !sa.private_key) {
      return { verified: true, checkedRemotely: false };
    }
    sa.private_key = sa.private_key.replace(/\\n/g, "\n");
    const accessToken = await getGooglePlayAccessToken(sa);
    if (!accessToken) {
      return { verified: false, checkedRemotely: true, error: "Could not authenticate with Google Play API." };
    }

    const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(
      params.packageName,
    )}/purchases/products/${encodeURIComponent(params.productId)}/tokens/${encodeURIComponent(params.purchaseToken)}`;

    const resp = await fetch(url, {
      headers: { Authorization: `Bearer ${accessToken}` },
    });

    if (!resp.ok) {
      return { verified: false, checkedRemotely: true, error: `Google Play rejected purchase token (${resp.status}).` };
    }

    const data = (await resp.json().catch(() => ({}))) as { purchaseState?: number };
    // purchaseState === 0 means Purchased (1 = Canceled, 2 = Pending)
    if (data.purchaseState !== 0) {
      return { verified: false, checkedRemotely: true, error: "Purchase is pending or canceled in Google Play." };
    }

    return { verified: true, checkedRemotely: true };
  } catch (err) {
    console.error("Google Play API verify error:", err instanceof Error ? err.message : "unknown");
    return { verified: false, checkedRemotely: true, error: "Could not verify purchase with Google Play." };
  }
}

export async function grantPlayBillingCredits(params: {
  userId: string;
  productId: string;
  purchaseToken: string;
  orderId?: string | undefined;
}): Promise<{ ok: true; duplicate: boolean; creditsAdded: number; balance: number } | { ok: false; error: string; status: number }> {
  const supabaseUrl = process.env["SUPABASE_URL"]?.trim();
  const serviceRoleKey = process.env["SUPABASE_SERVICE_ROLE_KEY"]?.trim();
  if (!supabaseUrl || !serviceRoleKey) {
    return { ok: false, error: "Server database configuration missing", status: 503 };
  }

  const pack = PLAY_PACKS[params.productId as PlayProductId];
  if (!pack) {
    return { ok: false, error: "Unknown Google Play product ID", status: 400 };
  }

  const admin = createClient<Database>(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  // Stable idempotency key from purchaseToken so a token can never be credited twice
  const tokenHash = createHash("sha256").update(params.purchaseToken).digest("hex").slice(0, 32);
  const reference = `gplay:${tokenHash}`;

  const { data: existing, error: lookupErr } = await admin
    .from("credit_transactions")
    .select("id")
    .eq("reference", reference)
    .maybeSingle();

  if (lookupErr) {
    console.error("Play Billing idempotency lookup failed:", lookupErr.message);
    return { ok: false, error: "Database error", status: 500 };
  }

  const { data: wallet } = await admin
    .from("credit_wallets")
    .select("balance")
    .eq("user_id", params.userId)
    .maybeSingle();

  const currentBalance = wallet?.balance ?? 0;

  if (existing) {
    return { ok: true, duplicate: true, creditsAdded: 0, balance: currentBalance };
  }

  const nextBalance = currentBalance + pack.credits;

  const { error: walletErr } = await admin.from("credit_wallets").upsert(
    {
      user_id: params.userId,
      balance: nextBalance,
      updated_at: new Date().toISOString(),
    },
    { onConflict: "user_id" },
  );

  if (walletErr) {
    console.error("Play Billing wallet credit update failed:", walletErr.message);
    return { ok: false, error: "Could not credit wallet", status: 500 };
  }

  const orderTag = params.orderId ? ` (${params.orderId})` : "";
  const { error: txErr } = await admin.from("credit_transactions").insert({
    user_id: params.userId,
    amount: pack.credits,
    kind: "purchase",
    description: `Google Play · ${pack.name} (+${pack.credits} credits)${orderTag}`,
    reference,
  });

  if (txErr) {
    console.error("Play Billing transaction log insert failed:", txErr.message);
  }

  return { ok: true, duplicate: false, creditsAdded: pack.credits, balance: nextBalance };
}
