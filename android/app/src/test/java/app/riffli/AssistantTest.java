package app.riffli;

import static app.riffli.Commands.Kind.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Plain JDK test. The same routing, counter and audio framing rules ship in the APK. */
public final class AssistantTest {
    private static int passed;

    static void check(boolean yes, String label) {
        if (!yes) throw new AssertionError(label);
        passed++;
    }

    static void route(String text, Commands.Kind kind) {
        check(Commands.parse(text).kind == kind, text);
    }

    public static void main(String[] args) {
        route("Open Blinkit and search for water bottle", PLAN);
        route("Open Blinkit, search for water bottle and add it to cart", PLAN);
        route(
                "Blinkit kholo aur water bottle search karo usko add to cart karo cash on delivery",
                PLAN);
        route("open Instagram then search for Ronaldo", PLAN);
        route("open YouTube and search for welding animation", PLAN);
        route("take a screenshot", SCREENSHOT);
        route("Where is the search button?", GUIDE);
        route("long press photo album", LONG_PRESS);
        route("drag Project A to Folder B", DRAG);
        route("drag Picture to Delete", ASK);
        route("long press confirm payment", ASK);
        route("tap Send money", ASK);
        route("tap Share", ASK);
        route("tap ऑर्डर भेजें", ASK);
        route("tap મેસેજ મોકલો", ASK);
        for (String x :
                new String[] {
                    "Instagram kholo search karo X aur top post kholo",
                    "Open Instagram, search for coffee then open the first post",
                    "Instagram pe coffee search karo aur first post kholo"
                }) {
            route(x, PLAN);
            TaskPlan t = TaskPlan.parse(x);
            check(
                    t.goal == TaskPlan.Goal.OPEN_POST
                            && (t.query.equals("coffee") || t.query.equals("x")),
                    x + " " + t.query);
        }
        for (String x :
                new String[] {
                    "WhatsApp pe Rahul ka chat khol ke reply draft karo",
                    "Open WhatsApp and search Rahul then draft a reply",
                    "WhatsApp kholo aur Rahul search karo aur reply draft karo"
                }) {
            route(x, PLAN);
            TaskPlan t = TaskPlan.parse(x);
            check(t.goal == TaskPlan.Goal.DRAFT && t.query.equals("rahul"), x + " " + t.query);
        }
        route("WhatsApp pe Rahul ka chat khol ke reply draft karo and send it", ASK);
        route("Open Instagram and search for otp then open the first post", ASK);
        check(
                TaskPlan.successfulLocal("Opened Gemini.")
                        && !TaskPlan.successfulLocal("Couldn’t find it.")
                        && !TaskPlan.successfulLocal("Task paused."),
                "charge only completed actions");
        route("highlight Search", GUIDE);
        route("જેમિની ખોલો", OPEN);
        route("इंस्टाग्राम रील्स खोलो", REELS);
        route("મારી રીલ્સ ગણો", START_COUNT);
        route("જવાબ લખો", REPLY);
        route("રોકો", STOP);
        check(Commands.parse("व्हाट्सऐप खोलो").arg.equals("whatsapp"), "Hindi app name");
        check(
                ScreenContext.forReply(false, "com.whatsapp", "Search • Chats • Status", "", "")
                        .equals("empty"),
                "unverified inbox is not a DM");
        route("how do I open Blinkit and search for water?", ASK);
        TaskPlan a1 =
                TaskPlan.parse(
                        "Open Blinkit and search for water bottle, then add it to cart and pay"
                                + " online");
        check(
                a1 != null
                        && a1.app.equals("blinkit")
                        && a1.query.equals("water bottle")
                        && a1.cart
                        && a1.preference.equals("Online payment"),
                "explicit add & online handoff");
        TaskPlan a2 =
                TaskPlan.parse(
                        "blinkit kholo aur waterbottle search karo usko add to cart karo cash on"
                                + " delivery");
        check(
                a2 != null
                        && a2.query.equals("water bottle")
                        && a2.cart
                        && a2.preference.equals("Cash on delivery"),
                "hinglish selection");
        check(!TaskPlan.parse("open Blinkit and search water bottle").cart, "no inferred cart");
        VoiceRules.Turn turn=new VoiceRules.Turn();
        check(!turn.completed(1000) && !turn.speaking(),"noise spike");
        check(!turn.completed(900) && turn.speaking(),"voice activity");
        for(int i=0;i<5;i++) check(!turn.completed(50),"brief pause");
        check(turn.completed(0),"sentence boundary");
        check(TaskPlan.parse("Blinkit mein milk ko cart mein add karo").query.equals("milk"),"Hindi cart item");
        check(TaskPlan.parse("add bananas to cart on Blinkit").cart,"English cart review");
        check(TaskPlan.parse("Blinkit mein milk ko cart mein add karo then pay")==null,"no payment");
        check(FormRequest.parse("form mein name mein Ravi Shah add karo").value.equals("Ravi Shah"),"name input");
        check(FormRequest.parse("fill email with ravi at example dot com").value.equals("ravi@example.com"),"spoken email");
        check(FormRequest.parse("type 21 Park Road in address").matches("Street address"),"address");
        check(FormRequest.parse("नाम में रिया लिखो").matches("नाम"),"Hindi name");
        check(FormRequest.parse("નામ માં રિયા લખો").matches("નામ"),"Gujarati name");
        check(!FormRequest.parse("fill name with Ravi").matches("Name on card"),"no card fields");
        check(FormRequest.parse("fill password with text")==null,"no passwords");
        check(FormRequest.parse("fill name with Ravi then submit")==null,"no submit");
        check(TaskPlan.parse("open blinkit and pay online") == null, "no checkout");
        check(
                TaskPlan.matchesProduct("water bottle", "Cello Water Bottle 1 L ₹119 ADD"),
                "water match");
        check(
                TaskPlan.matchesProduct("water bottle 1 litre", "Cello Water Bottle 1L ₹119 ADD"),
                "pack quantity");
        check(
                !TaskPlan.matchesProduct(
                        "water bottle 1 litre", "Cello Water Bottle 500ml ₹119 ADD"),
                "wrong pack");
        check(!TaskPlan.matchesProduct("water bottle", "Cello Water Bottle ADD"), "no price");
        check(
                !TaskPlan.matchesProduct("water bottle", "Cello Water Bottle ₹119 Pay now"),
                "no pay");
        check(
                !TaskPlan.matchesProduct("water bottle", "Cello Water Bottle ₹119 out of stock"),
                "stock");
        VoiceRules.Tail tail = new VoiceRules.Tail(30);
        for (int i = 0; i < 5; i++) check(tail.more(10, 30000), "do not clip a short pause");
        check(tail.more(900, 50000), "capture the rest of a search");
        for (int i = 0; i < 5; i++) tail.more(20, 80000);
        check(!tail.more(25, 93000), "stop after silence");
        check(!tail.more(600, 444800), "bounded audio clip");
        check(VoiceRules.volume(new byte[] {0, 1, 0, -1}, 4) == 256, "signed 16 bit level");
        check(VoiceRules.backoff(30) == 8000 && VoiceRules.backoff(0) == 350, "mic recovery");
        String ig = "com.instagram.android";
        check(
                ScreenContext.forReply(false, ig, "Your story\nSuggested for you\nFollow", "", "")
                        .equals("post"),
                "IG main feed");
        check(
                ScreenContext.forReply(false, ig, "Reels\nFriends\nLike\nShare\nFollow", "", "")
                        .equals("post"),
                "IG Reels");
        check(
                ScreenContext.forReply(false, ig, "Direct inbox\nFollow\nReels", "", "")
                        .equals("empty"),
                "no guessed dm");
        check(
                ScreenContext.forReply(
                                false,
                                ig,
                                "Reels and share",
                                "VISIBLE_CHAT_ONLY\nLAST_INCOMING_MESSAGE: Hi",
                                "")
                        .equals("chat"),
                "verified chat wins");
        check(
                ScreenContext.forReply(true, "launcher", "Reels Share", "", "").equals("empty"),
                "home neutral");
        check(
                ScreenContext.forReply(
                                true, "launcher", "Reels Share", "", "write a short birthday wish")
                        .equals("draft"),
                "home draft");
        route("show commands", HELP);
        route("add it to cart", CART_REVIEW);
        route("usko cart me add karo", CART_REVIEW);
        route("ब्लिंकिट खोलो", OPEN);
        route("open blink it", OPEN);
        check(TaskPlan.review("") == null, "no blind add");
        check(TaskPlan.review("water bottle").cart, "explicit review");
        route("tap Search", NAVIGATE);
        route("tap Place order", ASK);
        route("click Send", ASK);
        route("learn shortcut focus = open youtube", SHORTCUT);
        route("run shortcut focus", SHORTCUT);
        route("forget shortcut focus", SHORTCUT);
        check(Shortcuts.permitted("open instagram and search for art"), "search alias");
        check(!Shortcuts.permitted("run shortcut focus"), "no alias recursion");
        check(
                !Shortcuts.permitted("open blinkit and search water bottle and add to cart"),
                "no cart replay");
        check(!Shortcuts.permitted("type my password"), "no secret storage");
        route("set a timer for 5 minutes", TIMER);
        route("5 minute ka timer lagao", TIMER);
        route("directions to station", MAPS);
        check(Commands.parse("set a timer for 5 minutes").arg.equals("300"), "timer seconds");
        route("Play chess for me", FIRST);
        route("play first move", FIRST);
        route("play e2 to e4", MOVE);
        route("e2e4", MOVE);
        route("why is my chess move invalid?", ASK);
        route("play chess opening tutorial", ASK);
        route("play jazz on youtube", VIDEO);
        route("open Instagram", OPEN);
        route("open instagram reels", REELS);
        route("reel kholo", REELS);
        route("next reel", NEXT);
        route("scroll", NEXT);
        route("scroll up", PREV);
        route("नीचे नहीं", ASK);
        route("स्क्रॉल करो", NEXT);
        route("નીચે જાઓ", NEXT);
        route("count my reel", START_COUNT);
        route("count my shorts", START_COUNT);
        route("stop counting", STOP_COUNT);
        route("stop listening", VOICE_OFF);
        route("find mechanical engineer designer latest job best for me", JOBS);
        route("search ronaldo instagram id", SEARCH);
        check(
                Commands.parse("search ronaldo instagram id").arg.equals("ronaldo"),
                "clean Instagram query");
        route("open the link on my screen in incognito", PRIVATE);
        route(
                "WhatsApp pe abhi jo screen pe link hai usko incognito mod tab mai open karo",
                PRIVATE);
        route("What is a private tab link?", ASK);
        check(Commands.uniqueUrl("https://example.org/a?x=B").endsWith("x=B"), "preserve case");
        check(Commands.uniqueUrl("https://a.example https://b.example") == null, "ambiguous");
        check(Commands.uniqueUrl("javascript:alert(1)") == null, "unsafe schema");
        check(Commands.uniqueUrl("https://test@domain.com") == null, "credentials in link");
        route("generate an image of a sunflower", ASK);
        route("draft a caption", ASK);
        check(!Commands.screenNeeded("What is a torque wrench?"), "no unrelated capture");
        check(Commands.screenNeeded("Explain this post"), "explicit screen");
        check(
                VoiceRules.fromGrammar("hey riff open blink it").equals("hey riff open blinkit"),
                "Blinkit name");
        check(VoiceRules.fromGrammar("open watts app").equals("open whatsapp"), "WhatsApp name");
        check(
                VoiceRules.fromGrammar("open linkedin").equals("open linkedin"),
                "LinkedIn independent");
        check(
                !VoiceRules.fast(VoiceRules.fromGrammar("open blink it [unk]")),
                "multi-step needs full transcription");
        check(
                VoiceRules.fromGrammar("scroll to start").equals("scroll top"),
                "scroll up without stop conflict");
        check(VoiceRules.fast("open gemini"), "local Gemini grammar");
        check(VoiceRules.direct("open gemini", false, 0.98), "local navigation");
        check(!VoiceRules.direct("open gemini", true, 0.99), "ignore media");
        check(!VoiceRules.direct("open gemini", false, 0.40), "reject uncertain direct");
        check(!VoiceRules.direct("add to cart", false, 1.0), "require wake for shopping");
        check(
                Shortcuts.parse("learn shortcut focus equals open youtube")
                        .target
                        .equals("open youtube"),
                "spoken equals");
        check(VoiceRules.WAKE.matcher("hey riff scroll").find(), "wake");
        check(!VoiceRules.WAKE.matcher("reel says hey riff").find(), "no partial wake");
        check(
                VoiceRules.fast("open instagram") && !VoiceRules.fast("open instagram [unk]"),
                "allowlisted");
        check(VoiceRules.strip("Hey Riff, open reels.").equals("open reels"), "strip wake");
        check(VoiceRules.cutAtWake(10.5, 160000, 64000) == 11200, "session relative");
        check(VoiceRules.cutAtWake(0, 160000, 64000) == -1, "discard stale timings");
        ByteBuffer w =
                ByteBuffer.wrap(VoiceRules.wav(new byte[32000], 1600))
                        .order(ByteOrder.LITTLE_ENDIAN);
        check(
                w.getInt(24) == 16000 && w.getInt(40) == 30400 && w.capacity() == 30444,
                "16 kHz WAV");
        String a = "Reels\n@travel\nWaves in Goa\n125 Likes\nComment\nShare";
        ReelCounter counter = new ReelCounter();
        check(
                ReelCounter.feed("com.instagram.android", a)
                        && !ReelCounter.feed("com.whatsapp", a),
                "feed");
        counter.start(a);
        check(!counter.update(a.replace("125", "324"), 0, 1100), "no count on likes");
        check(counter.update(a.replace("@travel", "@music"), 1, 2100), "one real change");
        check(!counter.update(a, 1, 2550), "same pager");
        check(counter.update(a, 0, 3200) && counter.total == 3, "reverse swipe counts once");
        check(BoardProbe.locate(688, 1536, (x, y) -> 0x225544) == null, "no phantom board");
        System.out.println("Assistant checks passed: " + passed);
    }
}
