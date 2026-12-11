package app.riffli;

public final class BubbleVisibilityTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Visibility rule failed");
    }

    public static void main(String[] args) {
        BubbleVisibility v = new BubbleVisibility();
        check(v.shouldScheduleHide());
        check(!v.shouldScheduleHide()); // Repeated transient events must not keep moving the deadline.
        v.show();
        check(v.shouldScheduleHide()); // A real chat event cancels pending hiding.
        v.hidden();
        check(v.shouldScheduleHide());
        check(!BubbleVisibility.shouldHideOwnWindow(false)); // Tapping the overlay is not opening Riffli.
        check(BubbleVisibility.shouldHideOwnWindow(true));
        check(BubbleVisibility.isTransientPackage("com.android.systemui"));
        check(BubbleVisibility.isTransientPackage("com.google.android.inputmethod.latin"));
        check(BubbleVisibility.isTransientPackage("com.samsung.android.honeyboard"));
        check(!BubbleVisibility.isTransientPackage("com.whatsapp"));
        check(!BubbleVisibility.isTransientPackage("com.instagram.android"));
        System.out.println("BubbleVisibility tests passed");
    }
}
