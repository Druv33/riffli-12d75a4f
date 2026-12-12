package app.riffli;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

@CapacitorPlugin(name = "Riff")
public class RiffPlugin extends Plugin {
    public static String sharedText = null;
    private static volatile RiffPlugin activePlugin = null;

    @Override
    public void load() {
        super.load();
        activePlugin = this;
        getContext().getSharedPreferences("riff", 0).edit().remove("customApiKey").apply();
    }

    @Override
    protected void handleOnDestroy() {
        if (activePlugin == this) activePlugin = null;
        super.handleOnDestroy();
    }

    /**
     * Called by MainActivity on resume or window focus gain (e.g. closing battery dialog) for
     * instant permission refresh.
     */
    public static void notifyAppResumed() {
        RiffPlugin p = activePlugin;
        if (p != null) {
            p.notifyListeners("appResumed", new JSObject());
        }
    }

    @PluginMethod
    public void status(PluginCall call) {
        JSObject r = new JSObject();
        r.put("overlay", Settings.canDrawOverlays(getContext()));
        r.put("reader", RiffAccessibilityService.instance != null);
        r.put("running", RiffBubbleService.running);
        PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        r.put(
                "background",
                pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName()));
        call.resolve(r);
    }

    @PluginMethod
    public void openOverlaySettings(PluginCall call) {
        open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
        call.resolve();
    }

    @PluginMethod
    public void openReaderSettings(PluginCall call) {
        open(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        call.resolve();
    }

    @PluginMethod
    public void openAppInfo(PluginCall call) {
        open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        call.resolve();
    }

    @PluginMethod
    public void showSetupGuide(PluginCall call) {
        String title = call.getString("title", "Riffli Setup Guide");
        String body = call.getString("body", "Turn on the switch, then return to Riffli.");
        RiffBubbleService.showSetupGuideOverlay(getContext(), title, body);
        call.resolve();
    }

    @PluginMethod
    public void hideSetupGuide(PluginCall call) {
        RiffBubbleService.hideSetupGuideOverlay();
        call.resolve();
    }

    @PluginMethod
    public void requestBackground(PluginCall call) {
        PowerManager pm = (PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        if (pm != null && pm.isIgnoringBatteryOptimizations(getContext().getPackageName())) {
            call.resolve();
            return;
        }
        try {
            open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
        } catch (Exception e) {
            try {
                open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            } catch (Exception ignored) {
            }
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

    @PluginMethod
    public void openBrowser(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(call.getString("url", "")));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
        call.resolve();
    }

    @PluginMethod
    public void requestNotifications(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33)
            getActivity()
                    .requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 9);
        call.resolve();
    }

    @PluginMethod
    public void notify(PluginCall call) {
        if (Build.VERSION.SDK_INT < 33
                || getContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED) {
            NotificationManager nm = getContext().getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26)
                nm.createNotificationChannel(
                        new NotificationChannel(
                                "riff_account",
                                "Riffli account",
                                NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(getContext(), MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi =
                    PendingIntent.getActivity(
                            getContext(),
                            22,
                            open,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b =
                    Build.VERSION.SDK_INT >= 26
                            ? new Notification.Builder(getContext(), "riff_account")
                            : new Notification.Builder(getContext());
            nm.notify(
                    22,
                    b.setSmallIcon(R.drawable.riff_bubble)
                            .setContentTitle(call.getString("title", "Riffli"))
                            .setContentText(call.getString("body", "Open Riffli"))
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build());
        }
        call.resolve();
    }

    @PluginMethod
    public void localControls(PluginCall call) {
        String user = call.getString("userId", ""), action = call.getString("action", "");
        if (!user.matches("[a-zA-Z0-9-]{8,64}") || getActivity() == null) {
            call.reject("Sign in to use this tool.");
            return;
        }
        getActivity()
                .runOnUiThread(
                        () -> {
                            try {
                                if ("interests".equals(action))
                                    LocalControls.interests(getActivity(), user);
                                else if ("dating".equals(action))
                                    LocalControls.select(getActivity(), user);
                                else if ("album".equals(action))
                                    getActivity()
                                            .startActivity(
                                                    new Intent(getActivity(), AlbumActivity.class)
                                                            .putExtra("account", user));
                                else {
                                    call.reject("Unknown action");
                                    return;
                                }
                                call.resolve();
                            } catch (RuntimeException e) {
                                call.reject("Could not open this tool.");
                            }
                        });
    }

    @PluginMethod
    public void start(PluginCall call) {
        String base = call.getString("apiBase", "");
        String token = call.getString("accessToken", "");
        String rToken = call.getString("refreshToken", "");
        String sUrl = call.getString("supabaseUrl", "");
        String sKey = call.getString("supabaseKey", "");
        String userId = call.getString("userId", "");
        if (!base.startsWith("https://") || userId.isEmpty() || token.isEmpty()) {
            call.reject("Sign in first");
            return;
        }
        SharedPreferences pref = getContext().getSharedPreferences("riff", 0);
        if (Boolean.TRUE.equals(call.getBoolean("syncOnly", false))
                && !pref.getBoolean("bubbleEnabled", false)) {
            call.resolve();
            return;
        }
        if (!userId.equals(pref.getString("userId", ""))) {
            RiffBubbleService.hideNow(getContext());
            RiffAccessibilityService.dismissedPackage = "";
        }
        if (!pref.getBoolean("bubbleEnabled", false))
            RiffAccessibilityService.dismissedPackage = "";
        String defaultTone = call.getString("tone", "Auto");
        String defaultLanguage = call.getString("language", "Auto");
        JSONObject overrides = new JSONObject();
        JSONObject profiles = call.getObject("profiles", new JSObject());
        RiffAccessibilityService.enabledApps.clear();
        RiffAccessibilityService.enabledPackages.clear();
        RiffAccessibilityService.disabledPackages.clear();
        boolean otherDating = true;
        Set<String> enabledSet = new HashSet<>();
        Set<String> disabledSet = new HashSet<>();
        try {
            JSArray apps = call.getArray("apps", new JSArray());
            for (int i = 0; i < apps.length(); i++) {
                JSONObject app = apps.getJSONObject(i);
                if ("Other dating".equals(app.optString("app_name"))) {
                    otherDating = app.optBoolean("enabled", true);
                    if (profiles.has("Other dating"))
                        overrides.put("@dating", profiles.getJSONObject("Other dating"));
                    overrides.put(
                            "assistant:@dating", !"reply".equals(app.optString("mode", "reply")));
                    continue;
                }
                if (app.optBoolean("enabled", true)) {
                    String name = app.optString("app_name");
                    String pkg = app.optString("package_name");
                    if (profiles.has(name) && !pkg.isEmpty())
                        overrides.put(pkg, profiles.getJSONObject(name));
                    if (!"reply".equals(app.optString("mode", "reply")) && !pkg.isEmpty())
                        overrides.put("assistant:" + pkg, true);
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
        } catch (Exception ignored) {
        }
        synchronized (RiffApi.SESSION) {
            SharedPreferences.Editor ed =
                    pref.edit()
                            .putString("apiBase", base)
                            .putString("tone", defaultTone)
                            .putString("language", defaultLanguage)
                            .putBoolean("otherDating", otherDating)
                            .putString("profiles", overrides.toString())
                            .remove("customApiKey")
                            .putString("userId", userId)
                            .putBoolean("bubbleEnabled", true)
                            .putStringSet("enabledPackages", enabledSet)
                            .putStringSet("disabledPackages", disabledSet);
            if (!userId.equals(pref.getString("userId", ""))
                    || RiffApi.expiry(token) >= RiffApi.expiry(pref.getString("accessToken", ""))) {
                ed.putString("accessToken", token)
                        .putString("refreshToken", rToken)
                        .putString("supabaseKey", sKey)
                        .putString("supabaseUrl", sUrl);
            }
            ed.apply();
        }
        if (RiffAccessibilityService.instance != null)
            RiffAccessibilityService.instance.refreshWindow();
        if (RiffBubbleService.running) {
            call.resolve();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && getContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            getActivity()
                    .requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 9);
        }
        Intent i = new Intent(getContext(), RiffBubbleService.class);
        if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(i);
        else getContext().startService(i);
        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        getContext()
                .getSharedPreferences("riff", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("bubbleEnabled", false)
                .apply();
        getContext().stopService(new Intent(getContext(), RiffBubbleService.class));
        call.resolve();
    }

    @PluginMethod
    public void clearSession(PluginCall call) {
        synchronized (RiffApi.SESSION) {
            getContext()
                    .getSharedPreferences("riff", 0)
                    .edit()
                    .putBoolean("bubbleEnabled", false)
                    .remove("accessToken")
                    .remove("refreshToken")
                    .remove("userId")
                    .remove("profiles")
                    .remove("customApiKey")
                    .remove("supabaseUrl")
                    .remove("supabaseKey")
                    .apply();
        }
        getContext().stopService(new Intent(getContext(), RiffBubbleService.class));
        call.resolve();
    }

    @PluginMethod
    public void takeSharedText(PluginCall call) {
        JSObject r = new JSObject();
        r.put("text", sharedText);
        sharedText = null;
        call.resolve(r);
    }
}
