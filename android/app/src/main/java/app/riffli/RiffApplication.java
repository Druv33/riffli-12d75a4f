package app.riffli;

import android.app.Application;
import android.content.SharedPreferences;

/** Invalidate old sign-in state before either the service or WebView can read it. */
public final class RiffApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        SharedPreferences prefs = getSharedPreferences("riff", MODE_PRIVATE);
        String origin = RiffBubbleService.origin(this);
        if (origin.equals(prefs.getString("sessionOrigin", ""))) return;
        // Unmarked sessions came from the old backend. Keep local preferences and
        // position, but stop the bubble until the owner signs into this origin.
        prefs.edit().putString("sessionOrigin", origin).putString("apiBase", origin)
            .remove("accessToken").remove("refreshToken").remove("userId")
            .remove("supabaseUrl").remove("supabaseKey").remove("cachedCredits")
            .remove("customApiKey").putBoolean("bubbleEnabled", false).apply();
    }
}
