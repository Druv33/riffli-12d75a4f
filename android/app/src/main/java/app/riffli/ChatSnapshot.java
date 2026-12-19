package app.riffli;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Android-independent visible-message rules, also exercised by the native regression test. */
public final class ChatSnapshot {
    public static final class Message {
        public final String text, speaker;
        public final int top, left;
        public Message(String text, String speaker, int top, int left) {
            this.text = text; this.speaker = speaker; this.top = top; this.left = left;
        }
    }

    public static String speaker(String resourceIds, int left, int right, int screenLeft, int screenRight, boolean rtl) {
        String ids = resourceIds.toLowerCase(java.util.Locale.ROOT);
        if (ids.matches(".*(incoming|received|inbound).*")) return "THEM";
        if (ids.matches(".*(outgoing|sent_message|outbound).*")) return "ME";
        int width = screenRight - screenLeft;
        if (width <= 0 || right - left > width * .85) return "UNKNOWN";
        int startGap = left - screenLeft, endGap = screenRight - right;
        if (Math.abs(startGap - endGap) < width * .12) return "UNKNOWN";
        boolean onLeft = startGap < endGap;
        return onLeft != rtl ? "THEM" : "ME";
    }

    public static String format(List<Message> input) {
        List<Message> messages = new ArrayList<>(input);
        messages.sort(Comparator.comparingInt((Message m) -> m.top).thenComparingInt(m -> m.left));
        if (messages.isEmpty()) return "";
        // An unreadable latest bubble is not permission to reply to an older message.
        if (messages.get(messages.size() - 1).speaker.equals("UNKNOWN")) return "";
        Message target = null;
        for (Message message : messages) if (message.speaker.equals("THEM")) target = message;
        if (target == null) return "";
        StringBuilder result = new StringBuilder("VISIBLE_CHAT_ONLY; side attribution uses app IDs or layout, not certainty.\nRECENT_CONTEXT:\n");
        int from = messages.size(), budget = 0;
        while (from > Math.max(0, messages.size() - 8)) {
            int size = messages.get(from - 1).text.length() + 12;
            if (budget + size > 3200) break;
            budget += size; from--;
        }
        for (int i = from; i < messages.size(); i++) {
            Message message = messages.get(i);
            result.append(message.speaker).append(": ").append(message.text.replace('\n', ' ')).append('\n');
        }
        return result.append("\nLAST_INCOMING_MESSAGE: ").append(target.text.replace('\n', ' ')).toString();
    }

    /** Only a visible message body may seed a copy-only suggestion. No attributed sender. */
    static String note(List<Message> messages) {
        if (messages.isEmpty()) return "";
        Message newest = java.util.Collections.max(messages,
                Comparator.comparingInt((Message m)->m.top).thenComparingInt(m->m.left));
        String text = newest.text.replace('\n',' ').trim();
        if (text.length() < 2 || text.matches("(?iu)^(?:read more|edited|forwarded|message yourself|[0-9: .]+)$")
                || text.matches("(?iu).*(?:\\b(?:otp|password|passcode|verification code|cvv|security code)\\b|LAST_INCOMING_MESSAGE:).*")) return "";
        return text.substring(0, Math.min(2400,text.length()));
    }

    public static int initialX(int screenWidth, int bubbleSize) { return Math.max(0, (screenWidth - bubbleSize) / 2); }
}