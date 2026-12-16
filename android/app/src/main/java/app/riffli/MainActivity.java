package app.riffli;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Window;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    public static boolean foreground = false;
    public static final String EXTRA_REQUEST_MIC = "riffli_request_mic";
    public static final String EXTRA_OPEN_PATH = "riffli_open_path";
    private static final int REQ_MIC = 11;

    @Override public void onResume() {
        super.onResume();
        foreground = true;
        RiffBubbleService.hideSetupGuideOverlay();
        RiffPlugin.notifyAppResumed();
    }

    @Override public void onPause() {
        foreground = false;
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            foreground = true;
            RiffBubbleService.hideSetupGuideOverlay();
            RiffPlugin.notifyAppResumed();
        }
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        registerPlugin(RiffPlugin.class);
        registerPlugin(PlayBillingPlugin.class);
        super.onCreate(savedInstanceState);
        styleSystemBars();
        try {
            WebView wv = getBridge() != null ? getBridge().getWebView() : null;
            if (wv != null && wv.getSettings() != null) {
                wv.getSettings().setCacheMode(android.webkit.WebSettings.LOAD_DEFAULT);
                wv.getSettings().setDomStorageEnabled(true);
            }
        } catch (Exception ignored) {}
        readShare(getIntent());
        readAuth(getIntent());
        handleMicRequestIntent(getIntent());
        handleOpenPathIntent(getIntent());

        // Navigate back inside the app's tabs/pages instead of immediately exiting to phone home screen
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                WebView wv = getBridge() != null ? getBridge().getWebView() : null;
                if (wv != null && wv.canGoBack()) {
                    String currentUrl = wv.getUrl();
                    boolean isRoot = currentUrl != null && (currentUrl.endsWith(".app/") || currentUrl.endsWith(".app"));
                    if (!isRoot) {
                        wv.goBack();
                        return;
                    }
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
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

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        readShare(intent);
        readAuth(intent);
        handleMicRequestIntent(intent);
        handleOpenPathIntent(intent);
    }

    private void handleOpenPathIntent(Intent intent) {
        if (intent == null) return;
        String path = intent.getStringExtra(EXTRA_OPEN_PATH);
        if (path == null || !path.startsWith("/")) return;
        intent.removeExtra(EXTRA_OPEN_PATH);
        try {
            if (getBridge() == null || getBridge().getWebView() == null) return;
            String base = getBridge().getServerUrl();
            String target = base + path;
            getBridge().getWebView().postDelayed(() -> {
                try { getBridge().getWebView().loadUrl(target); } catch (Exception ignored) {}
            }, 250);
        } catch (Exception ignored) {}
    }

    private void handleMicRequestIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_REQUEST_MIC, false)) return;
        intent.removeExtra(EXTRA_REQUEST_MIC);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
        } else {
            notifyBubbleMicGranted();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC && grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            notifyBubbleMicGranted();
            android.widget.Toast.makeText(this, "Hands-free voice ON ✓", android.widget.Toast.LENGTH_SHORT).show();
            moveTaskToBack(true);
        }
    }

    private void notifyBubbleMicGranted() {
        try {
            Intent i = new Intent(this, RiffBubbleService.class);
            i.setAction("ENABLE_MIC_FGS");
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(i);
            else startService(i);
        } catch (Exception ignored) {}
    }

    // Google sign-in runs in the phone browser (it knows the phone's Google accounts) and returns via an encrypted riffli://auth payload.
    private void readAuth(Intent i) {
        if (i == null || i.getData() == null || (!"riffli".equals(i.getData().getScheme()) || !"auth".equals(i.getData().getHost()))) return;
        String frag = i.getData().getEncodedFragment();
        i.setData(null);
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
