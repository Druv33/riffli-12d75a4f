package app.riffli;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Base64;
import androidx.browser.customtabs.CustomTabColorSchemeParams;
import androidx.browser.customtabs.CustomTabsIntent;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@CapacitorPlugin(name = "Riff")
public class RiffPlugin extends Plugin {
    public static String sharedText = null;
    private static RiffPlugin activePlugin = null;

    @Override
    public void load() {
        super.load();
        activePlugin = this;
    }

    @Override
    protected void handleOnDestroy() {
        if (activePlugin == this) activePlugin = null;
        super.handleOnDestroy();
    }

    /** Called by MainActivity on resume or window focus gain (e.g. closing battery dialog) for instant permission refresh. */
    public static void notifyAppResumed() {
        RiffPlugin p = activePlugin;
        if (p != null) {
            p.notifyListeners("appResumed", new JSObject());
        }
    }

    @PluginMethod public void status(PluginCall call) {
        JSObject r = new JSObject();
        r.put("overlay", Settings.canDrawOverlays(getContext()));
        r.put("reader", RiffAccessibilityService.instance != null);
        r.put("running", RiffBubbleService.running);
        PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        r.put("background", pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName()));
        r.put("mic", getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED);
        call.resolve(r);
    }

    @PluginMethod public void openOverlaySettings(PluginCall call) { open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION); call.resolve(); }
    @PluginMethod public void openReaderSettings(PluginCall call) { open(Settings.ACTION_ACCESSIBILITY_SETTINGS); call.resolve(); }
    @PluginMethod public void openAppInfo(PluginCall call) { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS); call.resolve(); }

    @PluginMethod public void showSetupGuide(PluginCall call) {
        String title = call.getString("title", "Riffli Setup Guide");
        String body = call.getString("body", "Turn on the switch, then return to Riffli.");
        RiffBubbleService.showSetupGuideOverlay(getContext(), title, body);
        call.resolve();
    }

    @PluginMethod public void hideSetupGuide(PluginCall call) {
        RiffBubbleService.hideSetupGuideOverlay();
        call.resolve();
    }

    @PluginMethod public void requestBackground(PluginCall call) {
        PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName())) {
            call.resolve();
            return;
        }
        try {
            open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        } catch (Exception e) {
            try { open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS); } catch (Exception ignored) {}
        }
        call.resolve();
    }

    private void open(String action) {
        Intent i = new Intent(action);
        if (!Settings.ACTION_ACCESSIBILITY_SETTINGS.equals(action)
            && !Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS.equals(action)) {
            i.setData(Uri.parse("package:" + getContext().getPackageName()));
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
    }

    @PluginMethod public void openBrowser(PluginCall call) {
        String url = call.getString("url", "");
        if (url == null || url.isEmpty()) {
            call.resolve();
            return;
        }
        Uri uri = Uri.parse(url);
        try {
            CustomTabColorSchemeParams colors = new CustomTabColorSchemeParams.Builder()
                .setToolbarColor(Color.parseColor("#FFFBF5"))
                .build();
            CustomTabsIntent customTabsIntent = new CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(colors)
                .setShowTitle(true)
                .setShareState(CustomTabsIntent.SHARE_STATE_OFF)
                .build();
            Activity activity = getActivity();
            if (activity != null) {
                customTabsIntent.launchUrl(activity, uri);
            } else {
                customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                customTabsIntent.launchUrl(getContext(), uri);
            }
        } catch (Exception e) {
            Intent i = new Intent(Intent.ACTION_VIEW, uri);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        }
        call.resolve();
    }

    /** Returns installed launchable apps with their real Android icons (compact 72x72 PNG data URLs) for 1-tap app adding. */
    @PluginMethod public void getInstalledApps(PluginCall call) {
        new Thread(() -> {
            JSArray arr = new JSArray();
            try {
                PackageManager pm = getContext().getPackageManager();
                Intent main = new Intent(Intent.ACTION_MAIN, null);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> list = pm.queryIntentActivities(main, 0);
                Collections.sort(list, (a, b) -> {
                    String la = String.valueOf(a.loadLabel(pm)).toLowerCase(Locale.ROOT);
                    String lb = String.valueOf(b.loadLabel(pm)).toLowerCase(Locale.ROOT);
                    return la.compareTo(lb);
                });
                String ownPkg = getContext().getPackageName();
                Set<String> seen = new HashSet<>();
                for (ResolveInfo ri : list) {
                    if (ri == null || ri.activityInfo == null) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg == null || pkg.equals(ownPkg) || !seen.add(pkg)) continue;
                    String name = String.valueOf(ri.loadLabel(pm)).trim();
                    if (name.isEmpty()) continue;
                    String iconUrl = drawableToDataUrl(ri.loadIcon(pm));
                    JSObject item = new JSObject();
                    item.put("name", name);
                    item.put("packageName", pkg);
                    item.put("icon", iconUrl);
                    arr.put(item);
                    if (arr.length() >= 80) break;
                }
            } catch (Exception ignored) {}
            JSObject r = new JSObject();
            r.put("apps", arr);
            call.resolve(r);
        }).start();
    }

    private String drawableToDataUrl(Drawable drawable) {
        if (drawable == null) return "";
        try {
            int sz = 72;
            Bitmap bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            drawable.setBounds(0, 0, sz, sz);
            drawable.draw(canvas);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 85, baos);
            bmp.recycle();
            return "data:image/png;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception ignored) {
            return "";
        }
    }

    @PluginMethod public void getAuthTokens(PluginCall call) {
        SharedPreferences prefs = getContext().getSharedPreferences("riff", Context.MODE_PRIVATE);
        String access = prefs.getString("accessToken", "");
        String refresh = prefs.getString("refreshToken", "");
        if ((access == null || access.isEmpty()) && RiffBubbleService.accessToken != null) {
            access = RiffBubbleService.accessToken;
        }
        if ((refresh == null || refresh.isEmpty()) && RiffBubbleService.refreshToken != null) {
            refresh = RiffBubbleService.refreshToken;
        }
        JSObject r = new JSObject();
        r.put("accessToken", access != null ? access : "");
        r.put("refreshToken", refresh != null ? refresh : "");
        call.resolve(r);
    }

    @PluginMethod public void syncAuthTokens(PluginCall call) {
        String access = call.getString("accessToken", "");
        String refresh = call.getString("refreshToken", "");
        if (access != null && !access.isEmpty()) {
            RiffBubbleService.accessToken = access;
        }
        if (refresh != null && !refresh.isEmpty()) {
            RiffBubbleService.refreshToken = refresh;
        }
        SharedPreferences.Editor ed = getContext().getSharedPreferences("riff", Context.MODE_PRIVATE).edit();
        if (access != null && !access.isEmpty()) ed.putString("accessToken", access);
        if (refresh != null && !refresh.isEmpty()) ed.putString("refreshToken", refresh);
        ed.apply();
        call.resolve();
    }

    @PluginMethod public void clearAuthTokens(PluginCall call) {
        RiffBubbleService.accessToken = "";
        RiffBubbleService.refreshToken = "";
        RiffBubbleService.userId = "";
        getContext().getSharedPreferences("riff", Context.MODE_PRIVATE).edit()
            .remove("accessToken")
            .remove("refreshToken")
            .remove("userId")
            .putBoolean("bubbleEnabled", false)
            .apply();
        try {
            RiffBubbleService.hideNow(getContext());
            Intent stop = new Intent(getContext(), RiffBubbleService.class);
            stop.setAction("STOP");
            getContext().startService(stop);
        } catch (Exception ignored) {}
        call.resolve();
    }

    @PluginMethod public void requestMicrophone(PluginCall call) {
        if (getContext().checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED && getActivity() != null) {
            getActivity().requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 11);
        }
        call.resolve();
    }

    @PluginMethod public void requestNotifications(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33) getActivity().requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9);
        call.resolve();
    }

    @PluginMethod public void notify(PluginCall call) {
        if (Build.VERSION.SDK_INT < 33 || getContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManager nm = getContext().getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("riff_account", "Riffli account", NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(getContext(), MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(getContext(), 22, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(getContext(), "riff_account") : new Notification.Builder(getContext());
            nm.notify(22, b.setSmallIcon(R.drawable.ic_stat_riff).setContentTitle(call.getString("title", "Riffli")).setContentText(call.getString("body", "Open Riffli")).setAutoCancel(true).setContentIntent(pi).build());
        }
        call.resolve();
    }

    @PluginMethod public void start(PluginCall call) {
        RiffBubbleService.apiBase = call.getString("apiBase", "");
        RiffBubbleService.tone = call.getString("tone", "Auto");
        RiffBubbleService.language = call.getString("language", "Auto");
        String token = call.getString("accessToken", "");
        String rToken = call.getString("refreshToken", "");
        String sUrl = call.getString("supabaseUrl", "");
        String sKey = call.getString("supabaseKey", "");
        String cApiKey = call.getString("customApiKey", "");
        String userId = call.getString("userId", "");
        PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        boolean bgOk = pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName());
        boolean overlayOk = Settings.canDrawOverlays(getContext());
        boolean readerOk = RiffAccessibilityService.instance != null;
        if (token.isEmpty() || userId.isEmpty() || !overlayOk || !readerOk || !bgOk) {
            call.reject("Sign in and complete all 3 setup permissions first.");
            return;
        }
        RiffBubbleService.accessToken = token;
        if (!rToken.isEmpty()) RiffBubbleService.refreshToken = rToken;
        if (!sUrl.isEmpty()) RiffBubbleService.supabaseUrl = sUrl;
        if (!sKey.isEmpty()) RiffBubbleService.supabaseKey = sKey;
        RiffBubbleService.customApiKey = cApiKey;
        RiffBubbleService.userId = userId;
        boolean autoMem = call.getBoolean("autoMemory", true);
        RiffBubbleService.autoMemory = autoMem;
        RiffAccessibilityService.dismissedPackage = "";
        RiffAccessibilityService.enabledApps.clear();
        RiffAccessibilityService.enabledPackages.clear();
        RiffAccessibilityService.disabledPackages.clear();
        Set<String> enabledSet = new HashSet<>();
        Set<String> disabledSet = new HashSet<>();
        try {
            JSArray apps = call.getArray("apps", new JSArray());
            for (int i = 0; i < apps.length(); i++) {
                JSONObject app = apps.getJSONObject(i);
                if (app.optBoolean("enabled", true)) {
                    String name = app.optString("app_name");
                    String pkg = app.optString("package_name");
                    if (!name.isEmpty()) RiffAccessibilityService.enabledApps.add(name);
                    if (!pkg.isEmpty() && !"null".equals(pkg)) {
                        RiffAccessibilityService.enabledPackages.add(pkg);
                        enabledSet.add(pkg);
                    }
                } else {
                    String pkg = app.optString("package_name");
                    if (!pkg.isEmpty() && !"null".equals(pkg)) {
                        RiffAccessibilityService.disabledPackages.add(pkg);
                        disabledSet.add(pkg);
                    }
                }
            }
        } catch (Exception ignored) {}
        SharedPreferences.Editor ed = getContext().getSharedPreferences("riff", Context.MODE_PRIVATE).edit()
            .putString("accessToken", token)
            .putString("customApiKey", cApiKey)
            .putString("userId", userId)
            .putBoolean("autoMemory", autoMem)
            .putBoolean("bubbleEnabled", true)
            .putStringSet("enabledPackages", enabledSet)
            .putStringSet("disabledPackages", disabledSet)
            .putStringSet("enabledApps", new HashSet<>(RiffAccessibilityService.enabledApps));
        if (!rToken.isEmpty()) ed.putString("refreshToken", rToken);
        if (!sUrl.isEmpty()) ed.putString("supabaseUrl", sUrl);
        if (!sKey.isEmpty()) ed.putString("supabaseKey", sKey);
        ed.apply();
        if (Build.VERSION.SDK_INT >= 33 && getContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            getActivity().requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9);
        }
        Intent i = new Intent(getContext(), RiffBubbleService.class);
        if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(i);
        else getContext().startService(i);
        call.resolve();
    }

    @PluginMethod public void setAutoMemory(PluginCall call) {
        boolean enabled = call.getBoolean("enabled", true);
        RiffBubbleService.autoMemory = enabled;
        getContext().getSharedPreferences("riff", Context.MODE_PRIVATE).edit()
            .putBoolean("autoMemory", enabled)
            .apply();
        call.resolve();
    }

    @PluginMethod public void syncCredits(PluginCall call) {
        Integer bal = call.getInt("balance");
        if (bal != null) {
            RiffBubbleService.cachedCredits = bal;
            getContext().getSharedPreferences("riff", Context.MODE_PRIVATE).edit()
                .putInt("cachedCredits", bal)
                .apply();
        }
        call.resolve();
    }

    @PluginMethod public void stop(PluginCall call) {
        getContext().getSharedPreferences("riff", Context.MODE_PRIVATE).edit().putBoolean("bubbleEnabled", false).apply();
        getContext().stopService(new Intent(getContext(), RiffBubbleService.class));
        call.resolve();
    }

    @PluginMethod public void takeSharedText(PluginCall call) {
        JSObject r = new JSObject();
        r.put("text", sharedText);
        sharedText = null;
        call.resolve(r);
    }
}
