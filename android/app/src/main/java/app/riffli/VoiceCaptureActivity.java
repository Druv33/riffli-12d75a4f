package app.riffli;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;

import java.lang.ref.WeakReference;

/** Direct one-click foreground permission handoff for Mic + Screen Cast. */
public final class VoiceCaptureActivity extends Activity {
    private static WeakReference<VoiceCaptureActivity> current = new WeakReference<>(null);
    private boolean pending, waiting, screen, shareAfterGrant;

    static void started() {
        VoiceCaptureActivity activity = current.get();
        if (activity != null) activity.finish();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = new WeakReference<>(this);
        if (!RiffBubbleService.running) {
            finish();
            return;
        }
        boolean capture = getIntent().getBooleanExtra("canShare", false);
        screen = state != null ? state.getBoolean("screen", capture) : capture;
        if (state != null && state.getBoolean("waiting")) {
            waiting = true;
            return;
        }
        if (!granted()) {
            waiting = true;
            requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 31);
        } else {
            enable();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("waiting", waiting);
        out.putBoolean("screen", screen);
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onDestroy() {
        if (!isChangingConfigurations())
            RiffBubbleService.voicePermissionClosed(
                    shareAfterGrant,
                    getIntent().getStringExtra("target"),
                    getIntent().getIntExtra("seq", -1));
        super.onDestroy();
    }

    private boolean granted() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void decline() {
        getSharedPreferences("riff", 0)
                .edit()
                .putBoolean("voiceConsent3", false)
                .apply();
        if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            android.widget.Toast.makeText(
                    this,
                    "Enable Microphone permission in App Settings",
                    android.widget.Toast.LENGTH_LONG).show();
            try {
                Intent settings = new Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + getPackageName()));
                settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(settings);
            } catch (RuntimeException ignored) {}
        }
        RiffBubbleService.voiceState("Allow Mic in App Settings");
        finish();
    }

    private void enable() {
        if (!granted()) {
            decline();
            return;
        }
        getSharedPreferences("riff", 0)
                .edit()
                .putBoolean("voiceConsent3", true)
                .putBoolean("voiceConsent4", true)
                .putBoolean("voiceSetup4", true)
                .apply();
        pending = true;
        if (hasWindowFocus()) handoff();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] result) {
        super.onRequestPermissionsResult(code, p, result);
        if (code == 31) {
            waiting = false;
            enable();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && pending) handoff();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pending) handoff();
    }

    private void handoff() {
        pending = false;
        if (!RiffBubbleService.running || !granted()) {
            finish();
            return;
        }
        try {
            if (!RiffBubbleService.voiceSetupValid(
                    getIntent().getStringExtra("target"),
                    getIntent().getIntExtra("seq", -1))) {
                finish();
                return;
            }
            // Start while this activity is foreground. The recorder waits for the
            // optional cast dialog and capture to finish before listening.
            // Set before startForegroundService because onStartCommand may call started() synchronously.
            shareAfterGrant = screen;
            startForegroundService(
                    new Intent(this, HandsFreeService.class).putExtra("conversation", true));
            shareAfterGrant = screen;
            getWindow().getDecorView().postDelayed(this::finish, 900);
        } catch (RuntimeException e) {
            RiffBubbleService.voiceState("Mic blocked by Android");
            finish();
        }
    }
}
