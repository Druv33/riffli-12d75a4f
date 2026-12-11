// Only the launching WebView owns the decryption key. A custom-scheme interceptor sees ciphertext, not a session.
const KEY = "riffli-native-login";
const encode = (b: ArrayBuffer) => btoa(String.fromCharCode(...new Uint8Array(b))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const decode = (s: string) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
export type NativeLoginRequest = { state: string; publicKey: string };

function writeKey(value: string) {
  try { localStorage.setItem(KEY, value); } catch {}
  try { sessionStorage.setItem(KEY, value); } catch {}
}

function readKey(): string | null {
  try {
    const v = localStorage.getItem(KEY);
    if (v) return v;
  } catch {}
  try {
    return sessionStorage.getItem(KEY);
  } catch {
    return null;
  }
}

function clearKey() {
  try { localStorage.removeItem(KEY); } catch {}
  try { sessionStorage.removeItem(KEY); } catch {}
}

export async function beginNativeLogin(): Promise<NativeLoginRequest> {
  const pair = await crypto.subtle.generateKey(
    { name: "RSA-OAEP", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
    true,
    ["encrypt", "decrypt"],
  );
  const state = crypto.randomUUID();
  writeKey(JSON.stringify({ state, created: Date.now(), privateKey: await crypto.subtle.exportKey("jwk", pair.privateKey) }));
  return { state, publicKey: encode(await crypto.subtle.exportKey("spki", pair.publicKey)) };
}

export async function sealNativeSession(request: NativeLoginRequest, session: { access_token: string; refresh_token: string }) {
  const publicKey = await crypto.subtle.importKey("spki", decode(request.publicKey), { name: "RSA-OAEP", hash: "SHA-256" }, false, ["encrypt"]);
  const aes = await crypto.subtle.generateKey({ name: "AES-GCM", length: 256 }, true, ["encrypt"]);
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const encrypted = await crypto.subtle.encrypt(
    { name: "AES-GCM", iv, additionalData: new TextEncoder().encode(request.state) },
    aes,
    new TextEncoder().encode(JSON.stringify(session)),
  );
  const key = await crypto.subtle.encrypt({ name: "RSA-OAEP" }, publicKey, await crypto.subtle.exportKey("raw", aes));
  return `riffli://auth#${new URLSearchParams({ state: request.state, key: encode(key), iv: encode(iv.buffer), payload: encode(encrypted) })}`;
}

export async function openNativeSession(fragment: string) {
  const p = new URLSearchParams(fragment.replace(/^#/, ""));
  const stored = JSON.parse(readKey() || "null") as { state: string; created: number; privateKey: JsonWebKey } | null;
  if (!stored || p.get("state") !== stored.state || Date.now() - stored.created > 15 * 60_000) {
    if (stored && Date.now() - stored.created > 15 * 60_000) clearKey();
    throw new Error("Sign-in request expired");
  }
  const privateKey = await crypto.subtle.importKey("jwk", stored.privateKey, { name: "RSA-OAEP", hash: "SHA-256" }, false, ["decrypt"]);
  const key = await crypto.subtle.decrypt({ name: "RSA-OAEP" }, privateKey, decode(p.get("key") || ""));
  const aes = await crypto.subtle.importKey("raw", key, "AES-GCM", false, ["decrypt"]);
  const raw = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: decode(p.get("iv") || ""), additionalData: new TextEncoder().encode(stored.state) },
    aes,
    decode(p.get("payload") || ""),
  );
  const session = JSON.parse(new TextDecoder().decode(raw)) as { access_token: string; refresh_token: string };
  if (!session.access_token || !session.refresh_token) throw new Error("Incomplete sign-in");
  clearKey();
  return session;
}
