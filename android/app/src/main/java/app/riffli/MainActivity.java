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
import com.getcapacitor.BridgeWebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.net.Uri;
import java.io.InputStream;
import java.io.IOException;

public class MainActivity extends BridgeActivity {
    public static volatile boolean foreground = false;
    public static final String EXTRA_OPEN_PATH = "riffli_open_path";

    @Override public void onResume() {
        super.onResume();
        foreground = true;
        RiffAccessibilityService.enabledWindow = false;
        RiffBubbleService.hideNow(this);
        RiffBubbleService.hideSetupGuideOverlay();
        RiffPlugin.notifyAppResumed();
    }

    @Override public void onPause() {
        foreground = false;
        getWindow().getDecorView().postDelayed(() -> {
            if(!foreground && RiffAccessibilityService.instance!=null) RiffAccessibilityService.instance.refreshActiveApp();
        }, 300);
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            getWindow().getDecorView().post(this::styleSystemBars);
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
                // Resolve only packaged, same-origin media. Navigation, API and authentication stay on HTTPS.
                final Uri origin = Uri.parse(getBridge().getServerUrl());
                getBridge().setWebViewClient(new BridgeWebViewClient(getBridge()) {
                    @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                        Uri url = request.getUrl();
                        String path = url.getPath();
                        if (!request.isForMainFrame() && "GET".equals(request.getMethod())
                            && "https".equals(url.getScheme()) && url.getAuthority() != null
                            && url.getAuthority().equals(origin.getAuthority()) && path != null) {
                            try {
                                if (path.matches("/tour/(coffee|studio|friends|office|road)[.]jpg"))
                                    return asset("image/jpeg", getAssets().open(path.substring(1)));
                                if (path.matches("/fonts/(outfit|bricolage-grotesque)[.]woff2"))
                                    return asset("font/woff2", getAssets().open(path.substring(1)));
                                if (path.matches("/assets/riff_(arrow|bloom)-[A-Za-z0-9_-]+[.]webp"))
                                    return asset("image/webp", getResources().openRawResource(path.contains("arrow") ? R.drawable.riff_arrow : R.drawable.riff_bloom));
                            } catch (IOException | android.content.res.Resources.NotFoundException ignored) {}
                        }
                        return super.shouldInterceptRequest(view, request);
                    }
                    private WebResourceResponse asset(String type, InputStream stream) {
                        return new WebResourceResponse(type, null, stream);
                    }
                });
            }
        } catch (Exception ignored) {}
        readShare(getIntent());
        readAuth(getIntent());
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

    private static final int REQ_NOTIF_PERM = 9041;
    private static final int REQ_MIC_PERM = 9042;

    void requestPostLoginPermissions() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERM);
                return;
            }
            requestMicAfterNotification();
        } catch (Exception ignored) {}
    }

    private void requestMicAfterNotification() {
        try {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC_PERM);
            } else {
                getSharedPreferences("riff", MODE_PRIVATE)
                        .edit()
                        .putBoolean("voiceConsent3", true)
                        .apply();
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF_PERM) {
            getWindow().getDecorView().postDelayed(this::requestMicAfterNotification, 220);
        } else if (requestCode == REQ_MIC_PERM && permissions != null && grantResults != null) {
            for (int i = 0; i < permissions.length && i < grantResults.length; i++) {
                if (Manifest.permission.RECORD_AUDIO.equals(permissions[i])
                        && grantResults[i] == PackageManager.PERMISSION_GRANTED) {
                    getSharedPreferences("riff", MODE_PRIVATE)
                            .edit()
                            .putBoolean("voiceConsent3", true)
                            .apply();
                }
            }
        }
    }

    private boolean photoHeader;
    void setPhotoHeader(boolean photo) {
        photoHeader = photo;
        styleSystemBars();
    }
    private void styleSystemBars() {
        Window w = getWindow();
        int bg = Color.parseColor("#FFFBF5");
        int top = photoHeader ? Color.parseColor("#291E1B") : bg;
        w.setStatusBarColor(top);
        if (getBridge() != null && getBridge().getWebView() != null &&
                getBridge().getWebView().getParent() instanceof android.view.View parent)
            parent.setBackgroundColor(top);
        w.setNavigationBarColor(bg);
        WindowInsetsControllerCompat ctrl = WindowCompat.getInsetsController(w, w.getDecorView());
        if (ctrl != null) {
            ctrl.setAppearanceLightStatusBars(!photoHeader);
            ctrl.setAppearanceLightNavigationBars(true);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        readShare(intent);
        readAuth(intent);
        handleOpenPathIntent(intent);
    }

    private void handleOpenPathIntent(Intent intent) {
        if (intent == null) return;
        String path = intent.getStringExtra(EXTRA_OPEN_PATH);
        if (path == null || !path.startsWith("/")) return;
        intent.removeExtra(EXTRA_OPEN_PATH);
        try {
            if (getBridge() == null || getBridge().getWebView() == null) return;
            String base = RiffBubbleService.origin(this);
            String target = base + path;
            getBridge().getWebView().postDelayed(() -> {
                try { getBridge().getWebView().loadUrl(target); } catch (Exception ignored) {}
            }, 250);
        } catch (Exception ignored) {}
    }

    // Return only bound encrypted envelopes or single-use codes. Never accept raw tokens.
    private void readAuth(Intent i) {
        if (i == null || i.getData() == null || (!"riffli".equals(i.getData().getScheme()) || !"auth".equals(i.getData().getHost()))) return;
        String frag = i.getData().getEncodedFragment();
        i.setData(null);
        if (!SignInRoute.acceptsReturn(frag)) return;
        try {
            String base = RiffBubbleService.origin(this);
            getBridge().getWebView().post(() -> getBridge().getWebView().loadUrl(base + ("retry=1".equals(frag) ? "/" : "/auth/callback#" + frag)));
        } catch (Exception ignored) {}
    }

    private void readShare(Intent i) {
        if (i != null && Intent.ACTION_SEND.equals(i.getAction()) && "text/plain".equals(i.getType()))
            RiffPlugin.sharedText = i.getStringExtra(Intent.EXTRA_TEXT);
    }
}
