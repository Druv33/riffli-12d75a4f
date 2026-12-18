package app.riffli;

import android.app.*;
import android.content.*;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;

/** No grant is cached or replayed. Permission is optional and separate from voice. */
public final class ScreenGrantActivity extends Activity {
    private boolean pending;
    private int seq;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        seq = getIntent().getIntExtra("seq", -1);
        if (!RiffBubbleService.framePending(seq)) {
            finish();
            return;
        }
        pending = saved != null && saved.getBoolean("pending");
        if (pending) return;
        new AlertDialog.Builder(this)
                .setTitle("Share one screen with Riff?")
                .setMessage(
                        "Choose the current app in Android’s sharing dialog if available. A full"
                            + " display can include notifications and private details. Close"
                            + " anything sensitive first.\n\n"
                            + "Riffli attaches one still, then stops capture. Check the preview"
                            + " before sending it to Riffli for analysis. No video or device audio"
                            + " is saved.")
                .setPositiveButton(
                        "Choose screen",
                        (d, w) -> {
                            try {
                                pending = true;
                                startActivityForResult(
                                        getSystemService(MediaProjectionManager.class)
                                                .createScreenCaptureIntent(),
                                        7);
                            } catch (RuntimeException failure) {
                                cancel();
                            }
                        })
                .setNegativeButton("Cancel", (d, w) -> cancel())
                .setOnCancelListener(d -> cancel())
                .show();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("pending", pending);
        super.onSaveInstanceState(state);
    }

    private void cancel() {
        RiffBubbleService.frameReady(seq, null, null);
        finish();
    }

    @Override
    protected void onActivityResult(int request, int code, Intent grant) {
        super.onActivityResult(request, code, grant);
        if (request != 7
                || code != RESULT_OK
                || grant == null
                || !RiffBubbleService.framePending(seq)) {
            cancel();
            return;
        }
        try {
            startForegroundService(
                    new Intent(this, FrameService.class)
                            .putExtra("grant", grant)
                            .putExtra("seq", seq));
            finish();
        } catch (RuntimeException failed) {
            cancel();
        }
    }
}
