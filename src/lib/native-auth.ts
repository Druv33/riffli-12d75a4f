// Track one pending sign-in. Bare code handling is retained for web and older Android installs.
// Current Android builds return a state-bound encrypted envelope via handshake.ts.
const pendingKey = "riffli.pkce.started";
export function beginLogin(native: boolean) {
  localStorage.setItem(pendingKey, JSON.stringify({ at: Date.now(), native }));
}
export function consumeLogin(native: boolean) {
  const request = JSON.parse(localStorage.getItem(pendingKey) || "null");
  const age = Date.now() - request?.at;
  if (request?.native !== native || !Number.isFinite(age) || age < 0 || age > 15 * 60_000)
    throw new Error("Sign-in expired. Start again in Riffli.");
  localStorage.removeItem(pendingKey);
}
export function authCode(params: URLSearchParams) {
  const code = params.get("code");
  if (
    params.has("error") ||
    params.has("access_token") ||
    params.has("refresh_token") ||
    !code ||
    params.getAll("code").length !== 1 ||
    !/^[A-Za-z0-9._~-]{16,512}$/.test(code)
  )
    throw new Error("Sign-in was cancelled or the link expired.");
  return code;
}
export function nativeReturn(search: string) {
  return "riffli://auth#code=" + encodeURIComponent(authCode(new URLSearchParams(search)));
}
