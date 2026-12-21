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
                .putBoolean("voiceSetup4", true)
                .apply();
        RiffBubbleService.voiceState("Voice off");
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
