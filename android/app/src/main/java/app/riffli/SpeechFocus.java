package app.riffli;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;

/** Temporarily duck media for a user-started voice turn without blocking on active playback. */
final class SpeechFocus implements AutoCloseable {
    private final AudioManager audio;
    private final AudioFocusRequest request;
    private volatile boolean granted;
    SpeechFocus(Context host) {
        audio = host.getSystemService(AudioManager.class);
        request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener(change -> granted = change == AudioManager.AUDIOFOCUS_GAIN)
                .build();
        try {
            granted = audio != null && audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (RuntimeException denied) {
            granted = false;
        }
    }
    boolean usable() { return granted; }
    @Override public void close() {
        granted = false;
        try { if (audio != null) audio.abandonAudioFocusRequest(request); } catch (RuntimeException ignored) {}
    }
}
