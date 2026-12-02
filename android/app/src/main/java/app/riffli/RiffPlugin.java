package app.riffli;

import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;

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
    @PluginMethod public void openOverlaySettings(PluginCall call) {
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getContext().getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); getContext().startActivity(i); call.resolve();
    }
    @PluginMethod public void openReaderSettings(PluginCall call) {
        Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i); call.resolve();
    }
    @PluginMethod public void openAppInfo(PluginCall call) {
        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getContext().getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); getContext().startActivity(i); call.resolve();
    }
    @PluginMethod public void requestBackground(PluginCall call) {
        Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getContext().getPackageName()));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); getContext().startActivity(i); call.resolve();
    }
    @PluginMethod public void start(PluginCall call) {
        RiffBubbleService.apiBase = call.getString("apiBase", "");
        RiffBubbleService.tone = call.getString("tone", "Natural");
        RiffBubbleService.language = call.getString("language", "Auto");
        if (Build.VERSION.SDK_INT >= 33) getActivity().requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9);
        Intent i = new Intent(getContext(), RiffBubbleService.class);
        if (Build.VERSION.SDK_INT >= 26) getContext().startForegroundService(i); else getContext().startService(i);
        call.resolve();
    }
    @PluginMethod public void stop(PluginCall call) {
        getContext().stopService(new Intent(getContext(), RiffBubbleService.class)); call.resolve();
    }
    @PluginMethod public void takeSharedText(PluginCall call) {
        JSObject r = new JSObject(); r.put("text", sharedText); sharedText = null; call.resolve(r);
    }
}
