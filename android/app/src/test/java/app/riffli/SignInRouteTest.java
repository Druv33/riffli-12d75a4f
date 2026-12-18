package app.riffli;

public final class SignInRouteTest {
    private static final String HOST = "https://riffli.vercel.app";
    private static final String VALID = "https://test.supabase.co/auth/v1/authorize?provider=google"
            + "&redirect_to=https%3A%2F%2Friffli.vercel.app%2Fauth%2Fnative&code_challenge="
            + "1234567890123456789012345678901234567890a_-&code_challenge_method=s256&prompt=select_account";

    public static void main(String[] args) {
        if (!SignInRoute.allowed(VALID, HOST)) throw new AssertionError("PKCE challenge rejected");
        String[] invalid = { "", VALID.replace("https:", "http:"), VALID.replace("native", "callback"),
            VALID.replace("s256", "plain"), VALID.replace("google", "other"), VALID.replace("a_-", ""),
            VALID + "&provider=google", VALID + "#code=x", VALID + "&refresh_token=bad",
            VALID.replace("authorize", "token"), VALID.replace("riffli.vercel.app", "different.invalid") };
        for (String url : invalid)
            if (SignInRoute.allowed(url, HOST)) throw new AssertionError("Invalid sign-in accepted");
        System.out.println("Android OAuth route tests passed (12 checks)");
    }
}
