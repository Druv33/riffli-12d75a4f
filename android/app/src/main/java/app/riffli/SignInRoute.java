package app.riffli;

import java.net.URI;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;

/** The system browser may open only a Google PKCE challenge for this app's return route. */
final class SignInRoute {
    private SignInRoute() {}

    static boolean acceptsReturn(String frag) {
        return frag != null && (frag.equals("retry=1")
            || frag.matches("code=[a-zA-Z0-9._~-]{16,512}")
            || frag.matches("state=[A-Za-z0-9_-]{43}&sealed=B[A-Za-z0-9_-]{86}[.][A-Za-z0-9_-]{16}[.][A-Za-z0-9_-]{40,16000}"));
    }

    static boolean allowed(String url, String origin) {
        try {
            if (url.startsWith(origin + "/auth/native?") && origin.startsWith("https://")) {
                return url.substring((origin + "/auth/native?").length())
                    .matches("state=[A-Za-z0-9_-]{43}&publicKey=B[A-Za-z0-9_-]{86}");
            }
            URI endpoint = new URI(url);
            if (!"https".equals(endpoint.getScheme()) || (endpoint.getHost() == null || !endpoint.getHost().matches("[a-z0-9-]+\\.supabase\\.co"))
                    || endpoint.getRawUserInfo() != null || endpoint.getPort() != -1
                    || endpoint.getRawFragment() != null
                    || !"/auth/v1/authorize".equals(endpoint.getRawPath())
                    || endpoint.getRawQuery() == null) return false;
            Map<String, String> query = new HashMap<>();
            for (String pair : endpoint.getRawQuery().split("&")) {
                String[] field = pair.split("=", 2);
                if (field.length != 2) return false;
                String name = URLDecoder.decode(field[0], "UTF-8");
                if (query.put(name, URLDecoder.decode(field[1], "UTF-8")) != null) return false;
            }
            return "google".equals(query.get("provider"))
                && (origin + "/auth/native").equals(query.get("redirect_to"))
                && "s256".equalsIgnoreCase(query.get("code_challenge_method"))
                && query.getOrDefault("code_challenge", "").matches("[A-Za-z0-9_-]{43}")
                && !query.containsKey("access_token") && !query.containsKey("refresh_token");
        } catch (Exception e) {
            return false;
        }
    }
}
