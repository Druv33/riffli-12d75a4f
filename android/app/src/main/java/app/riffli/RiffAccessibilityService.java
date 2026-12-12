package app.riffli;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.ColorSpace;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/** Reads visible content on explicit bubble tap/command, captures visual frames, maps interactive UI, and executes user-requested device actions. */
public class RiffAccessibilityService extends AccessibilityService {
    public static volatile RiffAccessibilityService instance;
    public static volatile String lastPackage = "";
    public static volatile String dismissedPackage = "";
    public static final Set<String> enabledApps = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static final Set<String> enabledPackages = java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static final Set<String> disabledPackages = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService captureWorker = java.util.concurrent.Executors.newSingleThreadExecutor();
    private long lastEvent, lastStart;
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

    private static final Map<String, String> APP_ALIASES = new HashMap<>();
    static {
        APP_ALIASES.put("youtube", "com.google.android.youtube");
        APP_ALIASES.put("yt", "com.google.android.youtube");
        APP_ALIASES.put("whatsapp", "com.whatsapp");
        APP_ALIASES.put("wa", "com.whatsapp");
        APP_ALIASES.put("instagram", "com.instagram.android");
        APP_ALIASES.put("insta", "com.instagram.android");
        APP_ALIASES.put("ig", "com.instagram.android");
        APP_ALIASES.put("spotify", "com.spotify.music");
        APP_ALIASES.put("chrome", "com.android.chrome");
        APP_ALIASES.put("browser", "com.android.chrome");
        APP_ALIASES.put("gmail", "com.google.android.gm");
        APP_ALIASES.put("email", "com.google.android.gm");
        APP_ALIASES.put("mail", "com.google.android.gm");
        APP_ALIASES.put("maps", "com.google.android.apps.maps");
        APP_ALIASES.put("google maps", "com.google.android.apps.maps");
        APP_ALIASES.put("photos", "com.google.android.apps.photos");
        APP_ALIASES.put("google photos", "com.google.android.apps.photos");
        APP_ALIASES.put("telegram", "org.telegram.messenger");
        APP_ALIASES.put("snapchat", "com.snapchat.android");
        APP_ALIASES.put("snap", "com.snapchat.android");
        APP_ALIASES.put("facebook", "com.facebook.katana");
        APP_ALIASES.put("fb", "com.facebook.katana");
        APP_ALIASES.put("messenger", "com.facebook.orca");
        APP_ALIASES.put("twitter", "com.twitter.android");
        APP_ALIASES.put("x", "com.twitter.android");
        APP_ALIASES.put("linkedin", "com.linkedin.android");
        APP_ALIASES.put("discord", "com.discord");
        APP_ALIASES.put("chatgpt", "com.openai.chatgpt");
        APP_ALIASES.put("gemini", "com.google.android.apps.bard");
        APP_ALIASES.put("claude", "com.anthropic.claude");
        APP_ALIASES.put("amazon", "in.amazon.mShop.android.shopping");
        APP_ALIASES.put("flipkart", "com.flipkart.android");
        APP_ALIASES.put("pinterest", "com.pinterest");
        APP_ALIASES.put("threads", "com.instagram.barcelona");
        APP_ALIASES.put("tinder", "com.tinder");
        APP_ALIASES.put("bumble", "com.bumble.app");
        APP_ALIASES.put("hinge", "co.hinge.app");
        APP_ALIASES.put("play store", "com.android.vending");
        APP_ALIASES.put("settings", "com.android.settings");
        APP_ALIASES.put("messages", "com.google.android.apps.messaging");
        APP_ALIASES.put("files", "com.google.android.apps.nbu.files");
    }

    public static final class ScreenScanResult {
        public final String text;
        public final List<String> images;
        public final String interactiveElements;
        public ScreenScanResult(String text, List<String> images, String interactiveElements) {
            this.text = text;
            this.images = images;
            this.interactiveElements = interactiveElements;
        }
    }

    @Override protected void onServiceConnected() {
        instance = this;
        loadSavedPackages();
        refreshWindow();
    }

    @Override public void onDestroy() {
        instance = null;
        captureWorker.shutdown();
        main.removeCallbacksAndMessages(null);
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
        if (pkg.contains("gallery") && disabledPackages.contains("com.miui.gallery")) return false;
        if (disabledPackages.contains(pkg)) return false;
        return enabledPackages.contains(pkg) || CHAT_APPS.contains(pkg) || ASSISTANT_APPS.contains(pkg) || pkg.contains("gallery");
    }

