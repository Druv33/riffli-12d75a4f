package app.riffli;

public final class BubbleVisibilityTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Visibility rule failed");
    }

    public static void main(String[] args) {
        check(BubbleVisibility.recover(true,true,false,false,false,2000));
        check(!BubbleVisibility.recover(false,true,false,false,false,2000));
        check(!BubbleVisibility.recover(true,false,false,false,false,2000));
        check(!BubbleVisibility.recover(true,true,true,false,false,2000));
        check(!BubbleVisibility.recover(true,true,false,true,false,2000));
        check(!BubbleVisibility.recover(true,true,false,false,true,2000));
        check(!BubbleVisibility.recover(true,true,false,false,false,500));
        BubbleVisibility v = new BubbleVisibility();
        check(v.shouldScheduleHide());
        check(
                !v
                        .shouldScheduleHide()); // Repeated transient events must not keep moving
                                                // the deadline.
        v.show();
        check(v.shouldScheduleHide()); // A real chat event cancels pending hiding.
        v.hidden();
        check(v.shouldScheduleHide());
        check(
                !BubbleVisibility.shouldHideOwnWindow(
                        false)); // Tapping the overlay is not opening Riffli.
        check(BubbleVisibility.shouldHideOwnWindow(true));
        check(BubbleVisibility.isTransientPackage("com.android.systemui"));
        check(BubbleVisibility.isTransientPackage("com.google.android.inputmethod.latin"));
        check(BubbleVisibility.isTransientPackage("com.samsung.android.honeyboard"));
        check(!BubbleVisibility.isTransientPackage("com.whatsapp"));
        check(!BubbleVisibility.isTransientPackage("com.instagram.android"));
        String g = BubbleVisibility.GOOGLE;
        check(BubbleVisibility.geminiWindow(BubbleVisibility.GEMINI, null, null, null, null));
        check(
                BubbleVisibility.geminiWindow(
                        g,
                        "com.google.android.apps.search.assistant.surfaces.voice.robin.main.MainActivity",
                        "Google",
                        null,
                        null));
        check(BubbleVisibility.geminiWindow(g, "android.view.View", "Google Gemini", null, null));
        check(
                BubbleVisibility.geminiWindow(
                        g, "android.view.View", null, g + ":id/robin_input", ""));
        check(BubbleVisibility.geminiWindow(g, null, "Google", null, "Ask Gemini"));
        check(
                !BubbleVisibility.geminiWindow(
                        g,
                        "com.google.android.SearchActivity",
                        "gemini - Google Search",
                        null,
                        "Search"));
        check(!BubbleVisibility.geminiWindow(g, null, "Google", null, "Search"));
        check(!BubbleVisibility.geminiWindow("unknown", null, "Gemini", null, null));
        check(!BubbleVisibility.permitGoogle(true, true, true, false));
        check(BubbleVisibility.permitGoogle(true, false, false, false));
        check(!BubbleVisibility.permitGoogle(false, false, false, false));
        check(BubbleVisibility.permitGoogle(false, false, true, false));
        check(!BubbleVisibility.permitGoogle(false, false, true, true));
        for (int width : new int[] {88, 93, 110, 118, 131, 167, 283}) {
            int x = BubbleVisibility.alignPill(156, 48, width, 360, 6);
            check(Math.abs(2 * x + width - 360) <= 1);
            check(BubbleVisibility.alignPill(0, 48, width, 360, 6) == 6);
            check(BubbleVisibility.alignPill(312, 48, width, 360, 6) == 354 - width);
        }
        System.out.println("BubbleVisibility tests passed");
    }
}
