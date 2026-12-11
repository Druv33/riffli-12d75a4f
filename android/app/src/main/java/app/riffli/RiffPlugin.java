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
import android.provider.Settings;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;
import org.json.JSONArray;
import org.json.JSONObject;

@CapacitorPlugin(name = "Riff")
public class RiffPlugin extends Plugin {
    public static String sharedText = null;

    @PluginMethod public void status(PluginCall call) {
        JSObject r = new JSObject();
        r.put("overlay", Settings.canDrawOverlays(getContext()));
        r.put("reader", RiffAccessibilityService.instance != null);
        r.put("running", RiffBubbleService.running);
        android.os.PowerManager pm = (android.os.PowerManager) getContext().getSystemService(Context.POWER_SERVICE);
        r.put("background", pm.isIgnoringBatteryOptimizations(getContext().getPackageName()));
        call.resolve(r);
    }
    @PluginMethod public void openOverlaySettings(PluginCall call) { open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION); call.resolve(); }
    @PluginMethod public void openReaderSettings(PluginCall call) { open(Settings.ACTION_ACCESSIBILITY_SETTINGS); call.resolve(); }
    @PluginMethod public void openAppInfo(PluginCall call) { open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS); call.resolve(); }
    @PluginMethod public void requestBackground(PluginCall call) { open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS); call.resolve(); }
    private void open(String action) {
        Intent i = new Intent(action);
        if (!Settings.ACTION_ACCESSIBILITY_SETTINGS.equals(action)) i.setData(Uri.parse("package:" + getContext().getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); getContext().startActivity(i);
    }
    @PluginMethod public void openBrowser(PluginCall call) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(call.getString("url", "")));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); getContext().startActivity(i); call.resolve();
    }
    @PluginMethod public void requestNotifications(PluginCall call) {
        if (Build.VERSION.SDK_INT >= 33) getActivity().requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9);
        call.resolve();
    }
    @PluginMethod public void notify(PluginCall call) {
        if (Build.VERSION.SDK_INT < 33 || getContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            NotificationManager nm = getContext().getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("riff_account", "Riffli account", NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(getContext(), MainActivity.class); open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(getContext(), 22, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(getContext(), "riff_account") : new Notification.Builder(getContext());
            nm.notify(22, b.setSmallIcon(R.drawable.riff_bubble).setContentTitle(call.getString("title", "Riffli")).setContentText(call.getString("body", "Open Riffli")).setAutoCancel(true).setContentIntent(pi).build());
        }
        call.resolve();
    }
    @PluginMethod public void start(PluginCall call) {
        RiffBubbleService.apiBase = call.getString("apiBase", "");
        RiffBubbleService.tone = call.getString("tone", "Auto");
        RiffBubbleService.language = call.getString("language", "Auto");
        String token = call.getString("accessToken", ""); String userId = call.getString("userId", "");
        RiffBubbleService.accessToken = token; RiffBubbleService.userId = userId;
        getContext().getSharedPreferences("riff", Context.MODE_PRIVATE).edit().putString("accessToken", token).putString("userId", userId).putBoolean("bubbleEnabled", true).apply();
        RiffAccessibilityService.enabledApps.clear(); RiffAccessibilityService.enabledPackages.clear(); RiffAccessibilityService.disabledPackages.clear();
        try {
            JSArray apps = call.getArray("apps", new JSArray());
            for (int i = 0; i < apps.length(); i++) {
                JSONObject app = apps.getJSONObject(i);
                if (app.optBoolean("enabled", true)) {
                    String name = app.optString("app_name"); String pkg = app.optString("package_name");
                    if (!name.isEmpty()) RiffAccessibilityService.enabledApps.add(name);
                    if (!pkg.isEmpty() && !"null".equals(pkg)) RiffAccessibilityService.enabledPackages.add(pkg);
                } else { String pkg = app.optString("package_name"); if (!pkg.isEmpty() && !"null".equals(pkg)) RiffAccessibilityService.disabledPackages.add(pkg); }
            }
        } catch (Exception ignored) {}
        if (Build.VERSION.SDK_INT >= 33 && getContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) getActivity().requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 9);
        Intent i = new Intent(getContext(), RiffBubbleService.class);
        if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(i); else getContext().startService(i);
        call.resolve();
    }
    @PluginMethod public void stop(PluginCall call) { getContext().getSharedPreferences("riff", Context.MODE_PRIVATE).edit().putBoolean("bubbleEnabled", false).apply(); getContext().stopService(new Intent(getContext(), RiffBubbleService.class)); call.resolve(); }
    @PluginMethod public void takeSharedText(PluginCall call) { JSObject r = new JSObject(); r.put("text", sharedText); sharedText = null; call.resolve(r); }
}
