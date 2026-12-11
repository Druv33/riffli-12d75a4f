package app.riffli;

/** Android-independent timing rules: transient chat events never restart the hide deadline. */
public final class BubbleVisibility {
    private boolean pending;
    public boolean shouldScheduleHide() { if (pending) return false; pending = true; return true; }
    public void show() { pending = false; }
    public void hidden() { pending = false; }
    public static boolean shouldHideOwnWindow(boolean appForeground) { return appForeground; }
}
