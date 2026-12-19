package app.riffli;

import java.util.Locale;

/** Android-independent timing and package-filtering rules to prevent bubble blinking. */
public final class BubbleVisibility {
    static final String GEMINI = "com.google.android.apps.bard";
    static final String GOOGLE = "com.google.android.googlequicksearchbox";

    // The Play Store app is often just the launcher. Never treat all of Google Search
    // as Gemini. Use only window, activity and control metadata, not conversation text.
    static boolean geminiWindow(
            String pkg, String cls, String title, String resource, String hint) {
        if (GEMINI.equals(pkg)) return true;
        if (!GOOGLE.equals(pkg)) return false;
        String name = safe(cls);
        String id = safe(resource);
        String t = safe(title);
        String h = safe(hint);
        return name.contains(".robin.")
                || name.contains("robinactivity")
                || name.contains(".gemini")
                || name.contains(".bard.")
                || name.contains("geminiactivity")
                || t.equals("gemini")
                || t.equals("google gemini")
                || t.equals("gemini live")
                || t.equals("gemini advanced")
                || id.contains(":id/robin_")
                || id.contains(":id/gemini_")
                || id.contains(":id/bard_")
                || h.equals("ask gemini")
                || h.equals("message gemini")
                || h.equals("gemini से पूछें")
                || h.equals("geminiને પૂછો");
    }

    static boolean permitGoogle(
            boolean geminiWindow, boolean geminiOff, boolean googleSelected, boolean googleOff) {
        return geminiWindow ? !geminiOff : googleSelected && !googleOff;
    }

    private static String safe(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).trim();
    }

    static int alignPill(int start, int size, int measured, int available, int inset) {
        int centered = start + Math.round((size - measured) / 2f);
        return Math.max(inset, Math.min(available - inset - measured, centered));
    }

    // A running foreground service can outlive its WindowManager attachment.
    static boolean recover(boolean enabled, boolean unlocked, boolean own, boolean shown,
                           boolean dismissed, long idleMs) {
        return enabled && unlocked && !own && !shown && !dismissed && idleMs >= 1800;
    }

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
