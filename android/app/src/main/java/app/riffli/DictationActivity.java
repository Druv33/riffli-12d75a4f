package app.riffli;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.WindowManager;
import java.util.ArrayList;
import java.util.Locale;

/** A visible, one-utterance Android recognizer. Partial words never trigger commands. */
public final class DictationActivity extends Activity implements RecognitionListener {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private SpeechFocus focus;
    private AlertDialog dialog;
    private boolean completed, retried, recording;
    private int seq;
    private final Runnable timeout = () -> finishWith("", "Mic timed out. Tap Mic to try again.");

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        seq = getIntent().getIntExtra("seq", -1);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (state != null || !RiffBubbleService.dictationActive(seq)) {
            finishWith("", "Voice cancelled.");
            return;
        }
        dialog = new AlertDialog.Builder(this)
                .setTitle("Speak to Riff")
                .setMessage("Android’s speech service will transcribe one command. You can cancel before you finish.")
                .setNegativeButton("Cancel", (d,b) -> finishWith("", "Voice cancelled."))
                .setOnCancelListener(d -> finishWith("", "Voice cancelled."))
                .create();
        dialog.show();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            ui.postDelayed(this::listen, 350);
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 35);
    }

    @Override public void onRequestPermissionsResult(int id, String[] names, int[] results) {
        super.onRequestPermissionsResult(id,names,results);
        if (id != 35) return;
        if (results.length == 0 || results[0] != PackageManager.PERMISSION_GRANTED)
            finishWith("", "Microphone is off. Allow it in app settings or type instead.");
        else ui.postDelayed(this::listen, 300);
    }

    private void listen() {
        if (completed || isFinishing()) return;
        if (!RiffBubbleService.dictationActive(seq) || getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            finishWith("", "Voice paused. Reopen your app.");
            return;
        }
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                finishWith("", "Enable Android speech recognition, use Hey Riff, or type.");
                return;
            }
            if (focus==null) focus=new SpeechFocus(this);
            recording = true;
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(this);
            Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            if (!retried) {
                String preferred = switch(RiffBubbleService.language.toLowerCase(Locale.ROOT)) {
                    case "hindi", "hinglish", "roman hinglish" -> "hi-IN";
                    case "gujarati" -> "gu-IN";
                    case "english" -> "en-IN";
                    case "marathi" -> "mr-IN";
                    case "telugu" -> "te-IN";
                    case "tamil" -> "ta-IN";
                    case "bengali" -> "bn-IN";
                    case "spanish" -> "es-ES";
                    case "french" -> "fr-FR";
                    case "arabic" -> "ar-SA";
                    default -> Locale.getDefault().toLanguageTag();
                };
                request.putExtra(RecognizerIntent.EXTRA_LANGUAGE, preferred);
                if (Build.VERSION.SDK_INT >= 34) {
                    request.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true);
                    request.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED);
                }
            }
            ui.postDelayed(timeout, 22000);
            recognizer.startListening(request);
        } catch (RuntimeException e) {
            finishWith("", "Android speech service unavailable. Try Hey Riff or type.");
        }
    }

    private static String words(Bundle result) {
        ArrayList<String> lines = result == null ? null : result.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return lines == null || lines.isEmpty() || lines.get(0) == null ? "" : lines.get(0).trim();
    }

    private void release() {
        if (focus!=null) { focus.close(); focus=null; }
        ui.removeCallbacksAndMessages(null);
        if (recognizer != null) {
            recognizer.destroy();
            recognizer = null;
        }
        recording = false;
    }
    private void finishWith(String text, String status) {
        if (completed) return;
        completed = true;
        release();
        if (dialog != null) dialog.dismiss();
        RiffBubbleService.finishDictation(seq, text, status);
        finish();
    }

    @Override public void onReadyForSpeech(Bundle params) { if (!completed) dialog.setMessage("Listening…"); }
    @Override public void onPartialResults(Bundle data) {
        String line = words(data);
        if (!line.isEmpty() && !completed) dialog.setMessage(line);
    }
    @Override public void onResults(Bundle data) {
        String line = words(data);
        finishWith(line, "No words heard. Tap Mic to try again.");
    }
    @Override public void onError(int error) {
        if (completed) return;
        if (!retried && (error == 12 || error == 13 || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                || error == SpeechRecognizer.ERROR_CLIENT)) {
            retried = true;
            release();
            ui.postDelayed(this::listen, 450);
            return;
        }
        finishWith("", switch(error) {
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Allow microphone in Android settings or type.";
            case SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Check your connection and tap Mic again.";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH -> "No words heard. Tap Mic and try again.";
            default -> "Speech service unavailable. Try Hey Riff or type.";
        });
    }
    @Override public void onRmsChanged(float rms) {}
    @Override public void onBufferReceived(byte[] bytes) {}
    @Override public void onBeginningOfSpeech() {}
    @Override public void onEndOfSpeech() {}
    @Override public void onEvent(int id, Bundle data) {}
    @Override protected void onStop() {
        if (recording) finishWith("", "Voice paused.");
        super.onStop();
    }
    @Override protected void onDestroy() {
        if (!completed) finishWith("", "Voice cancelled.");
        super.onDestroy();
    }
}
