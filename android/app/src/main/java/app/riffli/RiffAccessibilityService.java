package app.riffli;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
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

/** Reads visible content only on explicit bubble tap; insertion never sends. */
public class RiffAccessibilityService extends AccessibilityService {
    public static RiffAccessibilityService instance;
    public static String lastPackage = "";
    public static final Set<String> enabledApps = new HashSet<>();
    public static final Set<String> enabledPackages = new HashSet<>();
    public static final Set<String> disabledPackages = new HashSet<>();
    private static final Pattern NOISE_TIME = Pattern.compile("^\\d{1,2}:\\d{2}(\\s?[AaPp][Mm])?$");
    private static final Set<String> CHAT_APPS = new HashSet<>(Arrays.asList(
        "com.whatsapp", "com.whatsapp.w4b", "com.instagram.android", "com.tinder",
        "com.bumble.app", "co.hinge.app", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "com.snapchat.android", "com.facebook.orca", "com.facebook.katana", "com.discord",
        "com.google.android.apps.messaging", "com.linkedin.android", "com.twitter.android",
        "com.Slack", "com.microsoft.teams", "com.google.android.gm"
    ));
    private static final Set<String> ASSISTANT_APPS = new HashSet<>(Arrays.asList(
        "com.android.chrome", "com.openai.chatgpt", "com.google.android.apps.bard",
        "com.anthropic.claude", "com.google.android.apps.photos", "com.google.android.youtube",
        "com.miui.gallery", "com.sec.android.gallery3d", "com.coloros.gallery3d",
        "com.vivo.gallery", "com.oneplus.gallery", "com.android.gallery3d",
        "com.google.android.apps.nbu.files", "com.instagram.barcelona", "com.zhiliaoapp.musically",
        "com.pinterest", "com.google.android.keep", "com.google.android.apps.docs",
        "com.amazon.mShop.android.shopping", "in.amazon.mShop.android.shopping", "com.flipkart.android"
    ));
    private static final Set<String> NOISE_LABELS = new HashSet<>(Arrays.asList(
        "online", "typing...", "typing…", "today", "yesterday", "message", "type a message",
        "active now", "seen", "delivered", "sent", "unread", "audio call", "video call",
        "search", "camera", "gallery", "send", "reply", "forward", "copy"
    ));

    @Override protected void onServiceConnected() {
        instance = this;
        loadSavedPackages();
    }

    @Override public void onDestroy() {
        instance = null;
        RiffBubbleService.setChatVisible(this, false);
        super.onDestroy();
    }

    @Override public void onInterrupt() {}

    public void loadSavedPackages() {
        SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
        Set<String> savedEnabled = pref.getStringSet("enabledPackages", null);
        Set<String> savedDisabled = pref.getStringSet("disabledPackages", null);
        if (savedEnabled != null) {
            enabledPackages.clear();
            enabledPackages.addAll(savedEnabled);
        }
        if (savedDisabled != null) {
            disabledPackages.clear();
            disabledPackages.addAll(savedDisabled);
        }
    }

