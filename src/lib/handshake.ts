// Only the initiating WebView has the ephemeral private key. The system browser
// stores the public pairing and the SDK's PKCE verifier in its own tab.
type Pair = { state: string; publicKey: string; at: number };
type Pending = Pair & { secret: JsonWebKey };
type Tokens = { access_token: string; refresh_token: string };
const localKey = "riffli.pending.v1",
  browserKey = "riffli.chrome.v1";
const ec = { name: "ECDH", namedCurve: "P-256" };
const enc = new TextEncoder();
const b64 = (bytes: ArrayBuffer) =>
  btoa(String.fromCharCode(...new Uint8Array(bytes)))
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/, "");
const unpack = (s: string) =>
  Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (x) => x.charCodeAt(0));
const pub = (s: string) => crypto.subtle.importKey("raw", unpack(s), ec, false, []);
const pairValid = (v: Pair) =>
  !!v &&
  /^[\w-]{43}$/.test(v.state) &&
  /^B[\w-]{86}$/.test(v.publicKey) &&
  Number.isFinite(v.at) &&
  Date.now() >= v.at &&
  Date.now() - v.at < 900000;
const keyFor = async (secret: CryptoKey, remote: string) =>
  crypto.subtle.deriveKey(
    { name: "ECDH", public: await pub(remote) },
    secret,
    { name: "AES-GCM", length: 256 },
    false,
    ["encrypt", "decrypt"],
  );
const aad = (p: Pair) => enc.encode("riffli/v1/" + p.state + "/" + p.publicKey);

export async function beginNativeSession(origin: string) {
  const keys = await crypto.subtle.generateKey(ec, true, ["deriveKey"]);
  const value: Pending = {
    state: b64(crypto.getRandomValues(new Uint8Array(32)).buffer),
    publicKey: b64(await crypto.subtle.exportKey("raw", keys.publicKey)),
    secret: await crypto.subtle.exportKey("jwk", keys.privateKey),
    at: Date.now(),
  };
  localStorage.setItem(localKey, JSON.stringify(value));
  return (
    origin +
    "/auth/native?" +
    new URLSearchParams({ state: value.state, publicKey: value.publicKey })
  );
}

export async function acceptPair(params: URLSearchParams) {
  const pair = {
    state: params.get("state") || "",
    publicKey: params.get("publicKey") || "",
    at: Date.now(),
  };
  if (!pairValid(pair) || Array.from(params.keys()).length !== 2)
    throw new Error("Invalid return address.");
  await pub(pair.publicKey);
  try {
    localStorage.setItem(browserKey, JSON.stringify(pair));
  } catch {
    sessionStorage.setItem(browserKey, JSON.stringify(pair));
  }
  return pair;
}
export function getPair(): Pair | null {
  let raw: string | null = null;
  try {
    raw = localStorage.getItem(browserKey);
  } catch {
    raw = null;
  }
  if (!raw) {
    try {
      raw = sessionStorage.getItem(browserKey);
    } catch {
      raw = null;
    }
  }
  const found = raw ? JSON.parse(raw) : null;
  if (!pairValid(found)) {
    clearPair();
    return null;
  }
  return found;
}
export function clearPair() {
  try {
    localStorage.removeItem(browserKey);
  } catch {}
  try {
    sessionStorage.removeItem(browserKey);
  } catch {}
}

export async function sealNativeSession(pair: Pair, tokens: Tokens) {
  if (!pairValid(pair) || !tokens.access_token || !tokens.refresh_token)
    throw new Error("Login expired.");
  const keys = await crypto.subtle.generateKey(ec, true, ["deriveKey"]);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const key = await keyFor(keys.privateKey, pair.publicKey);
  const payload = enc.encode(
    JSON.stringify({ access_token: tokens.access_token, refresh_token: tokens.refresh_token }),
  );
  const data = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData: aad(pair) },
    key,
    payload,
  );
  const sender = b64(await crypto.subtle.exportKey("raw", keys.publicKey));
  return (
    "riffli://auth#state=" +
    pair.state +
    "&sealed=" +
    sender +
    "." +
    b64(iv.buffer) +
    "." +
    b64(data)
  );
}
export async function openNativeSession(params: URLSearchParams): Promise<Tokens> {
  const pair: Pending = JSON.parse(localStorage.getItem(localKey) || "null");
  if (!pairValid(pair)) localStorage.removeItem(localKey);
  const box = params.get("sealed") || "";
  if (
    !pairValid(pair) ||
    params.get("state") !== pair.state ||
    Array.from(params.keys()).length !== 2 ||
    !/^B[\w-]{86}\.[\w-]{16}\.[\w-]{40,16000}$/.test(box)
  )
    throw new Error("Login expired.");
  const [sender, nonce, body] = box.split(".");
  const secret = await crypto.subtle.importKey("jwk", pair.secret, ec, false, ["deriveKey"]);
  const data = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: unpack(nonce!), additionalData: aad(pair) },
    await keyFor(secret, sender!),
    unpack(body!),
  );
  const tokens = JSON.parse(new TextDecoder().decode(data));
  if (
    !tokens?.access_token ||
    !tokens.refresh_token ||
    typeof tokens.access_token !== "string" ||
    typeof tokens.refresh_token !== "string"
  )
    throw new Error("Login expired.");
  if (localStorage.getItem(localKey) !== JSON.stringify(pair)) throw new Error("Login expired.");
  localStorage.removeItem(localKey);
  return { access_token: tokens.access_token, refresh_token: tokens.refresh_token };
}

export function oauthDetail(params: URLSearchParams) {
  const code = (params.get("error_code") || params.get("error") || "").toLowerCase();
  const detail = (params.get("error_description") || "").toLowerCase();
  if (/denied|cancel/.test(code + " " + detail))
    return "Google sign-in was cancelled. Choose your account to continue.";
  if (/invalid_client|client secret|oauth2|provider|exchange external/.test(code + " " + detail))
    return "Google could not verify the app configuration. Check the Google provider in Supabase.";
  if (/expired|state|flow|bad_code|challenge/.test(code + " " + detail))
    return "The sign-in link expired. Start again on this device.";
  return "Google sign-in did not finish. Check your connection and try again.";
}
