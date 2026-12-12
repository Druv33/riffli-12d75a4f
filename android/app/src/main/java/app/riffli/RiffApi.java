package app.riffli;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import org.json.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Keep one request reference across an auth retry. No retries for ambiguous network errors. */
final class RiffApi {
    static final class HttpFailure extends IOException {
        HttpFailure(int code) {
            super(
                    code == 404 || code >= 300 && code < 400
                            ? "Server route unavailable. Publish the matching web update."
                            : code == 413
                                    ? "Screen data is too large. Try one image."
                                    : code == 429
                                            ? "Too many requests. Wait a moment before retrying."
                                            : "Unexpected server response ("
                                                    + code
                                                    + "). Check your wallet before retrying.");
        }
    }

    static final Object SESSION = new Object();
    private static final Object REFRESH = new Object();
    private final SharedPreferences prefs;
    private final String owner;
    private final String base;

    RiffApi(Context c) {
        prefs = c.getSharedPreferences("riff", Context.MODE_PRIVATE);
        owner = prefs.getString("userId", "");
        base = prefs.getString("apiBase", "").replaceAll("/+$", "");
    }

    boolean valid() {
        return !owner.isEmpty()
                && owner.equals(prefs.getString("userId", ""))
                && prefs.getBoolean("bubbleEnabled", false);
    }

    String reference() {
        return owner + ":" + UUID.randomUUID();
    }

    static long expiry(String jwt) {
        try {
            return new JSONObject(
                            new String(
                                    Base64.decode(
                                            jwt.split("\\.")[1],
                                            Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING),
                                    StandardCharsets.UTF_8))
                    .optLong("exp", 0);
        } catch (Exception e) {
            return 0;
        }
    }

    private static JSONObject post(String url, String token, String key, JSONObject payload)
            throws Exception {
        if (!url.startsWith("https://")) throw new IOException("HTTPS required");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(9000);
            c.setReadTimeout(key == null ? 55000 : 13000);
            c.setRequestMethod("POST");
            c.setInstanceFollowRedirects(false);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            if (key != null) c.setRequestProperty("apikey", key);
            else c.setRequestProperty("Authorization", "Bearer " + token);
            byte[] data = payload.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(data.length);
            try (OutputStream out = c.getOutputStream()) {
                out.write(data);
            }
            int code = c.getResponseCode();
            if (code == 401) return new JSONObject().put("status", 401);
            InputStream stream = code < 400 ? c.getInputStream() : c.getErrorStream();
            if (stream == null) throw new HttpFailure(code);
            StringBuilder raw = new StringBuilder();
            try (BufferedReader br =
                    new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                for (String line; (line = br.readLine()) != null; ) raw.append(line);
            }
            try {
                return new JSONObject(raw.toString()).put("status", code);
            } catch (JSONException bad) {
                throw new HttpFailure(code);
            }
        } finally {
            c.disconnect();
        }
    }

    private boolean refresh(String stale) throws Exception {
        synchronized (REFRESH) {
            if (!valid()) return false;
            if (!stale.equals(prefs.getString("accessToken", ""))) return true;
            String refresh = prefs.getString("refreshToken", ""),
                    key = prefs.getString("supabaseKey", ""),
                    url = prefs.getString("supabaseUrl", "");
            if (refresh.isEmpty() || key.isEmpty() || !url.startsWith("https://")) return false;
            JSONObject r =
                    post(
                            url.replaceAll("/+$", "") + "/auth/v1/token?grant_type=refresh_token",
                            null,
                            key,
                            new JSONObject().put("refresh_token", refresh));
            if (r.optInt("status") >= 500 || r.optInt("status") == 429)
                throw new IOException("Auth unavailable");
            String token = r.optString("access_token", "");
            if (token.isEmpty()
                    || r.optJSONObject("user") == null
                    || !owner.equals(r.getJSONObject("user").optString("id"))) return false;
            synchronized (SESSION) {
                if (!valid()) return false;
                if (!stale.equals(prefs.getString("accessToken", ""))) return true;
                prefs.edit()
                        .putString("accessToken", token)
                        .putString("refreshToken", r.optString("refresh_token", refresh))
                        .apply();
                return true;
            }
        }
    }

    JSONObject call(JSONObject payload) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            String token;
            synchronized (SESSION) {
                if (!valid()) throw new IOException("Account changed");
                token = prefs.getString("accessToken", "");
            }
            JSONObject r = post(base + "/api/reply", token, null, payload);
            if (!valid()) throw new IOException("Account changed");
            if (r.optInt("status") != 401) return r;
            if (attempt != 0 || !refresh(token)) break;
        }
        return new JSONObject()
                .put("status", 401)
                .put("errorCode", "AUTH")
                .put("error", "Open Riffli to renew your Google session.");
    }
}
