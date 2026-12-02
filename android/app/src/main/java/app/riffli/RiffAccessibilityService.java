package app.riffli;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Rect;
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
        if (pkg.equals(getPackageName()) && e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            AccessibilityNodeInfo active = getRootInActiveWindow();
            if (active != null && active.getPackageName() != null && active.getPackageName().toString().equals(getPackageName())) {
                RiffBubbleService.setChatVisible(this, false);
            }
            return;
        }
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
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null && active.getPackageName() != null
                && CHAT_APPS.contains(active.getPackageName().toString())) return active;
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo r = w.getRoot();
            if (r != null && r.getPackageName() != null
                    && !r.getPackageName().toString().equals(getPackageName())
                    && w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION && w.isActive()) {
                return r;
            }
        }
        return getRootInActiveWindow();
    }

    /** Reads recent visible messages and highlights the last DM message for focused replies. */
    public String readVisibleChat() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || root.getPackageName() == null || !CHAT_APPS.contains(root.getPackageName().toString())) return "";
        AccessibilityNodeInfo composer = findEditable(root);
        if (composer == null) return "";
        Rect screen = new Rect(), box = new Rect();
        root.getBoundsInScreen(screen); composer.getBoundsInScreen(box);
        List<ChatSnapshot.Message> messages = new ArrayList<>();
        collect(root, messages, screen, box.top);
        return ChatSnapshot.format(messages);
    }

    private void collect(AccessibilityNodeInfo n, List<ChatSnapshot.Message> out, Rect screen, int composerTop) {
        if (n == null) return;
        if (n.isPassword() || n.isEditable() || !n.isVisibleToUser()) return;
        CharSequence t = n.getText();
        if (t != null && n.getChildCount() == 0) {
            String s = t.toString().trim();
            Rect bounds = new Rect(); n.getBoundsInScreen(bounds);
            String id = n.getViewIdResourceName();
            String ids = id == null ? "" : id;
            boolean messageNode = ids.toLowerCase(java.util.Locale.ROOT).matches(".*(message|msg|bubble|chat_text).*" );
            Rect bubbleBounds = new Rect(bounds);
            AccessibilityNodeInfo parent = n.getParent();
            for (int depth = 0; parent != null && depth < 6; depth++) {
                String parentId = parent.getViewIdResourceName();
                if (parentId != null) ids += " " + parentId;
                Rect candidate = new Rect(); parent.getBoundsInScreen(candidate);
                if (candidate.width() >= bounds.width() && candidate.width() < screen.width() * .85
                        && candidate.top >= screen.top && candidate.bottom <= composerTop) bubbleBounds.set(candidate);
                parent = parent.getParent();
            }
            messageNode = messageNode || ids.toLowerCase(java.util.Locale.ROOT).matches(".*(message|msg|bubble|incoming|outgoing).*" );
            if (s.length() >= 1 && s.length() < 600 && !isNoise(s) && messageNode
                    && bounds.top > screen.top + Math.round(64 * getResources().getDisplayMetrics().density)
                    && bounds.bottom <= composerTop && !bounds.isEmpty()) {
                boolean rtl = getResources().getConfiguration().getLayoutDirection() == android.view.View.LAYOUT_DIRECTION_RTL;
                String speaker = ChatSnapshot.speaker(ids, bubbleBounds.left, bubbleBounds.right, screen.left, screen.right, rtl);
                boolean duplicate = false;
                for (ChatSnapshot.Message m : out) if (m.top == bounds.top && m.text.equals(s)) duplicate = true;
                if (!duplicate) out.add(new ChatSnapshot.Message(s, speaker, bounds.top, bounds.left));
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out, screen, composerTop);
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
        if (n.isEditable() && !n.isPassword() && n.isVisibleToUser()) {
            String id = String.valueOf(n.getViewIdResourceName()).toLowerCase(java.util.Locale.ROOT);
            String hint = String.valueOf(n.getHintText()).toLowerCase(java.util.Locale.ROOT);
            if (!id.contains("search") && !hint.contains("search")) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo f = findEditable(n.getChild(i)); if (f != null) return f; }
        return null;
    }
}
