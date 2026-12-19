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
        if (state!=null) screen=state.getBoolean("screen");
        if (getSharedPreferences("riff", 0).getBoolean("voiceConsent4", false)
                && getSharedPreferences("riff",0).getBoolean("voiceConsent3",false) && granted()) {
            pending = true;
            return;
        }
        if (state != null && state.getBoolean("waiting")) {
            waiting = true;
            return;
        }
        boolean capture = getIntent().getBooleanExtra("canShare",false);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle("Speak to Riff")
                .setMessage("Voice starts a 45-second microphone session in this app. Speak without a wake word. Short speech clips go to Gemini for transcription. Nearby voices may trigger commands. Playback may pause. Stop with the mic or notification."
                        + (capture ? "\n\nVoice + screen requests one screenshot through Android, then listens for one question. The still is shared with Gemini when you finish speaking. Cancel to keep it private." : ""))
                .setPositiveButton("Voice", (d,b)->requestMic(false))
                .setNegativeButton("Use text", (d,b)->decline())
                .setOnCancelListener(d->decline());
        if(capture)dialog.setNeutralButton("Voice + screen", (d,b)->requestMic(true));
        dialog.show();
    }

    private void requestMic(boolean withScreen) {
        screen=withScreen;
        if (!granted()) {
            waiting=true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},31);
        } else enable();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("waiting", waiting);
        out.putBoolean("screen",screen);
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onDestroy() {
        if (!isChangingConfigurations()) RiffBubbleService.voicePermissionClosed(shareAfterGrant,getIntent().getStringExtra("target"),getIntent().getIntExtra("seq",-1));
        super.onDestroy();
    }

    private boolean granted() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void decline() {
        getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", false).putBoolean("voiceSetup4",true).apply();
        RiffBubbleService.voiceState("Voice off · Type “enable voice” to start");
        finish();
    }

    private void enable() {
        if (!granted()) {
            decline();
            return;
        }
        getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", true)
                .putBoolean("voiceConsent4",true).putBoolean("voiceSetup4",true).apply();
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
            if (!RiffBubbleService.voiceSetupValid(getIntent().getStringExtra("target"),getIntent().getIntExtra("seq",-1))) {
                finish(); return;
            }
            if (screen) { shareAfterGrant=true; finish(); return; }
            startForegroundService(new Intent(this, HandsFreeService.class).putExtra("conversation",true));
            getWindow().getDecorView().postDelayed(this::finish, 1900);
        } catch (RuntimeException e) {
            RiffBubbleService.voiceState("Android blocked voice startup. Try “enable voice”.");
            finish();
        }
    }
}
