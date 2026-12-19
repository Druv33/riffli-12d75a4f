package app.riffli;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.regex.Pattern;

final class VoiceRules {
    static final String GRAMMAR =
            "[\"hey riff\",\"hey reef\",\"hey ref\",\"hey rip\","
                    + "\"hello riff\",\"okay riff\",\"hi riff\",\"open gemini\","
                    + "\"open instagram\",\"open youtube\",\"open what app\",\"open what's app\","
                    + "\"open watts app\",\"open chrome\",\"open blink it\",\"open bumble\","
                    + "\"open tinder\",\"open hinge\",\"open gmail\",\"open gallery\","
                    + "\"open photos\",\"open notes\",\"open keep\",\"open clock\","
                    + "\"open calendar\",\"open settings\",\"open spotify\",\"open maps\","
                    + "\"open amazon\",\"open flip cart\",\"open reddit\",\"open twitter\","
                    + "\"open linkedin\",\"open telegram\",\"open snap chat\",\"open camera\","
                    + "\"open calculator\",\"open files\",\"open messages\",\"open phone\","
                    + "\"swipe left\",\"left swipe\",\"swipe right\",\"right swipe\","
                    + "\"scroll\",\"scroll up\",\"scroll down\",\"scroll to start\","
                    + "\"scroll bottom\",\"click cancel\",\"tap cancel\",\"tap like\","
                    + "\"tap heart\",\"un mute\",\"mute\",\"next\","
                    + "\"next reel\",\"previous reel\",\"open reels\",\"open shorts\","
                    + "\"count my reels\",\"stop counting\",\"stop listening\",\"stop scrolling\","
                    + "\"next short\",\"go home\",\"go back\",\"stop\","
                    + "\"pause\",\"resume\",\"play\",\"reply\","
                    + "\"take screenshot\",\"add to cart\",\"analyze\",\"analysis\","
                    + "\"summary\",\"summarize\",\"set alarm\",\"set timer\","
                    + "\"make a note\",\"draft email\",\"send email\",\"what is\","
                    + "\"who is\",\"where is\",\"how to\",\"why is\","
                    + "\"explain\",\"tell me\",\"[unk]\"]";
    static final Pattern WAKE =
            Pattern.compile("^(?:hey|hello|okay|hi) (?:riffli|riff|rip|ref|reef)(?: |$)");

    // The packaged English vocabulary has the individual sounds but lacks several app names.
    // Normalize only recognizer output. Keep all unknown words to force full transcription.
    static String fromGrammar(String words) {
        return words.replace("open blink it", "open blinkit")
                .replace("open what's app", "open whatsapp")
                .replace("open what app", "open whatsapp")
                .replace("open watts app", "open whatsapp")
                .replace("open flip cart", "open flipkart")
                .replace("open snap chat", "open snapchat")
                .replace("un mute", "unmute")
                .replace("scroll to start", "scroll top");
    }

    static int backoff(int failure) {
        return Math.min(8000, 350 << Math.max(0, Math.min(failure, 5)));
    }

    static boolean fast(String words) {
        return words.matches(
                "open (gemini|instagram|youtube|reels?|shorts?|blinkit|whatsapp|chrome|bumble|tinder|hinge|gmail|gallery|photos|notes|keep|clock|calendar|settings|spotify|maps|amazon|flipkart|reddit|twitter|linkedin|telegram|snapchat|camera|calculator|files|messages|phone)|swipe"
                    + " (left|right)|(left|right) swipe|scroll( up| down| top| bottom)?|next("
                    + " (reel|short))?|previous reel|click cancel|tap cancel|tap like|tap"
                    + " heart|unmute|mute|count my reels|stop counting|stop listening|stop"
                    + " scrolling|go back|go home|stop|pause|resume|play|reply|take screenshot|add"
                    + " to cart");
    }

    // Never send background speech to transcription without a wake or its short follow-up.
    // Retain clear, local navigation shortcuts when the speaker isn't playing other audio.
    static boolean direct(String words, boolean playing, double confidence) {
        if (playing || words == null || confidence < .84 || !fast(words)) return false;
        return words.startsWith("open ")
                || words.startsWith("scroll")
                || words.equals("go home")
                || words.equals("go back")
                || words.equals("stop listening")
                || words.equals("stop scrolling")
                || words.equals("stop counting")
                || words.equals("previous reel")
                || words.equals("next reel")
                || words.equals("count my reels")
                || words.equals("next short");
    }

    static boolean naturalTrigger(String words) {
        if (words == null || words.isEmpty()) return false;
        if (fast(words)) return true;
        return words.matches(
                "(?i)^(what is|who is|where is|how to|why is|explain|tell me|set alarm|set"
                        + " timer|make a note|draft email|send"
                        + " email|analyze|analysis|summary|summarize|open |close ).*");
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
    // 100 ms frames. Never infer a command from a noise spike or a truncated utterance.
    static final class Turn {
        private int loud, quiet, frames;
        boolean speaking() { return loud >= 2; }
        boolean completed(int rms) {
            frames++;
            if(rms>=380){ loud++; quiet=0; }
            else { quiet++; if(!speaking() && quiet>=2) loud=0; }
            return speaking() && quiet>=6;
        }
        boolean tooLong() { return frames>=140; }
    }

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