    private boolean allowed(String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(getPackageName())) return false;
        if (disabledPackages.contains(pkg)) return false;
        return enabledPackages.contains(pkg) || CHAT_APPS.contains(pkg) || ASSISTANT_APPS.contains(pkg) || pkg.contains("gallery");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null) return;
        if (!getSharedPreferences("riff", MODE_PRIVATE).getBoolean("bubbleEnabled", false)) {
            RiffBubbleService.hideNow(this);
            return;
        }

        String pkg = e.getPackageName().toString();
        if (BubbleVisibility.isTransientPackage(pkg)) return;

        if (pkg.equals(getPackageName())) {
            if (BubbleVisibility.shouldHideOwnWindow(MainActivity.foreground)) {
                RiffBubbleService.hideNow(this);
            }
            return;
        }

        // Resolve the real foreground application window even when an IME or overlay is present.
        AccessibilityNodeInfo appRoot = getActiveAppRoot();
        String activePkg = appRoot != null && appRoot.getPackageName() != null
            ? appRoot.getPackageName().toString()
            : pkg;

        if (BubbleVisibility.isTransientPackage(activePkg)) return;

        if (activePkg.equals(getPackageName())) {
            if (BubbleVisibility.shouldHideOwnWindow(MainActivity.foreground)) {
                RiffBubbleService.hideNow(this);
            }
            return;
        }

        boolean supported = allowed(activePkg);
        int eventType = e.getEventType();

        if (supported) {
            lastPackage = activePkg;
            if (!RiffBubbleService.running && Settings.canDrawOverlays(this)) {
                try {
                    Intent i = new Intent(this, RiffBubbleService.class);
                    i.putExtra("visible", true);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                    else startService(i);
                } catch (Exception ignored) {}
            } else {
                RiffBubbleService.setChatVisible(this, true);
            }
            return;
        }

        // Never hide the bubble on typing/scroll/focus/content redraws or while the Riff panel is open.
        if (RiffBubbleService.isPanelOpen()) return;
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;

        // Genuine window switch to a non-enabled app (e.g. Home launcher or a disabled app).
        lastPackage = activePkg;
        RiffBubbleService.setChatVisible(this, false);
    }

    private AccessibilityNodeInfo getActiveAppRoot() {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null && active.getPackageName() != null) {
            String p = active.getPackageName().toString();
            if (allowed(p)) return active;
        }
        // Prefer an active application window that is allowed (handles keyboard/IME focused on top).
        AccessibilityNodeInfo fallbackAllowed = null;
        AccessibilityNodeInfo fallbackApp = null;
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo r = w.getRoot();
            if (r == null || r.getPackageName() == null) continue;
            String p = r.getPackageName().toString();
            if (p.equals(getPackageName()) || BubbleVisibility.isTransientPackage(p)) continue;
            if (allowed(p)) {
                if (w.isActive()) return r;
                if (fallbackAllowed == null) fallbackAllowed = r;
            } else if (w.isActive() && fallbackApp == null) {
                fallbackApp = r;
            }
        }
        if (fallbackAllowed != null) return fallbackAllowed;
        if (fallbackApp != null) return fallbackApp;
        return active;
    }

    public String readVisibleChat() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || root.getPackageName() == null || !allowed(root.getPackageName().toString())) return "";
        String pkg = root.getPackageName().toString();
        boolean generalScreen = ASSISTANT_APPS.contains(pkg) || pkg.contains("gallery") || (enabledPackages.contains(pkg) && !CHAT_APPS.contains(pkg));
        AccessibilityNodeInfo composer = findEditable(root);
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        int composerTop = screen.bottom;
        if (composer != null) {
            Rect box = new Rect();
            composer.getBoundsInScreen(box);
            composerTop = box.top;
        }
        List<ChatSnapshot.Message> messages = new ArrayList<>();
        collect(root, messages, screen, composerTop, generalScreen);
        if (generalScreen || composer == null) {
            if (messages.isEmpty()) return "";
            StringBuilder out = new StringBuilder("VISIBLE_SCREEN_ONLY; user explicitly requested help.\nSCREEN_CONTENT:\n");
            int budget = 3800;
            for (ChatSnapshot.Message m : messages) {
                if (m.text.length() + 1 > budget) break;
                out.append(m.text).append('\n');
                budget -= m.text.length() + 1;
            }
            return out.toString();
        }
        return ChatSnapshot.format(messages);
    }

    private void collect(AccessibilityNodeInfo n, List<ChatSnapshot.Message> out, Rect screen, int composerTop, boolean generalScreen) {
        if (n == null || n.isPassword() || n.isEditable() || !n.isVisibleToUser()) return;
        CharSequence t = n.getText();
        if ((t == null || t.toString().trim().isEmpty()) && generalScreen && n.getContentDescription() != null) t = "[" + n.getContentDescription() + "]";
        if (t != null && (n.getChildCount() == 0 || generalScreen && n.getContentDescription() != null && n.getText() == null)) {
            String text = t.toString().trim();
            Rect bounds = new Rect();
            n.getBoundsInScreen(bounds);
            String id = n.getViewIdResourceName();
            String ids = id == null ? "" : id;
            Rect bubbleBounds = new Rect(bounds);
            AccessibilityNodeInfo parent = n.getParent();
            for (int depth = 0; parent != null && depth < 6; depth++) {
                String parentId = parent.getViewIdResourceName();
                if (parentId != null) ids += " " + parentId;
                Rect candidate = new Rect();
                parent.getBoundsInScreen(candidate);
                if (candidate.width() >= bounds.width() && candidate.width() < screen.width() * .85 && candidate.top >= screen.top && candidate.bottom <= composerTop) bubbleBounds.set(candidate);
                parent = parent.getParent();
            }
            boolean messageNode = generalScreen || ids.toLowerCase(java.util.Locale.ROOT).matches(".*(message|msg|bubble|chat_text|incoming|outgoing).*");
            if (!text.isEmpty() && text.length() < 1200 && !isNoise(text) && messageNode && bounds.top > screen.top + Math.round(48 * getResources().getDisplayMetrics().density) && bounds.bottom <= composerTop && !bounds.isEmpty()) {
                boolean rtl = getResources().getConfiguration().getLayoutDirection() == android.view.View.LAYOUT_DIRECTION_RTL;
                String speaker = generalScreen ? "UNKNOWN" : ChatSnapshot.speaker(ids, bubbleBounds.left, bubbleBounds.right, screen.left, screen.right, rtl);
                boolean duplicate = false;
                for (ChatSnapshot.Message m : out) if (m.top == bounds.top && m.text.equals(text)) duplicate = true;
                if (!duplicate) out.add(new ChatSnapshot.Message(text, speaker, bounds.top, bounds.left));
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) collect(n.getChild(i), out, screen, composerTop, generalScreen);
    }

    /** Explicit user-requested scan: reads visible screen, scrolls the main list forward, repeats. Never taps, deletes or sends. */
    public String scrollAndRead(int pages) {
        StringBuilder all = new StringBuilder();
        Set<String> seen = new HashSet<>();
        for (int p = 0; p < pages; p++) {
            String page = readVisibleChat();
            for (String line : page.split("\n")) if (seen.add(line)) all.append(line).append('\n');
            if (all.length() > 7000 || p == pages - 1) break;
            AccessibilityNodeInfo root = getActiveAppRoot();
            AccessibilityNodeInfo list = findScrollable(root);
            if (list == null || !list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break;
            all.append("--- scrolled page ").append(p + 2).append(" ---\n");
            try { Thread.sleep(650); } catch (InterruptedException ignored) { break; }
        }
        return all.length() > 7600 ? all.substring(0, 7600) : all.toString();
    }

    private AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isScrollable() && n.isVisibleToUser()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findScrollable(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }

    private boolean isNoise(String s) {
        String low = s.toLowerCase();
        return NOISE_LABELS.contains(low) || NOISE_TIME.matcher(s).matches() || low.startsWith("last seen") || low.startsWith("active ");
    }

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
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findEditable(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }
}
