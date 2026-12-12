package app.riffli;

import java.util.*;

public final class AssistantToolsTest {
    private static int checks;

    static void eq(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual))
            throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private static AlbumIndex.Photo photo(String name, String digest, int[] pixels) {
        AlbumIndex.Photo p = new AlbumIndex.Photo(name, name, 1200, 1600, 0, pixels);
        p.sha = digest;
        return p;
    }

    public static void main(String[] args) {
        eq(true, AppRules.looksDating("io.example.unknown", "Clover — dating & friends"));
        eq(true, AppRules.looksDating("example.app", "मेरी डेटिंग"));
        eq(false, AppRules.looksDating("io.update.weather", "Weather"));
        eq(false, AppRules.looksDating("example.chat", "News updates"));
        eq(false, AppRules.eligible("com.example.bank.dating"));
        eq(false, AppRules.eligible("com.android.systemui"));
        eq(true, AppRules.eligible("com.instagram.android"));
        eq(false, AppRules.allowDating(true, true, true, true, true));
        eq(false, AppRules.allowDating(false, false, false, false, true));
        eq(true, AppRules.allowDating(false, false, false, true, true));
        eq(true, AppRules.gallery("com.google.android.apps.photos"));
        eq(true, AppRules.gallery("com.coloros.gallery3d"));
        eq(false, RiffIntent.chatComposer("ig_comment", "Add comment…", true, true, true));
        eq(false, RiffIntent.chatComposer("text", "Write a comment", true, false, true));
        eq(true, RiffIntent.chatComposer("input", "Send a message", false, false, true));
        eq(true, RiffIntent.chatComposer("input", "एक संदेश लिखें", false, false, true));
        eq(true, RiffIntent.chatComposer("input", "મેસેજ લખો", false, false, true));
        eq(true, Tasks.promptFromImage("es pin ka prompt bana ke do"));
        eq(true, Tasks.promptFromImage("આ ફોટોનો પ્રોમ્પ્ટ લખો"));
        eq(false, Tasks.promptFromImage("Review my dating profile photos and rewrite my prompts"));
        eq(false, Tasks.datingTask("Write a Pinterest title and description for this pin image."));
        eq(true, Tasks.datingTask("compare this profile with my interests"));
        eq(true, Tasks.matchRequest("meri pasand ke hisab se swipe batao"));
        eq("duplicates", Tasks.album("meri gallery mein duplicate photos select karo", false));
        eq("best", Tasks.album("album se best image choose karo", false));
        eq("best", Tasks.album("ગેલેરીમાંથી સૌથી સારો ફોટો પસંદ કરો", false));
        eq("", Tasks.album("Profile ki best photo ka prompt bana", true));
        eq("", Tasks.album("Write a caption about an album", true));
        eq("", Tasks.album("Is image ka prompt banao", true));
        eq(true, Tasks.research("Research new smartphones in India"));
        eq(false, Tasks.research("Write an email about research"));
        eq(true, Tasks.shareDraft("WhatsApp pe message likho"));
        eq("whatsapp", RiffIntent.parse("WhatsApp: Hello there!").action);
        eq("Hello there!", RiffIntent.parse("WhatsApp: Hello there!").value);
        eq("Kem cho?", RiffIntent.parse("send Kem cho? on WhatsApp").value);
        eq(null, RiffIntent.parse("What if I send a message on WhatsApp?"));
        eq(null, RiffIntent.parse("Write a post about how to swipe right"));
        eq("batch", RiffIntent.parse("scroll down 3 times").action);
        eq(3, Tasks.steps("scroll down 3 times"));
        eq(40, Tasks.steps("scroll to bottom"));
        eq(null, RiffIntent.parse("scroll down 500 times"));
        eq(true, Tasks.isHorizontal(RiffIntent.parse("swipe right karo")));
        eq("dial", RiffIntent.parse("Dial +91 00000 11111").action);
        eq("gallery", RiffIntent.parse("Gallery kholo").action);
        eq("share_media", RiffIntent.parse("share this reel on WhatsApp").action);
        eq("comment", RiffIntent.parse("comment: Great timing!").action);
        eq("Great timing!", RiffIntent.parse("comment: Great timing!").value);
        eq(true, Tasks.ownReview("Meri profile analysis karo"));
        eq(false, Tasks.ownReview("Can you review this match's profile?"));
        eq(true, RiffIntent.assistantTask("WhatsApp pe Rohan ko hello bhej do"));
        int[] bright = new int[4096],
                dark = new int[4096],
                nearly = new int[4096],
                distinct = new int[4096];
        for (int i = 0; i < bright.length; i++) {
            int gray = ((i / 4 + i / 256) % 2 == 0 ? 90 : 160) + i % 19;
            bright[i] = 0xff000000 | gray * 0x10101;
            nearly[i] = 0xff000000 | (gray + 1) * 0x10101;
            distinct[i] = 0xff66af29;
        }
        AlbumIndex.Photo a = photo("a", "one", bright),
                b = photo("b", "one", bright),
                c = photo("c", "two", nearly);
        AlbumIndex.Photo d = photo("d", "three", dark), e = photo("e", "four", distinct);
        List<AlbumIndex.Photo> all = Arrays.asList(c, b, a, d, e);
        AlbumIndex.rank(all);
        eq(true, a.score > d.score);
        eq("Exact copy", b.relation);
        eq(a, b.keeper);
        eq("Similar", c.relation);
        eq(null, e.keeper);
        eq(Collections.singleton("b"), AlbumIndex.select(all, true, 0));
        eq(Collections.singleton("a"), AlbumIndex.select(all, false, 1));
        eq(3, AlbumIndex.select(all, false, 5).size());
        System.out.println(
                checks
                        + " checks passed for album ranking, exact copies, gestures, dating, app"
                        + " controls, script detection and handoff.");
    }
}
