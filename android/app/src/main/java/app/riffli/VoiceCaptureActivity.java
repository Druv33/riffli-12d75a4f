package app.riffli;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;
import java.util.ArrayList;

/**
 * Invisible 1px foreground Activity for Android 11-16 compliant microphone capture.
 * Android 14+ blocks background Services from opening the mic; launching this translucent
 * zero-dim Activity keeps the user's screen 100% visible, captures speech cleanly,
 * and hands the spoken command straight back to RiffBubbleService.
 */
public class VoiceCaptureActivity extends Activity {
    public static final String EXTRA_LOCALE = "riffli_voice_locale";
    private static final int REQ_MIC = 201;
    private static final int REQ_SPEECH_FALLBACK = 202;

    private SpeechRecognizer recognizer;
    private AudioManager.OnAudioFocusChangeListener focusListener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String voiceLocale = "en-IN";
    private boolean finished = false;
    private boolean usedActivityFallback = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
        Window w = getWindow();
        if (w != null) {
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = 1;
            lp.height = 1;
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.dimAmount = 0f;
            w.setAttributes(lp);
        }

        String loc = getIntent() != null ? getIntent().getStringExtra(EXTRA_LOCALE) : null;
        if (loc != null && !loc.trim().isEmpty()) {
            voiceLocale = loc.trim();
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        startListening();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_MIC) {
            if (grantResults != null && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startListening();
            } else {
                Toast.makeText(this, "Allow Microphone permission to use voice", Toast.LENGTH_SHORT).show();
                finishSilently();
            }
        }
    }

    private void requestAudioFocus() {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am != null) {
                focusListener = focusChange -> {};
                am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE);
            }
        } catch (Exception ignored) {}
    }

    private void abandonAudioFocus() {
        try {
            if (focusListener != null) {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.abandonAudioFocus(focusListener);
                focusListener = null;
            }
        } catch (Exception ignored) {}
    }

    private Intent buildSpeechIntent() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLocale);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceLocale);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L);
        return intent;
    }

    private void startListening() {
        requestAudioFocus();
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            launchSystemVoiceFallback();
            return;
        }
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    RiffBubbleService.setVoiceListeningVisual(true);
                    Toast.makeText(VoiceCaptureActivity.this, "Listening…", Toast.LENGTH_SHORT).show();
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    RiffBubbleService.setVoiceListeningVisual(false);
                }
                @Override public void onError(int error) {
                    RiffBubbleService.setVoiceListeningVisual(false);
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        Toast.makeText(VoiceCaptureActivity.this, "Didn't catch that — tap bubble & speak again", Toast.LENGTH_SHORT).show();
                        finishSilently();
                    } else if (!usedActivityFallback) {
                        cleanupRecognizer();
                        launchSystemVoiceFallback();
                    } else {
                        Toast.makeText(VoiceCaptureActivity.this, "Voice unavailable — long-press bubble to type", Toast.LENGTH_SHORT).show();
                        finishSilently();
                    }
                }
                @Override public void onResults(Bundle results) {
                    RiffBubbleService.setVoiceListeningVisual(false);
                    ArrayList<String> matches = results != null
                        ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        : null;
                    String spoken = (matches != null && !matches.isEmpty() && matches.get(0) != null)
                        ? matches.get(0).trim()
                        : "";
                    finishAndDeliver(spoken);
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });
            recognizer.startListening(buildSpeechIntent());
            // Safety timeout so invisible activity never lingers >14 seconds
            handler.postDelayed(() -> {
                if (!finished && !usedActivityFallback) {
                    finishSilently();
                }
            }, 14000L);
        } catch (Exception e) {
            launchSystemVoiceFallback();
        }
    }

    private void launchSystemVoiceFallback() {
        if (usedActivityFallback || finished) {
            finishSilently();
            return;
        }
        usedActivityFallback = true;
        try {
            Intent i = buildSpeechIntent();
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Riff Assistant…");
            startActivityForResult(i, REQ_SPEECH_FALLBACK);
        } catch (Exception e) {
            Toast.makeText(this, "Voice recognizer not available on this device", Toast.LENGTH_SHORT).show();
            finishSilently();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SPEECH_FALLBACK) {
            String spoken = "";
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (matches != null && !matches.isEmpty() && matches.get(0) != null) {
                    spoken = matches.get(0).trim();
                }
            }
            finishAndDeliver(spoken);
        }
    }

    private void finishAndDeliver(String spoken) {
        finishSilently();
        if (spoken != null && !spoken.isEmpty()) {
            handler.postDelayed(() -> RiffBubbleService.onVoiceCommandCaptured(spoken), 180L);
        }
    }

    private void cleanupRecognizer() {
        if (recognizer != null) {
            try { recognizer.stopListening(); } catch (Exception ignored) {}
            try { recognizer.destroy(); } catch (Exception ignored) {}
            recognizer = null;
        }
    }

    private void finishSilently() {
        if (finished) return;
        finished = true;
        RiffBubbleService.setVoiceListeningVisual(false);
        cleanupRecognizer();
        abandonAudioFocus();
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    protected void onDestroy() {
        RiffBubbleService.setVoiceListeningVisual(false);
        cleanupRecognizer();
        abandonAudioFocus();
        super.onDestroy();
    }
}
