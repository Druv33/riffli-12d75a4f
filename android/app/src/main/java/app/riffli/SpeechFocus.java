package app.riffli;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;

/** Temporarily yield the speaker to a user-started voice turn. Never edit device volume. */
final class SpeechFocus implements AutoCloseable {
    private final AudioManager audio;
    private final AudioFocusRequest request;
    private volatile boolean granted;
    SpeechFocus(Context host) {
        audio=host.getSystemService(AudioManager.class);
        request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setOnAudioFocusChangeListener(change->granted=change==AudioManager.AUDIOFOCUS_GAIN)
                .build();
        try { granted=audio.requestAudioFocus(request)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED; }
        catch (RuntimeException denied) { granted=false; }
    }
    boolean usable() { return granted && !audio.isMusicActive(); }
    @Override public void close() {
        granted=false;
        try { audio.abandonAudioFocusRequest(request); } catch(RuntimeException ignored) {}
    }
}
