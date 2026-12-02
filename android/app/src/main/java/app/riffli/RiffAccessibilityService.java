package app.riffli;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Reads visible chat text only on demand (when the user taps the bubble). Never sends anything. */
public class RiffAccessibilityService extends AccessibilityService {
    public static RiffAccessibilityService instance;
    public static String lastPackage = "";
    private static final Pattern NOISE_TIME = Pattern.compile("^\\d{1,2}:\\d{2}(\\s?[AaPp][Mm])?$");
    private static final Set<String> CHAT_APPS = new HashSet<>(Arrays.asList(
        "com.whatsapp", "com.whatsapp.w4b", "com.instagram.android", "com.tinder",
        "com.bumble.app", "co.hinge.app", "org.telegram.messenger", "com.snapchat.android",
        "com.facebook.orca", "com.discord", "com.google.android.apps.messaging",
        "com.linkedin.android", "com.twitter.android", "com.zhiliaoapp.musically"
    ));
    private static final Set<String> NOISE_LABELS = new HashSet<>(Arrays.asList(
        "online", "typing...", "typing…", "today", "yesterday", "message", "type a message",
        "active now", "seen", "delivered", "sent", "unread", "audio call", "video call",
        "search", "camera", "gallery", "send", "reply", "forward", "copy"
    ));

    @Override protected void onServiceConnected() { instance = this; }
    @Override public void onDestroy() {
        instance = null;
        RiffBubbleService.setChatVisible(this, false);
        super.onDestroy();
    }
    @Override public void onInterrupt() {}

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        // Ignore our own overlay/app, system UI, and soft keyboards so typing doesn't flicker the bubble
        if (pkg.equals(getPackageName()) || pkg.equals("com.android.systemui") || pkg.contains("inputmethod") || pkg.contains("keyboard") || pkg.contains("gboard")) {
            return;
        }
        AccessibilityNodeInfo appRoot = getActiveAppRoot();
        String activePkg = (appRoot != null && appRoot.getPackageName() != null)
            ? appRoot.getPackageName().toString()
            : pkg;
        if (activePkg.equals(getPackageName())) return;

        lastPackage = activePkg;
        boolean inChatApp = CHAT_APPS.contains(activePkg);
        boolean inChatScreen = inChatApp && appRoot != null && findEditable(appRoot) != null;

        if (inChatScreen) {
            if (!RiffBubbleService.running && Settings.canDrawOverlays(this)) {
                try {
                    Intent i = new Intent(this, RiffBubbleService.class);
                    i.putExtra("visible", true);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
                } catch (Exception ignored) {}
            } else {
                RiffBubbleService.setChatVisible(this, true);
            }
        } else {
            RiffBubbleService.setChatVisible(this, false);
        }
    }

    private AccessibilityNodeInfo getActiveAppRoot() {
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && r.getPackageName() != null
                    && !r.getPackageName().toString().equals(getPackageName())
                    && w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) {
                return r;
            }
        }
        return getRootInActiveWindow();
    }

    /** Reads recent visible messages and highlights the last DM message for focused replies. */
    public String readVisibleChat() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return "";
        List<String> lines = new ArrayList<>();
        collect(root, lines);
        if (lines.isEmpty()) return "";
        int from = Math.max(0, lines.size() - 6);
        List<String> recent = lines.subList(from, lines.size());
        String lastMsg = recent.get(recent.size() - 1);
        if (recent.size() == 1) return "LAST_MESSAGE: " + lastMsg;
        String context = String.join("\n", recent.subList(0, recent.size() - 1));
        return "RECENT_CONTEXT:\n" + context + "\n\nLAST_MESSAGE: " + lastMsg;
    }

    private void collect(AccessibilityNodeInfo n, List<String> out) {
        if (n == null) return;
        if (n.isPassword() || n.isEditable()) return;
        CharSequence t = n.getText();
        if (t != null) {
            String s = t.toString().trim();
            if (s.length() >= 2 && s.length() < 600 && !isNoise(s)) {
                if (out.isEmpty() || !out.get(out.size() - 1).equals(s)) out.add(s);
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out);
    }

    private boolean isNoise(String s) {
        String low = s.toLowerCase();
        if (NOISE_LABELS.contains(low)) return true;
        if (NOISE_TIME.matcher(s).matches()) return true;
        if (low.startsWith("last seen") || low.startsWith("active ")) return true;
        return false;
    }

    /** Puts the chosen reply into the chat's message box. The user presses Send themselves. */
    public boolean insertIntoMessageBox(String text) {
        AccessibilityNodeInfo root = getActiveAppRoot();
        AccessibilityNodeInfo box = root == null ? null : findEditable(root);
        if (box == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        box.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        return box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isEditable() && !n.isPassword()) return n;
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo f = findEditable(n.getChild(i)); if (f != null) return f; }
        return null;
    }
}
