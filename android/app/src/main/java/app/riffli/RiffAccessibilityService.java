package app.riffli;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/** Reads visible content only on explicit bubble tap/command; insertion never sends. */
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

    public static final class ScreenScanResult {
        public final String text;
        public final List<String> images;
        public ScreenScanResult(String text, List<String> images) {
            this.text = text;
            this.images = images;
        }
    }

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

    /** True only when user is inside a real messaging/chat conversation with an editable reply box. */
    public boolean isChatContext() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || root.getPackageName() == null) return false;
        String pkg = root.getPackageName().toString();
        if (!CHAT_APPS.contains(pkg)) return false;
        return findEditable(root) != null;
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

        if (RiffBubbleService.isPanelOpen()) return;
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;

        lastPackage = activePkg;
        RiffBubbleService.setChatVisible(this, false);
    }

    private AccessibilityNodeInfo getActiveAppRoot() {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null && active.getPackageName() != null) {
            String p = active.getPackageName().toString();
            if (allowed(p)) return active;
        }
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

    /** Captures a compressed JPEG data URL of the current display on Android 11+ (must be called off main thread). */
    public String captureScreenshotDataUrl() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null;
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> out = new AtomicReference<>(null);
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
                @Override public void onSuccess(ScreenshotResult screenshot) {
                    HardwareBuffer hw = null;
                    Bitmap wrapped = null;
                    Bitmap soft = null;
                    Bitmap scaled = null;
                    try {
                        hw = screenshot.getHardwareBuffer();
                        ColorSpace cs = screenshot.getColorSpace();
                        wrapped = Bitmap.wrapHardwareBuffer(hw, cs);
                        if (wrapped != null) {
                            soft = wrapped.copy(Bitmap.Config.ARGB_8888, false);
                            int w = soft.getWidth();
                            int h = soft.getHeight();
                            int maxW = 720;
                            Bitmap target = soft;
                            if (w > maxW && w > 0) {
                                int nh = Math.max(1, Math.round(h * (maxW / (float) w)));
                                scaled = Bitmap.createScaledBitmap(soft, maxW, nh, true);
                                target = scaled;
                            }
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            target.compress(Bitmap.CompressFormat.JPEG, 68, baos);
                            String b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                            out.set("data:image/jpeg;base64," + b64);
                        }
                    } catch (Exception ignored) {
                    } finally {
                        if (scaled != null && scaled != soft) scaled.recycle();
                        if (soft != null) soft.recycle();
                        if (wrapped != null) wrapped.recycle();
                        if (hw != null) hw.close();
                        latch.countDown();
                    }
                }
                @Override public void onFailure(int errorCode) {
                    latch.countDown();
                }
            });
            latch.await(2500, TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {}
        return out.get();
    }

    /** Captures visible text + visual screenshot(s); when shouldScroll is true, scrolls down up to maxPages and scrolls back up. */
    public ScreenScanResult deepScanScreen(boolean shouldScroll, int maxPages) {
        int pages = shouldScroll ? Math.max(1, Math.min(3, maxPages)) : 1;
        StringBuilder allText = new StringBuilder();
        Set<String> seen = new HashSet<>();
        List<String> images = new ArrayList<>();
        int scrolledSteps = 0;

        for (int p = 0; p < pages; p++) {
            String pageText = readVisibleChat();
            if (!pageText.isEmpty()) {
                if (p > 0) allText.append("--- scrolled page ").append(p + 1).append(" ---\n");
                for (String line : pageText.split("\n")) {
                    if (seen.add(line)) allText.append(line).append('\n');
                }
            }
            String shot = captureScreenshotDataUrl();
            if (shot != null) images.add(shot);
            if (p == pages - 1 || allText.length() > 6500) break;
            AccessibilityNodeInfo root = getActiveAppRoot();
            AccessibilityNodeInfo list = findScrollable(root);
            if (list == null || !list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break;
            scrolledSteps++;
            try { Thread.sleep(600); } catch (InterruptedException ignored) { break; }
        }

        // Scroll back up to restore the user's original screen position.
        for (int s = 0; s < scrolledSteps; s++) {
            AccessibilityNodeInfo root = getActiveAppRoot();
            AccessibilityNodeInfo list = findScrollable(root);
            if (list == null || !list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) break;
            try { Thread.sleep(280); } catch (InterruptedException ignored) { break; }
        }

        String text = allText.length() > 7500 ? allText.substring(0, 7500) : allText.toString();
        return new ScreenScanResult(text, images);
    }

    public String readVisibleChat() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || root.getPackageName() == null || !allowed(root.getPackageName().toString())) return "";
        String pkg = root.getPackageName().toString();
        boolean generalScreen = ASSISTANT_APPS.contains(pkg) || pkg.contains("gallery") || !CHAT_APPS.contains(pkg);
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
        collect(root, messages, screen, composerTop, generalScreen || composer == null);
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
