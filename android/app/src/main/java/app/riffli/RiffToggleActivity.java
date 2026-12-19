package app.riffli;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.provider.Settings;

/** Both surfaces use one immutable intent. The app's normal permission checks still apply. */
public final class RiffToggleActivity extends Activity {
    static PendingIntent toggle(Context c) {
        return PendingIntent.getActivity(
                c,
                132,
                new Intent(c, RiffToggleActivity.class)
                        .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            finish();
            return;
        }
        SharedPreferences prefs = getSharedPreferences("riff", MODE_PRIVATE);
        try {
            if (RiffBubbleService.running) {
                prefs.edit().putBoolean("bubbleEnabled", false).apply();
                stopService(new Intent(this, RiffBubbleService.class));
            } else if (!getSystemService(KeyguardManager.class).isKeyguardLocked()
                    && !prefs.getString("userId", "").isEmpty()
                    && !prefs.getString("accessToken", "").isEmpty()
                    && Settings.canDrawOverlays(this)
                    && RiffAccessibilityService.instance != null) {
                prefs.edit().putBoolean("bubbleEnabled",true).apply();
                RiffAccessibilityService.dismissedPackage = "";
                startForegroundService(new Intent(this, RiffBubbleService.class));
            } else openSetup();
        } catch (RuntimeException e) {
            openSetup();
        }
        finish();
    }

    private void openSetup() {
        startActivity(
                new Intent(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
    }
}