    /** True only when user is inside a real messaging/email chat conversation with an editable reply box. */
    public boolean isChatContext() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || root.getPackageName() == null) return false;
        String pkg = root.getPackageName().toString();
        if (!CHAT_APPS.contains(pkg)) return false;
        return findEditable(root) != null;
    }

    // Window events only manage visibility. Do not walk an entire chat tree on every keystroke.
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (BubbleVisibility.isTransientPackage(pkg)) return;
        if (pkg.equals(getPackageName())) {
            if (MainActivity.foreground && RiffBubbleService.running) RiffBubbleService.hideNow(this);
            return;
        }
        if (!getSharedPreferences("riff", MODE_PRIVATE).getBoolean("bubbleEnabled", false)) return;
        boolean window = e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        long now = android.os.SystemClock.uptimeMillis();
        if (!window && pkg.equals(lastPackage) && RiffBubbleService.running && now - lastEvent < 850) return;
        if (!window && now - lastEvent < 120) return;
        lastEvent = now;
        updateWindow(pkg, window);
        if (window) {
            main.removeCallbacks(recheck);
            main.postDelayed(recheck, 180);
        }
    }
    void refreshWindow() { main.postDelayed(recheck,100); }
    private final Runnable recheck = () -> updateWindow("", true);
    private void updateWindow(String hint, boolean window) {
        if (!getSharedPreferences("riff", MODE_PRIVATE).getBoolean("bubbleEnabled", false)) return;
        AccessibilityNodeInfo root = getActiveAppRoot();
        String pkg = root != null && root.getPackageName() != null ? root.getPackageName().toString() : hint;
        if (BubbleVisibility.isTransientPackage(pkg) || pkg.equals(getPackageName())) return;
        boolean changed = !pkg.equals(lastPackage);
        if (!allowed(pkg) && !window) return;
        if (changed) {
            lastPackage = pkg;
            RiffBubbleService.onSourceChanged(pkg);
        }
        if (!allowed(pkg)) { RiffBubbleService.setChatVisible(this, false); return; }
        if (MainActivity.foreground) return;
        if (pkg.equals(dismissedPackage)) return;
        dismissedPackage = "";
        boolean assistant = !CHAT_APPS.contains(pkg);
        if (!RiffBubbleService.running) {
            long now = android.os.SystemClock.uptimeMillis();
            if (now - lastStart < 400 || !Settings.canDrawOverlays(this)) return;
            lastStart = now;
            try {
                Intent i = new Intent(this, RiffBubbleService.class).putExtra("visible",true).putExtra("assistantTheme",assistant);
                startForegroundService(i);
            } catch (RuntimeException ignored) {}
        } else {
            RiffBubbleService.setChatVisible(this,true);
            if (changed && !RiffBubbleService.isPanelOpen()) RiffBubbleService.setAssistantBubbleMode(assistant);
        }
    }

    private AccessibilityNodeInfo getActiveAppRoot() {
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active != null && active.getPackageName() != null) {
            String p = active.getPackageName().toString();
            if (!p.equals(getPackageName()) && !BubbleVisibility.isTransientPackage(p)) return active;
        }
        // The keyboard or our overlay may own focus. Prefer the top application, even
        // when disabled, to avoid reading a different, background conversation.
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo r = w.getRoot();
            if (r == null || r.getPackageName() == null) continue;
            String p = r.getPackageName().toString();
            if (!p.equals(getPackageName()) && !BubbleVisibility.isTransientPackage(p)) return r;
        }
        return null;
    }
    public boolean matching(String pkg) {
        if (!allowed(pkg) || !pkg.equals(lastPackage) || pkg.equals(dismissedPackage) || !getSharedPreferences("riff",0).getBoolean("bubbleEnabled",false)) return false;
        AccessibilityNodeInfo root = getActiveAppRoot();
        return root != null && pkg.contentEquals(String.valueOf(root.getPackageName()));
    }
    public boolean chatCandidate(String pkg) { return CHAT_APPS.contains(pkg); }

    // ==================== DEVICE ACTION ENGINE ====================

    public boolean tapAt(int x, int y) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float cx = Math.max(2f, Math.min(dm.widthPixels - 2f, x));
        float cy = Math.max(2f, Math.min(dm.heightPixels - 2f, y));
        Path p = new Path();
        p.moveTo(cx, cy);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(p, 0, 75);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    public boolean doubleTapAt(int x, int y) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int tx = x > 0 ? x : Math.round(dm.widthPixels * 0.5f);
        int ty = y > 0 ? y : Math.round(dm.heightPixels * 0.48f);
        boolean first = tapAt(tx, ty);
        try { Thread.sleep(85); } catch (InterruptedException ignored) {}
        boolean second = tapAt(tx, ty);
        return first || second;
    }

    /** Vertical fallback when the app exposes no scrollable node. */
    public boolean performVerticalSwipe(boolean scrollDown) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels * 0.5f;
        Rect[] masks = RiffBubbleService.overlayRegions();
        if (masks != null) for (Rect m : masks) if (m.contains((int)x,(int)(dm.heightPixels * (scrollDown ? .74f : .28f)))) x = m.left >= dm.widthPixels - m.right ? Math.max(3,m.left/2) : (m.right + dm.widthPixels)/2f;
        float startY = scrollDown ? dm.heightPixels * 0.74f : dm.heightPixels * 0.28f;
        float endY = scrollDown ? dm.heightPixels * 0.24f : dm.heightPixels * 0.76f;
        Path path = new Path();
        path.moveTo(x, startY);
        path.lineTo(x, endY);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, 270);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    public boolean performHorizontalSwipe(boolean swipeLeft) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float y = dm.heightPixels * 0.5f;
        float startX = swipeLeft ? dm.widthPixels * 0.80f : dm.widthPixels * 0.20f;
        float endX = swipeLeft ? dm.widthPixels * 0.20f : dm.widthPixels * 0.80f;
        Path path = new Path();
        path.moveTo(startX, y);
        path.lineTo(endX, y);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, 260);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    private boolean dispatchGestureSync(GestureDescription gesture) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean ok = new AtomicBoolean(false);
        boolean dispatched = dispatchGesture(gesture, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gd) { ok.set(true); latch.countDown(); }
            @Override public void onCancelled(GestureDescription gd) { latch.countDown(); }
        }, null);
        if (!dispatched) return false;
        try { latch.await(1200, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) {}
        return ok.get();
    }

    public boolean performBack() { return performGlobalAction(GLOBAL_ACTION_BACK); }
    public boolean performHome() { return performGlobalAction(GLOBAL_ACTION_HOME); }
    public boolean performRecents() { return performGlobalAction(GLOBAL_ACTION_RECENTS); }

    /** Finds and clicks any visible node matching text/contentDescription, with coordinate tap fallback. */
    public boolean clickNodeByQuery(String query) {
        if (query == null || query.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return false;
        String q = query.trim().toLowerCase(Locale.ROOT);
        AccessibilityNodeInfo match = findNodeMatching(root, q, true);
        if (match == null && q.equals("comments")) match = findNodeMatching(root,"comment",true);
        if (match == null) return false;
        return clickNodeOrCenter(match);
    }

    private AccessibilityNodeInfo findNodeMatching(AccessibilityNodeInfo n, String q, boolean exact) {
        if (n == null || !n.isVisibleToUser()) return null;
        String txt = n.getText() == null ? "" : n.getText().toString().trim().toLowerCase(Locale.ROOT);
        String desc = n.getContentDescription() == null ? "" : n.getContentDescription().toString().trim().toLowerCase(Locale.ROOT);
        boolean hit = exact
            ? (txt.equals(q) || desc.equals(q))
            : ((!txt.isEmpty() && txt.contains(q)) || (!desc.isEmpty() && desc.contains(q)));
        if (hit) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo found = findNodeMatching(n.getChild(i), q, exact);
            if (found != null) return found;
        }
        return null;
    }

    private boolean clickNodeOrCenter(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo cur = node;
        for (int depth = 0; cur != null && depth < 5; depth++) {
            if (cur.isClickable()) {
                if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                break;
            }
            cur = cur.getParent();
        }
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        if (!r.isEmpty()) {
            return tapAt(r.centerX(), r.centerY());
        }
        return false;
    }

    /** Never tap arbitrary screen coordinates if Like cannot be identified. */
    public boolean likeCurrentMedia() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root != null) {
            AccessibilityNodeInfo likeBtn = findLikeNode(root);
            if (likeBtn != null && clickNodeOrCenter(likeBtn)) {
                return true;
            }
        }
        return false;
    }

    private AccessibilityNodeInfo findLikeNode(AccessibilityNodeInfo n) {
        if (n == null || !n.isVisibleToUser() || n.isSelected() || n.isChecked()) return null;
        String desc = n.getContentDescription() == null ? "" : n.getContentDescription().toString().trim().toLowerCase(Locale.ROOT);
        String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName().toLowerCase(Locale.ROOT);
        boolean looksLike = (desc.equals("like") || desc.startsWith("like ") || desc.contains("like this video") || desc.contains("like video") || id.contains("like_button") || id.contains("row_feed_button_like"))
            && !desc.contains("unlike") && !desc.contains("dislike") && !desc.contains("liked");
        if (looksLike) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findLikeNode(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }

    /** Only fill an empty, non-sensitive input. The user always presses Send. */
    public boolean typeText(String text, boolean ignoredSubmit) {
        if (text == null || text.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || !allowed(String.valueOf(root.getPackageName()))) return false;
        AccessibilityNodeInfo box = findEditable(root);
        if (box == null) box = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (box == null || !box.isEditable() || box.isPassword() || !box.isEnabled() || !box.isVisibleToUser()) return false;
        if (!box.isShowingHintText() && box.getText() != null && box.getText().length() > 0) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args);
    }

    /** Launches any installed app by alias or display name. */
    public boolean openAppByName(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) return false;
        String q = rawName.trim().toLowerCase(Locale.ROOT);
        PackageManager pm = getPackageManager();
        String mappedPkg = APP_ALIASES.get(q);
        if (mappedPkg != null) {
            Intent launch = pm.getLaunchIntentForPackage(mappedPkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                return true;
            }
        }
        // Scan all installed launchable apps
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        for (ResolveInfo ri : apps) {
            String label = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
            if (label.equals(q)) {
                Intent launch = pm.getLaunchIntentForPackage(ri.activityInfo.packageName);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launch);
                    return true;
                }
            }
        }
        return false;
    }

    /** Searches YouTube directly for a song/video query and taps the first playable video result! */
    public boolean playOnYouTube(String query) {
        String cleanQuery = (query == null || query.trim().isEmpty()) ? "trending hit songs" : query.trim();
        try {
            Intent ytSearch = new Intent(Intent.ACTION_SEARCH);
            ytSearch.setPackage("com.google.android.youtube");
            ytSearch.putExtra("query", cleanQuery);
            ytSearch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(ytSearch);
        } catch (Exception e) {
            try {
                Intent webYt = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(cleanQuery)));
                webYt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(webYt);
            } catch (Exception ignored) {
                return false;
            }
        }
        // Wait for YouTube search results to load, then tap the first playable video!
        try { Thread.sleep(2100); } catch (InterruptedException ignored) {}
        DisplayMetrics dm = getResources().getDisplayMetrics();
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root != null && matching("com.google.android.youtube")) {
            AccessibilityNodeInfo videoNode = findFirstYouTubeVideo(root, dm.heightPixels);
            if (videoNode != null && clickNodeOrCenter(videoNode)) {
                return true;
            }
        }
        return false;
    }

    private AccessibilityNodeInfo findFirstYouTubeVideo(AccessibilityNodeInfo n, int screenH) {
        if (n == null || !n.isVisibleToUser()) return null;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        String desc = n.getContentDescription() == null ? "" : n.getContentDescription().toString().toLowerCase(Locale.ROOT);
        if (r.top > Math.round(screenH * 0.14f) && r.bottom < Math.round(screenH * 0.72f) && r.height() > Math.round(screenH * 0.08f)) {
            if (desc.contains("play video") || desc.contains("views") || desc.contains("minutes") || desc.contains("seconds") || desc.contains("go to channel")) {
                return n;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findFirstYouTubeVideo(n.getChild(i), screenH);
            if (f != null) return f;
        }
        return null;
    }

    // ==================== SCREENSHOT & SCREEN READING ====================

    /** Captures a compressed JPEG data URL of the current display on Android 11+ (call off main thread). */
    public String captureScreenshotDataUrl(String pkg) {
        if (!matching(pkg)) return null;
        AccessibilityNodeInfo targetRoot = getActiveAppRoot();
        if (targetRoot == null || !pkg.equals(String.valueOf(targetRoot.getPackageName())) || containsPassword(targetRoot)) return null;
        int targetWindow = targetRoot.getWindowId();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null;
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> out = new AtomicReference<>(null);
        try {
            boolean windowOnly = Build.VERSION.SDK_INT >= 34;
            if (!windowOnly && !singleAppDisplay(pkg)) return null;
            Rect[] masks = windowOnly ? new Rect[0] : RiffBubbleService.overlayRegions();
            if (masks == null) return null;
            TakeScreenshotCallback callback = new TakeScreenshotCallback() {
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
                            soft = wrapped.copy(Bitmap.Config.ARGB_8888, true);
                            if (!windowOnly) {
                                android.graphics.Canvas canvas = new android.graphics.Canvas(soft);
                                android.graphics.Paint paint = new android.graphics.Paint();
                                paint.setColor(android.graphics.Color.DKGRAY);
                                for (Rect mask : masks) canvas.drawRect(mask,paint);
                                float inset = 48 * getResources().getDisplayMetrics().density;
                                canvas.drawRect(0,0,soft.getWidth(),inset,paint);
                                canvas.drawRect(0,soft.getHeight()-inset,soft.getWidth(),soft.getHeight(),paint);
                            }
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
                            for (int quality : new int[]{73,55,38,25}) {
                                baos.reset();
                                if (!target.compress(Bitmap.CompressFormat.JPEG, quality, baos)) return;
                                if (baos.size() <= 330000) break;
                            }
                            if (baos.size() > 330000) return;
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
            };
            if (windowOnly) takeScreenshotOfWindow(targetWindow, captureWorker, callback);
            else takeScreenshot(Display.DEFAULT_DISPLAY, captureWorker, callback);
            latch.await(2200, TimeUnit.MILLISECONDS);
            if (!matching(pkg) || (!windowOnly && !singleAppDisplay(pkg))) return null;
        } catch (Exception ignored) {}
        return out.get();
    }

    private boolean containsPassword(AccessibilityNodeInfo n) {
        if (n == null || !n.isVisibleToUser()) return false;
        if (n.isPassword()) return true;
        for (int k=0;k<n.getChildCount();k++) if (containsPassword(n.getChild(k))) return true;
        return false;
    }
    private boolean singleAppDisplay(String pkg) {
        int count = 0;
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return false;
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || !pkg.equals(String.valueOf(root.getPackageName()))) return false;
            count++;
        }
        return count == 1;
    }

    private AccessibilityNodeInfo scrollTarget(AccessibilityNodeInfo n, int action) {
        if (n == null || !n.isVisibleToUser()) return null;
        if (n.isScrollable() && (n.getActions() & action) != 0) {
            Rect bounds = new Rect();
            n.getBoundsInScreen(bounds);
            if (bounds.height() >= getResources().getDisplayMetrics().heightPixels * .32f && bounds.width() >= getResources().getDisplayMetrics().widthPixels * .55f) return n;
        }
        for (int k=0;k<n.getChildCount();k++) {
            AccessibilityNodeInfo hit = scrollTarget(n.getChild(k),action);
            if (hit != null) return hit;
        }
        return null;
    }
    public boolean scroll(String pkg, String direction) {
        if (!matching(pkg)) return false;
        if ("left".equals(direction) || "right".equals(direction)) return performHorizontalSwipe("left".equals(direction));
        boolean down = !"up".equals(direction);
        int action = down ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;
        AccessibilityNodeInfo target = scrollTarget(getActiveAppRoot(), action);
        if (target != null && target.performAction(action)) return true;
        return matching(pkg) && performVerticalSwipe(down);
    }
    public ScreenScanResult scan(String pkg, boolean deep, boolean visual, java.util.function.BooleanSupplier valid) {
        StringBuilder all = new StringBuilder();
        Set<String> lines = new HashSet<>();
        List<String> images = new ArrayList<>();
        int moved = 0;
        for (int frame=0;frame<(deep ? 4 : 1) && valid.getAsBoolean() && matching(pkg);frame++) {
            String page = readVisibleChat();
            for (String line : page.split("\n")) if (!line.isEmpty() && lines.add(line)) all.append(line).append('\n');
            if ((visual || page.trim().isEmpty()) && valid.getAsBoolean()) {
                String shot = captureScreenshotDataUrl(pkg);
                if (shot != null && images.contains(shot)) break;
                if (shot != null) images.add(shot);
            }
            if (!deep || frame == 3 || !valid.getAsBoolean() || !matching(pkg)) break;
            AccessibilityNodeInfo list = scrollTarget(getActiveAppRoot(), AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
            if (list == null || !list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break;
            moved++;
            try { Thread.sleep(550); } catch (InterruptedException e) { break; }
        }
        while (moved-- > 0 && valid.getAsBoolean() && matching(pkg)) {
            AccessibilityNodeInfo list = scrollTarget(getActiveAppRoot(), AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            if (list == null || !list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) break;
            try { Thread.sleep(290); } catch (InterruptedException e) { break; }
        }
        return new ScreenScanResult(RiffIntent.cut(all.toString(), 8800), images, "");
    }

    public String readVisibleChat() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || root.getPackageName() == null || !allowed(root.getPackageName().toString())) return "";
        String pkg = root.getPackageName().toString();
        boolean generalScreen = ASSISTANT_APPS.contains(pkg) || pkg.contains("gallery") || !CHAT_APPS.contains(pkg);
        AccessibilityNodeInfo composer = generalScreen ? null : findEditable(root);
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
        String formatted = ChatSnapshot.format(messages);
        if (!formatted.isEmpty()) return formatted;
        // Fallback for self-chats, outgoing-last chats, or chats where message IDs lack incoming/outgoing labels.
        if (!messages.isEmpty()) {
            List<ChatSnapshot.Message> sorted = new ArrayList<>(messages);
            sorted.sort(Comparator.comparingInt((ChatSnapshot.Message m) -> m.top).thenComparingInt(m -> m.left));
            StringBuilder fb = new StringBuilder("VISIBLE_CHAT_ONLY;\nRECENT_CONTEXT:\n");
            int start = Math.max(0, sorted.size() - 8);
            for (int i = start; i < sorted.size(); i++) {
                ChatSnapshot.Message m = sorted.get(i);
                fb.append(m.speaker).append(": ").append(m.text.replace('\n', ' ')).append('\n');
            }
            return fb.toString();
        }
        return "";
    }

    private void collect(AccessibilityNodeInfo n, List<ChatSnapshot.Message> out, Rect screen, int composerTop, boolean generalScreen) {
        if (n == null || n.isPassword() || n.isEditable() || !n.isVisibleToUser() || out.size() >= 180) return;
        CharSequence t = n.getText();
        if ((t == null || t.toString().trim().isEmpty()) && generalScreen && n.getContentDescription() != null) t = "[" + n.getContentDescription() + "]";
        if (t != null && (n.getChildCount() == 0 || generalScreen && n.getContentDescription() != null && n.getText() == null)) {
            String text = RiffIntent.cut(t.toString().trim(),1199);
            Rect bounds = new Rect();
            n.getBoundsInScreen(bounds);
            String id = n.getViewIdResourceName();
            String ids = id == null ? "" : id;
            Rect bubbleBounds = new Rect(bounds);
            AccessibilityNodeInfo parent = n.getParent();
            for (int depth = 0; !generalScreen && parent != null && depth < 6; depth++) {
                String parentId = parent.getViewIdResourceName();
                if (parentId != null) ids += " " + parentId;
                Rect candidate = new Rect();
                parent.getBoundsInScreen(candidate);
                if (candidate.width() >= bounds.width() && candidate.width() < screen.width() * .85 && candidate.top >= screen.top && candidate.bottom <= composerTop) bubbleBounds.set(candidate);
                parent = parent.getParent();
            }
            boolean messageNode = generalScreen || ids.toLowerCase(Locale.ROOT).matches(".*(message|msg|bubble|chat_text|incoming|outgoing).*");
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

    private boolean isNoise(String s) {
        String low = s.toLowerCase(Locale.ROOT);
        return NOISE_LABELS.contains(low) || NOISE_TIME.matcher(s).matches() || low.startsWith("last seen") || low.startsWith("active ");
    }

    public boolean insertIntoMessageBox(String text) {
        return typeText(text, false);
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isEditable() && !n.isPassword() && n.isVisibleToUser()) {
            String id = String.valueOf(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
            String hint = String.valueOf(n.getHintText()).toLowerCase(Locale.ROOT);
            String pkg = String.valueOf(n.getPackageName());
            boolean messaging = pkg.startsWith("com.whatsapp") || pkg.equals("org.telegram.messenger") ||
                pkg.equals("org.thoughtcrime.securesms") || pkg.equals("com.google.android.apps.messaging") || pkg.equals("com.facebook.orca");
            Rect bounds = new Rect(); n.getBoundsInScreen(bounds);
            if (RiffIntent.chatComposer(id, hint, messaging, n.isFocused(), bounds.centerY() > getResources().getDisplayMetrics().heightPixels * .44f)) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findEditable(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }

}
