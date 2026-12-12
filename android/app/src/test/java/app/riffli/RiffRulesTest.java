package app.riffli;

import java.util.Arrays;

public final class RiffRulesTest {
    private static void eq(Object expected, Object actual) {
        if (!java.util.Objects.equals(expected, actual))
            throw new AssertionError("Expected <" + expected + "> but got <" + actual + ">");
    }

    public static void main(String[] args) {
        PanelState<String> s = new PanelState<>();
        int reply = s.begin("Drafting");
        s.reply.draft = "Short";
        s.mode = "assistant";
        int assistant = s.begin("Reading");
        eq(false, s.complete("reply", reply, "three cards", "insert"));
        eq(null, s.current().result);
        eq(true, s.current().busy);
        eq(true, s.complete("assistant", assistant, "one answer", "answer"));
        s.mode = "reply";
        eq("three cards", s.current().result);
        eq("Short", s.current().draft);
        eq("one answer", s.assistant.result);
        int next = s.begin("Again");
        eq(false, s.complete("reply", reply, "old", "wrong"));
        eq(null, s.reply.result);
        s.close();
        eq(false, s.complete("reply", next, "late", "wrong"));
        eq(null, s.reply.result);
        eq(null, s.assistant.result);
        eq("down", RiffIntent.parse("scroll").value);
        eq("up", RiffIntent.parse("upar scroll karo").value);
        eq("down", RiffIntent.parse("નીચે સ્ક્રોલ કરો").value);
        eq("up", RiffIntent.parse("ऊपर स्क्रॉल करो").value);
        eq("left", RiffIntent.parse("Swipe left").value);
        eq("up", RiffIntent.parse("desliza arriba").value);
        eq("youtube", RiffIntent.parse("YouTube kholo").value);
        eq("Hi there!", RiffIntent.parse("type Hi there!").value);
        eq("auto_scroll", RiffIntent.parse("scroll endless").action);
        eq("5", RiffIntent.parse("auto scroll every 5 seconds").value);
        eq("like", RiffIntent.parse("Like reel").action);
        for (String question :
                new String[] {
                    "How do I scroll down?",
                    "Summarize what's on this screen clearly in short bullet points",
                    "Write an email to Sam",
                    "I like this video",
                    "What does endless scrolling mean?",
                    "Send Hi",
                    "Don't like this reel",
                    "Write a caption like this",
                    "Never open YouTube",
                    "Explain how to auto scroll"
                }) {
            eq(null, RiffIntent.parse(question));
        }
        eq(false, RiffIntent.deep("explain this niche"));
        eq(true, RiffIntent.deep("konsi image delete karu"));
        eq(true, RiffIntent.deep("pura check karo"));
        eq(true, RiffIntent.deep("Analyze this profile/feed and suggest top improvements"));
        eq(false, RiffIntent.chatComposer("search_box", "Message", true, true, true));
        eq(false, RiffIntent.chatComposer("comment_text", "", false, true, true));
        eq(false, RiffIntent.chatComposer("profile_bio", "", false, true, true));
        eq(true, RiffIntent.chatComposer("com.whatsapp:id/entry", "મેસેજ", true, false, true));
        eq(false, RiffIntent.assistantTask("Make it more natural"));
        eq(true, RiffIntent.assistantTask("Explain this screen"));
        eq("😀", RiffIntent.cut("😀😊", 3));
        eq(
                true,
                ChatSnapshot.format(
                                Arrays.asList(
                                        new ChatSnapshot.Message("Are you there?", "THEM", 20, 10),
                                        new ChatSnapshot.Message("Yes", "ME", 50, 200)))
                        .contains("LAST_TURN: ME"));
        eq("Roman Gujarati", TextRules.lang("Auto", "kem cho?"));
        eq(true, TextRules.lang("Auto", "Kal kitne baje milna hai?").contains("Hinglish"));
        eq(3, TextRules.quickReplies("THEM: Kal kitne baje milna hai?", "Auto").length);
        eq(null, TextRules.quickReplies("LAST_TURN: ME\\nLAST_INCOMING_MESSAGE: Hello", "Auto"));
        eq(3, TextRules.quickReplies("Can you share a quote for a website?", "Auto").length);
        String screen =
                "MacBook Pro · From ₹44483.00/mo. with instant cashback and No Cost EMI or MRP"
                    + " ₹281900.00 · Delivery 24 Dec to 26 Dec";
        eq(true, TextRules.highlights(screen).contains("MRP ₹281900.00"));
        eq(true, TextRules.highlights(screen).contains("₹44483.00/mo."));
        eq(true, TextRules.includePrices(screen, "MacBook Pro", "Summary").contains("₹281900.00"));
        eq(false, ChatSnapshot.safeToInsert("VISIBLE_CHAT_ONLY;\nTHEM: Old\nUNKNOWN: latest"));
        eq(false, ChatSnapshot.safeToInsert("VISIBLE_SCREEN_ONLY;\nME: text"));
        eq(true, ChatSnapshot.safeToInsert("VISIBLE_CHAT_ONLY;\nTHEM: new message"));
        System.out.println(
                "Panel isolation, late response, command routing and multilingual tests passed.");
    }
}
