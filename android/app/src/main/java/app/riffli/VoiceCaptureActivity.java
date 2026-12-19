package app.riffli;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;

import java.lang.ref.WeakReference;

/** Foreground permission handoff only. No recognizer dialog, invisible recording or audio focus. */
public final class VoiceCaptureActivity extends Activity {
    private static WeakReference<VoiceCaptureActivity> current = new WeakReference<>(null);
    private boolean pending, waiting;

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
        if (getSharedPreferences("riff", 0).getBoolean("voiceConsent3", false) && granted()) {
            pending = true;
            return;
        }
        if (state != null && state.getBoolean("waiting")) {
            waiting = true;
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Set up Assistant")
                .setMessage(
                        "While the floating assistant is active, Riffli uses your microphone in the"
                            + " background to detect “Hey Riff” and local navigation commands on"
                            + " this device. After the wake phrase, longer commands may be sent for"
                            + " transcription. Nearby voices and audio can trigger it.\n\n"
                            + "It pauses in Reply and when locked. It resumes in Assistant on"
                            + " enabled screens, including Home if enabled. Stop voice from the"
                            + " notification or type “stop listening”. You can still type if you"
                            + " decline. Use Share screen separately to attach one still with"
                            + " Android permission.")
                .setPositiveButton(
                        "Allow hands-free",
                        (d, b) -> {
                            if (!granted()) {
                                waiting = true;
                                requestPermissions(
                                        new String[] {Manifest.permission.RECORD_AUDIO}, 31);
                            } else enable();
                        })
                .setNeutralButton("Tap to speak", (d,b) -> {
                    getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", false).apply();
                    RiffBubbleService.askForDictation();
                    finish();
                })
                .setNegativeButton("Use text", (d, b) -> decline())
                .setOnCancelListener(d -> decline())
                .show();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("waiting", waiting);
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onDestroy() {
        if (!isChangingConfigurations()) RiffBubbleService.voicePermissionClosed();
        super.onDestroy();
    }

    private boolean granted() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void decline() {
        getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", false).apply();
        RiffBubbleService.voiceState("Voice off · Type “enable voice” to start");
        finish();
    }

    private void enable() {
        if (!granted()) {
            decline();
            return;
        }
        getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", true).apply();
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
        // There must be an active, visible Activity for this while-in-use permission.
        try {
            startForegroundService(new Intent(this, HandsFreeService.class));
            getWindow().getDecorView().postDelayed(this::finish, 1900);
        } catch (RuntimeException e) {
            RiffBubbleService.voiceState("Android blocked voice startup. Try “enable voice”.");
            finish();
        }
    }
}
