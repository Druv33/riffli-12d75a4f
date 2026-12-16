package app.riffli;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.regex.Pattern;

final class VoiceRules {
    static final String GRAMMAR =
            "[\"hey riff\",\"hey riffli\",\"hey reef\",\"hey ref\",\"hey rip\",\"hello riff\",\"okay riff\",\"hi riff\",\"open"
                + " instagram\",\"open blinkit\",\"open whatsapp\",\"open chrome\",\"scroll\",\"scroll up\",\"scroll down\",\"next\",\"next reel\",\"previous"
                + " reel\",\"open reels\",\"open youtube\",\"count my reels\",\"stop"
                + " counting\",\"stop listening\",\"play chess for me\",\"play first move\",\"next"
                + " short\",\"go home\",\"go back\",\"stop\",\"pause\",\"resume\",\"play\",\"reply\",\"take screenshot\",\"open shorts\",\"stop"
                + " scrolling\",\"[unk]\"]";
    static final Pattern WAKE = Pattern.compile("^(?:hey|hello|okay|hi) (?:riffli|riff|rip|ref|reef)(?: |$)");

    static int backoff(int failure) {
        return Math.min(8000, 350 << Math.max(0, Math.min(failure, 5)));
    }

    static boolean fast(String words) {
        return words.matches(
                "open (instagram|youtube|reels?|shorts?|blinkit|whatsapp|chrome)|scroll( up| down)?|next( (reel|short))?|previous reel|count"
                        + " my reels|stop counting|stop listening|play chess for me|play first"
                        + " move|go back|go home|stop|pause|resume|play|reply|take screenshot|stop scrolling");
    }

    static String strip(String text) {
        return text.trim()
                .replaceFirst(
                        "(?iu)^(?:hey|hello|okay|hi|हे|हेलो|હે)["
                            + " ,.!-]+(?:riffli|riff|r[iy]f+|reef|rip|ref|रिफ़?्ली|रिफ़?|રીફ)(?:["
                            + " ,.!?:-]+|$)",
                        "")
                .replaceAll("[.!।]+$", "")
                .trim();
    }

    // Vosk word times are relative to the entire recognizer lifetime, even after reset().
    static int cutAtWake(double endSeconds, long previousSamples, int currentBytes) {
        long start = Math.round(endSeconds * 16000) - previousSamples - 2400;
        if (start < -2400 || start > currentBytes / 2) return -1;
        return Math.max(0, (int) start) * 2;
    }

    // RMS over a 100ms mono PCM16 frame. Use the trailing silence only for a woken,
    // unrecognized utterance. Fast commands never wait for the transcription tail.
    static int volume(byte[] frame, int bytes) {
        long power = 0;
        for (int i = 1; i < bytes; i += 2) {
            int sample = (frame[i] << 8) | (frame[i - 1] & 255);
            power += (long) sample * sample;
        }
        return (int) Math.sqrt(power / Math.max(1, bytes / 2));
    }

    static final class Tail {
        private int quiet;
        private final int gate;

        Tail(int floor) {
            int adaptive = floor <= 80 ? floor * 3 : (int) (floor * 1.9f) + 120;
            gate = Math.max(120, Math.min(2400, adaptive));
        }

        boolean more(int rms, int total) {
            quiet = rms > gate ? 0 : quiet + 1;
            return total < 444800 && quiet < 6;
        }
    }

    static byte[] wav(byte[] buf, int start) {
        int n = buf.length - start;
        return ByteBuffer.allocate(44 + n)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x46464952)
                .putInt(36 + n)
                .putInt(0x45564157)
                .putInt(0x20746d66)
                .putInt(16)
                .putShort((short) 1)
                .putShort((short) 1)
                .putInt(16000)
                .putInt(32000)
                .putShort((short) 2)
                .putShort((short) 16)
                .putInt(0x61746164)
                .putInt(n)
                .put(buf, start, n)
                .array();
    }
}
