import { createClient } from "@supabase/supabase-js";
import { createHash, createSign } from "node:crypto";
import type { Database } from "@/integrations/supabase/types";

export const PLAY_PACKAGE_NAME = "com.savageselfe.app";

import { CREDIT_PACKS, type PlayProductId, type CreditPack } from "./packs";
export type { PlayProductId } from "./packs";
export type PlayPackConfig = {
  productId: PlayProductId;
  packId: CreditPack;
  name: string;
  credits: number;
  priceInr: number;
  priceUsd: number;
};
export const PLAY_PACKS = Object.freeze(
  Object.fromEntries(
    CREDIT_PACKS.map((p) => [
      p.playProductId,
      {
        productId: p.playProductId,
        packId: p.id,
        name: p.name,
        credits: p.credits,
        priceInr: p.price,
        priceUsd: p.usd,
      },
    ]),
  ),
) as Readonly<Record<PlayProductId, PlayPackConfig>>;

export function validPurchase(
  data: {
    purchaseState?: number;
    productId?: string;
    quantity?: number;
    obfuscatedExternalAccountId?: string;
    consumptionState?: number;
  },
  productId: string,
  userId: string,
) {
  return (
    !!userId &&
    Object.hasOwn(PLAY_PACKS, productId) &&
    data.purchaseState === 0 &&
    data.consumptionState === 0 &&
    (data.quantity ?? 1) === 1 &&
    (!data.productId || data.productId === productId) &&
    data.obfuscatedExternalAccountId === userId
  );
}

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

function parseServiceAccount(raw: string): GoogleServiceAccount {
  const data = JSON.parse(raw.replace(/^\uFEFF/, "").trim());
  const sa = typeof data === "string" ? JSON.parse(data) : data;
  if (typeof sa?.private_key !== "string" || typeof sa.client_email !== "string")
    throw new Error("Invalid credentials");
  return { client_email: sa.client_email, private_key: sa.private_key.replace(/\\n/g, "\n") };
}

export async function checkPlayCatalog() {
  let token: string | null;
  try {
    token = await getGooglePlayAccessToken(
      parseServiceAccount(process.env["GOOGLE_PLAY_SERVICE_ACCOUNT_JSON"] || ""),
    );
  } catch {
    return [{ id: "service-account", status: "check-json-and-key" }];
  }
  if (!token) return [{ id: "publisher", status: "authentication-failed" }];
  return Promise.all(
    CREDIT_PACKS.map(async ({ playProductId: id }) => {
      const r = await fetch(
        "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" +
          PLAY_PACKAGE_NAME +
          "/oneTimeProducts/" +
          id,
        {
          redirect: "error",
          headers: { Authorization: "Bearer " + token },
          signal: AbortSignal.timeout(10000),
        },
      );
      if (!r.ok) return { id, status: "HTTP " + r.status };
      const product = await r.json();
      const active =
        product.productId === id &&
        product.purchaseOptions?.some((o: { state: string }) => o.state === "ACTIVE");
      return { id, status: active ? "active" : "check-purchase-option" };
    }),
  );
}

async function getGooglePlayAccessToken(sa: GoogleServiceAccount): Promise<string | null> {
  const now = Math.floor(Date.now() / 1000);
  const tokenUri = "https://oauth2.googleapis.com/token";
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
    redirect: "error",
    signal: AbortSignal.timeout(12000),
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
  userId: string;
  productId: string;
  purchaseToken: string;
}): Promise<{ verified: boolean; checkedRemotely: boolean; error?: string }> {
  const raw = (process.env["GOOGLE_PLAY_SERVICE_ACCOUNT_JSON"] || "").trim();
  if (!raw) {
    return {
      verified: false,
      checkedRemotely: false,
      error: "Google Play verification is not configured.",
    };
  }

  try {
    const sa = parseServiceAccount(raw);
    const accessToken = await getGooglePlayAccessToken(sa);
    if (!accessToken) {
      return {
        verified: false,
        checkedRemotely: true,
        error: "Could not authenticate with Google Play API.",
      };
    }

    const url = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(
      params.packageName,
    )}/purchases/products/${encodeURIComponent(params.productId)}/tokens/${encodeURIComponent(params.purchaseToken)}`;

    const resp = await fetch(url, {
      redirect: "error",
      signal: AbortSignal.timeout(12000),
      headers: { Authorization: `Bearer ${accessToken}` },
    });

    if (!resp.ok) {
      return {
        verified: false,
        checkedRemotely: true,
        error: `Google Play rejected purchase token (${resp.status}).`,
      };
    }

    const data = (await resp.json().catch(() => ({}))) as { purchaseState?: number };
    // purchaseState === 0 means Purchased (1 = Canceled, 2 = Pending)
    if (!validPurchase(data, params.productId, params.userId)) {
      return {
        verified: false,
        checkedRemotely: true,
        error: "Check that Google Play completed the order for this Riffli account.",
      };
    }

    return { verified: true, checkedRemotely: true };
  } catch {
    console.error("Google Play verification failed");
    return {
      verified: false,
      checkedRemotely: true,
      error: "Could not verify purchase with Google Play.",
    };
  }
}

export async function grantPlayBillingCredits(params: {
  userId: string;
  productId: string;
  purchaseToken: string;
  orderId?: string | undefined;
}): Promise<
  | { ok: true; duplicate: boolean; creditsAdded: number; balance: number }
  | { ok: false; error: string; status: number }
> {
  const supabaseUrl = process.env["SUPABASE_URL"]?.trim();
  const serviceRoleKey = process.env["SUPABASE_SERVICE_ROLE_KEY"]?.trim();
  if (!supabaseUrl || !serviceRoleKey) {
    return { ok: false, error: "Server database configuration missing", status: 503 };
  }

  const pack = PLAY_PACKS[params.productId as PlayProductId];
  if (!Object.hasOwn(PLAY_PACKS, params.productId) || !pack) {
    return { ok: false, error: "Unknown Google Play product ID", status: 400 };
  }

  const admin = createClient<Database>(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: {
      fetch: (input, init) => {
        const headers = new Headers(init?.headers);
        if (
          serviceRoleKey.startsWith("sb_secret_") &&
          headers.get("authorization") === "Bearer " + serviceRoleKey
        )
          headers.delete("authorization");
        headers.set("apikey", serviceRoleKey);
        return fetch(input, {
          ...init,
          headers,
          redirect: "error",
          signal: AbortSignal.timeout(12000),
        });
      },
    },
  });

  // Stable idempotency key from purchaseToken so a token can never be credited twice
  const tokenHash = createHash("sha256").update(params.purchaseToken).digest("hex").slice(0, 32);
  const reference = `gplay:${tokenHash}`;

  const { data, error } = await admin.rpc("credit_verified_purchase", {
    p_user: params.userId,
    p_receipt: reference,
    p_amount: pack.credits,
  });
  if (error || !data) return { ok: false, error: "Could not credit wallet", status: 500 };
  return {
    ok: true,
    duplicate: data.duplicate,
    creditsAdded: data.duplicate ? 0 : pack.credits,
    balance: data.balance,
  };
}
