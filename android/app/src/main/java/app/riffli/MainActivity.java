package app.riffli;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Window;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override public void onCreate(Bundle savedInstanceState) {
        registerPlugin(RiffPlugin.class);
        super.onCreate(savedInstanceState);
        styleSystemBars();
        // Google blocks sign-in inside embedded WebViews; drop the "wv" marker so account picker works and redirects back here.
        try { android.webkit.WebSettings ws = getBridge().getWebView().getSettings(); ws.setUserAgentString(ws.getUserAgentString().replace("; wv", "")); } catch (Exception ignored) {}
        readShare(getIntent());
        readAuth(getIntent());
    }
    private void styleSystemBars() {
        Window w = getWindow();
        int bg = Color.parseColor("#FFFBF5");
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(bg);
        WindowInsetsControllerCompat ctrl = WindowCompat.getInsetsController(w, w.getDecorView());
        if (ctrl != null) {
            ctrl.setAppearanceLightStatusBars(true);
            ctrl.setAppearanceLightNavigationBars(true);
        }
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); readShare(intent); readAuth(intent); }
    // Google sign-in runs in the phone browser (it knows the phone's Google accounts) and returns via riffli://auth#tokens.
    private void readAuth(Intent i) {
        if (i == null || i.getData() == null || !"riffli".equals(i.getData().getScheme())) return;
        String frag = i.getData().getEncodedFragment();
        if (frag == null) return;
        try {
            String base = getBridge().getServerUrl();
            getBridge().getWebView().post(() -> getBridge().getWebView().loadUrl(base + "/auth/callback#" + frag));
        } catch (Exception ignored) {}
    }
    private void readShare(Intent i) {
        if (i != null && Intent.ACTION_SEND.equals(i.getAction()) && "text/plain".equals(i.getType()))
            RiffPlugin.sharedText = i.getStringExtra(Intent.EXTRA_TEXT);
    }
}
