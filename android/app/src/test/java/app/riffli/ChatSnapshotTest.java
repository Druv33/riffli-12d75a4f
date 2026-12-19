package app.riffli;

import java.util.Arrays;

/** Run with javac/java without an emulator; failure exits non-zero. */
public final class ChatSnapshotTest {
    private static void equal(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
    public static void main(String[] args) {
        equal("THEM", ChatSnapshot.speaker("incoming_message", 240, 340, 0, 360, false));
        equal("ME", ChatSnapshot.speaker("outgoing_message", 20, 120, 0, 360, false));
        equal("THEM", ChatSnapshot.speaker("message_text", 16, 200, 0, 360, false));
        equal("ME", ChatSnapshot.speaker("message_text", 160, 344, 0, 360, false));
        equal("THEM", ChatSnapshot.speaker("message_text", 160, 344, 0, 360, true));
        equal("UNKNOWN", ChatSnapshot.speaker("message_text", 20, 340, 0, 360, false));
        String result = ChatSnapshot.format(Arrays.asList(
            new ChatSnapshot.Message("Haan, batao", "ME", 300, 160),
            new ChatSnapshot.Message("Kal kitne baje milna hai?", "THEM", 200, 16)));
        equal(true, result.endsWith("LAST_INCOMING_MESSAGE: Kal kitne baje milna hai?"));
        equal("", ChatSnapshot.format(Arrays.asList(new ChatSnapshot.Message("My message", "ME", 100, 160))));
        equal("", ChatSnapshot.format(Arrays.asList(new ChatSnapshot.Message("Hi", "THEM", 100, 16), new ChatSnapshot.Message("Unknown", "UNKNOWN", 200, 16))));
        equal("Kal milte hai", ChatSnapshot.note(Arrays.asList(new ChatSnapshot.Message("Kal milte hai","ME",100,90))));
        equal("Need a plan", ChatSnapshot.note(Arrays.asList(new ChatSnapshot.Message("Need a plan","UNKNOWN",200,90),new ChatSnapshot.Message("Hi","THEM",100,10))));
        equal("", ChatSnapshot.note(Arrays.asList(new ChatSnapshot.Message("OTP 123456","ME",200,90))));
        equal(157, ChatSnapshot.initialX(360, 46));
        equal(0, ChatSnapshot.initialX(40, 46));
        java.util.List<ChatSnapshot.Message> longChat = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) longChat.add(new ChatSnapshot.Message("a".repeat(599), "THEM", i * 100, 16));
        equal(true, ChatSnapshot.format(longChat).length() <= 4000);
        System.out.println("Native DM direction, latest incoming target, RTL, uncertainty and top-centre tests passed.");
    }
}