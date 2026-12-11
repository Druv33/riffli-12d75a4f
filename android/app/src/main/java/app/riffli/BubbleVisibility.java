package app.riffli;

import java.util.Locale;

/** Android-independent timing and package-filtering rules to prevent bubble blinking. */
public final class BubbleVisibility {
    private boolean pending;

    public boolean shouldScheduleHide() {
        if (pending) return false;
        pending = true;
        return true;
    }

    public void show() {
        pending = false;
    }

    public void hidden() {
        pending = false;
    }

    public static boolean shouldHideOwnWindow(boolean appForeground) {
        return appForeground;
    }

    /** Transient system, keyboard, and permission overlays must never hide an active bubble. */
    public static boolean isTransientPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        String low = pkg.toLowerCase(Locale.ROOT);
        return low.equals("com.android.systemui")
            || low.contains("inputmethod")
            || low.contains("keyboard")
            || low.contains("gboard")
            || low.contains("swiftkey")
            || low.contains("honeyboard")
            || low.contains("latinime")
            || low.contains("permissioncontroller");
    }
}
