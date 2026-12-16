package app.riffli;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.view.KeyEvent;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads visible content on explicit bubble tap/command, captures visual frames, maps interactive UI, and executes user-requested device actions. */
public class RiffAccessibilityService extends AccessibilityService {
    public static RiffAccessibilityService instance;
    public static String lastPackage = "";
    public static volatile String dismissedPackage = "";
    public static volatile boolean lastDetectedChatMode = false;
    public static final Set<String> enabledApps = new HashSet<>();
    public static final Set<String> enabledPackages = new HashSet<>();
    public static final Set<String> disabledPackages = new HashSet<>();
    private static final Pattern NOISE_TIME = Pattern.compile("^\\d{1,2}:\\d{2}(\\s?[AaPp][Mm])?$");
    private static final Set<String> CHAT_APPS = new HashSet<>(Arrays.asList(
        "com.whatsapp", "com.whatsapp.w4b", "com.instagram.android", "com.tinder",
        "com.bumble.app", "co.hinge.app", "org.telegram.messenger", "org.thoughtcrime.securesms",
        "com.snapchat.android", "com.facebook.orca", "com.facebook.katana", "com.discord",
        "com.google.android.apps.messaging", "com.linkedin.android", "com.twitter.android",
        "com.Slack", "com.microsoft.teams", "com.google.android.gm",
        "co.yellw.yellowapp", "com.aisle.app", "com.ftw_and_co.happn", "enterprises.dating.boo",
        "com.okcupid.okcupid", "com.dilmil.app", "com.trulymadly.android.app", "com.quackquack",
        "com.badoo.mobile", "com.schmooze.app", "com.grindrapp.android", "com.tantan.app",
        "com.pof.android", "com.match.android.matchmobile", "com.coffeemeetsbagel", "com.pure.app"
    ));
    private static final Set<String> COMMENT_APPS = new HashSet<>(Arrays.asList(
        "com.google.android.youtube", "com.instagram.android", "com.instagram.barcelona",
        "com.zhiliaoapp.musically", "com.reddit.frontpage", "com.facebook.katana", "com.twitter.android"
    ));
    private static final Set<String> ASSISTANT_APPS = new HashSet<>(Arrays.asList(
        "com.android.chrome", "com.openai.chatgpt", "com.google.android.apps.bard",
        "com.anthropic.claude", "com.google.android.apps.photos", "com.google.android.youtube",
        "com.miui.gallery", "com.sec.android.gallery3d", "com.coloros.gallery3d",
        "com.vivo.gallery", "com.oneplus.gallery", "com.android.gallery3d",
        "com.google.android.apps.nbu.files", "com.instagram.barcelona", "com.zhiliaoapp.musically",
        "com.pinterest", "com.google.android.keep", "com.google.android.apps.docs",
        "com.amazon.mShop.android.shopping", "in.amazon.mShop.android.shopping", "com.flipkart.android", "com.spotify.music", "com.reddit.frontpage", "co.yellw.yellowapp",
        "com.lemon.lvoverseas", "com.capcut.android", "com.canva.editor", "com.camerasideas.instashot",
        "com.frontrow.vlog", "com.nexstreaming.app.kinemasterfree", "com.alightcreative.motion",
        "com.picsart.studio", "com.adobe.lrmobile", "com.adobe.premiererush.videoeditor",
        "com.chess", "org.lichess.mobileapp", "com.king.candycrushsaga", "com.ludo.king"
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
        APP_ALIASES.put("yubo", "co.yellw.yellowapp");
        APP_ALIASES.put("aisle", "com.aisle.app");
        APP_ALIASES.put("happn", "com.ftw_and_co.happn");
        APP_ALIASES.put("boo", "enterprises.dating.boo");
        APP_ALIASES.put("okcupid", "com.okcupid.okcupid");
        APP_ALIASES.put("badoo", "com.badoo.mobile");
        APP_ALIASES.put("dil mil", "com.dilmil.app");
        APP_ALIASES.put("trulymadly", "com.trulymadly.android.app");
        APP_ALIASES.put("quackquack", "com.quackquack");
        APP_ALIASES.put("play store", "com.android.vending");
        APP_ALIASES.put("settings", "com.android.settings");
        APP_ALIASES.put("messages", "com.google.android.apps.messaging");
        APP_ALIASES.put("files", "com.google.android.apps.nbu.files");
        APP_ALIASES.put("wp", "com.whatsapp");
        APP_ALIASES.put("watsapp", "com.whatsapp");
        APP_ALIASES.put("myntra", "com.myntra.android");
        APP_ALIASES.put("meesho", "com.meesho.supply");
        APP_ALIASES.put("swiggy", "in.swiggy.android");
        APP_ALIASES.put("zomato", "com.application.zomato");
        APP_ALIASES.put("blinkit", "com.grofers.customerapp");
        APP_ALIASES.put("zepto", "com.zeptoconsumerapp");
        APP_ALIASES.put("paytm", "net.one97.paytm");
        APP_ALIASES.put("gpay", "com.google.android.apps.nbu.paisa.user");
        APP_ALIASES.put("phonepe", "com.phonepe.app");
        APP_ALIASES.put("notes", "com.google.android.keep");
        APP_ALIASES.put("keep", "com.google.android.keep");
        APP_ALIASES.put("calendar", "com.google.android.calendar");
        APP_ALIASES.put("clock", "com.google.android.deskclock");
        APP_ALIASES.put("calculator", "com.google.android.calculator");
        APP_ALIASES.put("calc", "com.google.android.calculator");
        APP_ALIASES.put("capcut", "com.lemon.lvoverseas");
        APP_ALIASES.put("canva", "com.canva.editor");
        APP_ALIASES.put("inshot", "com.camerasideas.instashot");
        APP_ALIASES.put("vn", "com.frontrow.vlog");
        APP_ALIASES.put("vn editor", "com.frontrow.vlog");
        APP_ALIASES.put("kinemaster", "com.nexstreaming.app.kinemasterfree");
        APP_ALIASES.put("alight motion", "com.alightcreative.motion");
        APP_ALIASES.put("picsart", "com.picsart.studio");
        APP_ALIASES.put("lightroom", "com.adobe.lrmobile");
        APP_ALIASES.put("chess", "com.chess");
        APP_ALIASES.put("lichess", "org.lichess.mobileapp");
        APP_ALIASES.put("ludo", "com.ludo.king");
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

    private static volatile long lastReviveAttemptMs = 0L;

    private boolean hasAllRequiredSetup() {
        SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
        if (!pref.getBoolean("bubbleEnabled", false)) return false;
        String token = pref.getString("accessToken", "");
        String uid = pref.getString("userId", "");
        if (token == null || token.isEmpty() || uid == null || uid.isEmpty()) return false;
        if (!android.provider.Settings.canDrawOverlays(this)) return false;
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void reviveBubbleServiceIfNeeded(boolean visible, boolean assistantTheme) {
        if (RiffBubbleService.running) return;
        if (!hasAllRequiredSetup()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastReviveAttemptMs < 8000L) return;
        lastReviveAttemptMs = now;
        try {
            Intent svc = new Intent(this, RiffBubbleService.class);
            svc.putExtra("visible", visible);
            svc.putExtra("assistantTheme", assistantTheme);
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
            else startService(svc);
        } catch (Exception ignored) {}
    }

    @Override protected void onServiceConnected() {
        instance = this;
        loadSavedPackages();
        reviveBubbleServiceIfNeeded(false, false);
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
        Set<String> savedApps = pref.getStringSet("enabledApps", null);
        if (savedApps != null) {
            enabledApps.clear();
            enabledApps.addAll(savedApps);
        }
    }

    private boolean matchesEnabledAppLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            String label = String.valueOf(pm.getApplicationLabel(ai)).trim().toLowerCase(Locale.ROOT);
            for (String name : enabledApps) {
                if (name == null) continue;
                String n = name.trim().toLowerCase(Locale.ROOT);
                if (!n.isEmpty() && (label.equals(n) || label.contains(n) || pkg.toLowerCase(Locale.ROOT).contains(n))) {
                    return true;
                }
            }
            boolean otherDatingOn = enabledApps.isEmpty() || enabledApps.contains("Other dating") || enabledApps.contains("Other dating apps");
            if (otherDatingOn && Build.VERSION.SDK_INT >= 26 && ai.category == ApplicationInfo.CATEGORY_SOCIAL) {
                return true;
            }
            if (otherDatingOn) {
                String combined = (pkg + " " + label).toLowerCase(Locale.ROOT);
                if (combined.contains("dating") || combined.contains("match") || combined.contains("swipe") || combined.contains("yubo") || combined.contains("flirt") || combined.contains("meet")) {
                    return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean allowed(String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(getPackageName())) return false;
        if (disabledPackages.contains(pkg)) return false;
        return enabledPackages.contains(pkg)
            || CHAT_APPS.contains(pkg)
            || ASSISTANT_APPS.contains(pkg)
            || pkg.contains("gallery")
            || matchesEnabledAppLabel(pkg);
    }

    public String getInstalledAppsSummary() {
        try {
            PackageManager pm = getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN, null);
            i.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
            List<String> names = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null) continue;
                String lbl = String.valueOf(ri.loadLabel(pm)).trim();
                if (!lbl.isEmpty() && seen.add(lbl.toLowerCase(Locale.ROOT))) {
                    names.add(lbl);
                    if (names.size() >= 45) break;
                }
            }
            return String.join(", ", names);
        } catch (Exception ignored) {
            return "";
        }
    }

    public boolean dispatchMediaKey(int keyCode) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return false;
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** True only when user is inside a real messaging/email chat conversation with an editable reply box. */

    private static final String[] ADULT_NSFW_MARKERS = new String[]{
        "pornhub", "xvideos", "xnxx", "xhamster", "redtube", "youporn", "spankbang",
        "onlyfans", "chaturbate", "stripchat", "brazzers", "bangbros", "naughtyamerica",
        "cam4", "livejasmin", "myfreecams", "rule34", "hentai", "javhd", "eporner",
        "pornography", "explicit adult", "18+ only", "adult video", "nsfw video",
        "sex video", "xxx video", "nude video", "escort service"
    };

    private static final String[] SENSITIVE_PACKAGES = new String[]{
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp", // BHIM
        "com.sbi.lotusintouch",
        "com.csam.icici.bank.imobile",
        "com.snapwork.hdfc",
        "com.axis.mobile",
        "com.msf.kbank.mobile",
        "com.agilebits.onepassword",
        "com.x8bit.bitwarden",
        "keepass2android.keepass2android",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller"
    };

    private static final String[] SENSITIVE_TEXT_MARKERS = new String[]{
        "enter upi pin", "upi pin", "enter mpin", "enter cvv", "card number",
        "netbanking password", "confirm payment", "pay securely", "verify you are human",
        "i'm not a robot", "recaptcha", "hcaptcha"
    };

    /** Returns "18+" or "sensitive" if Riff Assistant must stay paused on this screen, or null if safe. */
    public String checkRestrictedScreen(String screenText, String pkg) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        for (String sp : SENSITIVE_PACKAGES) {
            if (p.equals(sp)) return "sensitive";
        }
        String t = screenText == null ? "" : screenText.toLowerCase(Locale.ROOT);
        for (String m : ADULT_NSFW_MARKERS) {
            if (p.contains(m) || t.contains(m)) return "18+";
        }
        for (String m : SENSITIVE_TEXT_MARKERS) {
            if (t.contains(m)) return "sensitive";
        }
        return null;
    }

    public boolean isChatContext() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || root.getPackageName() == null) return false;
        String pkg = root.getPackageName().toString();
        if (!CHAT_APPS.contains(pkg)) return false;
        return findEditable(root) != null;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null) return;
        if (!hasAllRequiredSetup()) {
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
            if (!RiffBubbleService.running) {
                reviveBubbleServiceIfNeeded(true, !CHAT_APPS.contains(activePkg));
            }
            if (!activePkg.equals(dismissedPackage)) {
                dismissedPackage = "";
            } else {
                lastPackage = activePkg;
                return;
            }
            lastPackage = activePkg;
            boolean chatMode = (CHAT_APPS.contains(activePkg) || COMMENT_APPS.contains(activePkg) || matchesEnabledAppLabel(activePkg)) && appRoot != null && findEditable(appRoot) != null;
            lastDetectedChatMode = chatMode;
            if (!RiffBubbleService.running && Settings.canDrawOverlays(this)) {
                try {
                    Intent i = new Intent(this, RiffBubbleService.class);
                    i.putExtra("visible", true);
                    i.putExtra("assistantTheme", !chatMode);
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
                    else startService(i);
                } catch (Exception ignored) {}
            } else {
                RiffBubbleService.setChatVisible(this, true);
                if (!RiffBubbleService.isBusyOrOpen()) {
                    RiffBubbleService.setAssistantBubbleMode(!chatMode);
                }
            }
            return;
        }

        if (RiffBubbleService.isBusyOrOpen()) return;
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;

        if (!activePkg.equals(dismissedPackage)) dismissedPackage = "";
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

    /** Long-presses at (x, y) for 650ms (e.g., to enter multi-select mode in Gallery). */
    public boolean longPressAt(int x, int y) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float cx = Math.max(2f, Math.min(dm.widthPixels - 2f, x));
        float cy = Math.max(2f, Math.min(dm.heightPixels - 2f, y));
        Path p = new Path();
        p.moveTo(cx, cy);
        GestureDescription g = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(p, 0, 650))
            .build();
        return dispatchGestureSync(g);
    }

    /** Strictly vertical center-screen swipe (never sideways!). */
    public boolean performVerticalSwipe(boolean scrollDown) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels * 0.5f;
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
        float startX = swipeLeft ? dm.widthPixels * 0.85f : dm.widthPixels * 0.15f;
        float endX = swipeLeft ? dm.widthPixels * 0.10f : dm.widthPixels * 0.90f;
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
        if (match == null) match = findNodeMatching(root, q, false);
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

    /** Smart Like: clicks Like button in UI tree, or double-taps center of video/reel. */
    public boolean likeCurrentMedia() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root != null) {
            AccessibilityNodeInfo likeBtn = findLikeNode(root);
            if (likeBtn != null && clickNodeOrCenter(likeBtn)) {
                return true;
            }
        }
        // Fallback: double-tap center of screen (works on Instagram Reels, TikTok, YouTube Shorts)
        return doubleTapAt(0, 0);
    }

    private AccessibilityNodeInfo findLikeNode(AccessibilityNodeInfo n) {
        if (n == null || !n.isVisibleToUser()) return null;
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

    /** Types text into active chat/search input box; optionally clicks Send/Search/Submit. */
    public boolean typeText(String text, boolean submit) {
        if (text == null) return false;
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return false;
        AccessibilityNodeInfo box = findEditable(root);
        if (box == null) box = findAnyEditable(root);
        if (box == null) {
            // Try clicking a Search or Message prompt first
            if (clickNodeByQuery("message") || clickNodeByQuery("search") || clickNodeByQuery("add a comment")) {
                try { Thread.sleep(320); } catch (InterruptedException ignored) {}
                root = getActiveAppRoot();
                if (root != null) {
                    box = findEditable(root);
                    if (box == null) box = findAnyEditable(root);
                }
            }
        }
        if (box == null) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        box.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        box.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        boolean ok = box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (ok && submit) {
            try { Thread.sleep(220); } catch (InterruptedException ignored) {}
            boolean submitted = false;
            if (Build.VERSION.SDK_INT >= 30) {
                submitted = box.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
            }
            if (!submitted) {
                if (!clickNodeByQuery("search") && !clickNodeByQuery("send")) {
                    clickNodeByQuery("post");
                }
            }
        }
        return ok;
    }

    private AccessibilityNodeInfo findSearchEditable(AccessibilityNodeInfo root) {
        if (root == null) return null;
        List<AccessibilityNodeInfo> edits = new ArrayList<>();
        collectEditableNodes(root, edits);
        AccessibilityNodeInfo topFallback = null;
        int sh = getResources().getDisplayMetrics().heightPixels;
        for (AccessibilityNodeInfo ed : edits) {
            if (ed == null || ed.isPassword() || !ed.isVisibleToUser()) continue;
            String hint = Build.VERSION.SDK_INT >= 26 && ed.getHintText() != null ? ed.getHintText().toString().toLowerCase(Locale.ROOT) : "";
            String desc = ed.getContentDescription() != null ? ed.getContentDescription().toString().toLowerCase(Locale.ROOT) : "";
            String id = ed.getViewIdResourceName() != null ? ed.getViewIdResourceName().toLowerCase(Locale.ROOT) : "";
            String txt = ed.getText() != null ? ed.getText().toString().toLowerCase(Locale.ROOT) : "";
            if (hint.contains("search") || hint.contains("meta ai") || hint.contains("find") || hint.contains("ask")
                || desc.contains("search") || id.contains("search") || id.contains("query") || txt.contains("search")) {
                return ed;
            }
            Rect r = new Rect();
            ed.getBoundsInScreen(r);
            if (topFallback == null && r.top >= 0 && r.top < sh * 0.40f) {
                topFallback = ed;
            }
        }
        return topFallback != null ? topFallback : findAnyEditable(root);
    }

    /** Universal fast on-device in-app search (works on Instagram Meta AI bar, Pinterest, Amazon, Flipkart, Play Store, Settings, etc.). */
    public boolean searchInCurrentApp(String query) {
        if (query == null || query.trim().isEmpty()) return false;
        String clean = query.trim();
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return false;
        AccessibilityNodeInfo box = findSearchEditable(root);
        if (box == null) {
            boolean opened = clickNodeByQuery("search with meta ai")
                || clickNodeByQuery("search for ideas")
                || clickNodeByQuery("search pinterest")
                || clickNodeByQuery("search")
                || clickNodeByQuery("find");
            if (!opened) {
                // Tap standard top search pill coordinate as smart fallback
                DisplayMetrics dm = getResources().getDisplayMetrics();
                tapAt(Math.round(dm.widthPixels * 0.50f), Math.round(dm.heightPixels * 0.085f));
                opened = true;
            }
            if (opened) {
                try { Thread.sleep(420); } catch (InterruptedException ignored) {}
                root = getActiveAppRoot();
                if (root != null) {
                    box = findSearchEditable(root);
                    if (box == null && (clickNodeByQuery("search with meta ai") || clickNodeByQuery("search for ideas") || clickNodeByQuery("search"))) {
                        try { Thread.sleep(380); } catch (InterruptedException ignored) {}
                        root = getActiveAppRoot();
                        if (root != null) box = findSearchEditable(root);
                    }
                }
            }
        }
        if (box == null) return false;
        box.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        box.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        try { Thread.sleep(160); } catch (InterruptedException ignored) {}
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, clean);
        boolean ok = box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (!ok) {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("RiffSearch", clean));
                    ok = box.performAction(AccessibilityNodeInfo.ACTION_PASTE);
                }
            } catch (Exception ignored) {}
        }
        if (ok) {
            try { Thread.sleep(240); } catch (InterruptedException ignored) {}
            boolean sentEnter = false;
            if (Build.VERSION.SDK_INT >= 30) {
                sentEnter = box.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
            }
            if (!sentEnter) {
                if (!clickNodeByQuery(clean)) {
                    clickNodeByQuery("search");
                }
            }
        }
        return ok;
    }

    /** Smooth drag gesture from (x1, y1) to (x2, y2) for Chess pieces, board/puzzle games, and sliders. */
    public boolean dragFromTo(int x1, int y1, int x2, int y2, long durationMs) {
        if (Build.VERSION.SDK_INT < 24) return false;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float sx = Math.max(10f, Math.min(dm.widthPixels - 10f, x1));
        float sy = Math.max(10f, Math.min(dm.heightPixels - 10f, y1));
        float ex = Math.max(10f, Math.min(dm.widthPixels - 10f, x2));
        float ey = Math.max(10f, Math.min(dm.heightPixels - 10f, y2));
        Path path = new Path();
        path.moveTo(sx, sy);
        path.lineTo(ex, ey);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, Math.max(180L, Math.min(900L, durationMs)));
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        return dispatchGesture(gesture, null, null);
    }

    /** Smart form-field filler: matches a visible input field by label/hint/desc/id and fills value (blocks sensitive password/OTP/card fields). */
    public boolean fillFieldByLabel(String fieldLabel, String value) {
        if (fieldLabel == null || value == null) return false;
        String lbl = fieldLabel.trim().toLowerCase(Locale.ROOT);
        if (lbl.contains("password") || lbl.contains("otp") || lbl.contains("pin") || lbl.contains("cvv") || lbl.contains("card")) {
            return false;
        }
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return false;
        List<AccessibilityNodeInfo> edits = new ArrayList<>();
        collectEditableNodes(root, edits);
        AccessibilityNodeInfo best = null;
        for (AccessibilityNodeInfo ed : edits) {
            if (ed.isPassword()) continue;
            String hint = Build.VERSION.SDK_INT >= 26 && ed.getHintText() != null ? ed.getHintText().toString().toLowerCase(Locale.ROOT) : "";
            String desc = ed.getContentDescription() != null ? ed.getContentDescription().toString().toLowerCase(Locale.ROOT) : "";
            String id = ed.getViewIdResourceName() != null ? ed.getViewIdResourceName().toLowerCase(Locale.ROOT) : "";
            String txt = ed.getText() != null ? ed.getText().toString().toLowerCase(Locale.ROOT) : "";
            if (hint.contains(lbl) || desc.contains(lbl) || id.contains(lbl) || txt.contains(lbl)) {
                best = ed;
                break;
            }
        }
        if (best == null && !edits.isEmpty()) {
            // Try clicking label text first to focus the adjacent input
            if (clickNodeByQuery(lbl)) {
                try { Thread.sleep(240); } catch (InterruptedException ignored) {}
                root = getActiveAppRoot();
                if (root != null) best = findEditable(root);
            }
        }
        if (best == null || best.isPassword()) return false;
        best.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        best.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        return best.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    private void collectEditableNodes(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        if (n == null || !n.isVisibleToUser()) return;
        String cls = n.getClassName() == null ? "" : n.getClassName().toString();
        if (n.isEditable() || cls.contains("EditText")) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collectEditableNodes(n.getChild(i), out);
    }

    /** Launches any installed app by alias, display name, or Hinglish phrase. */
    public boolean openAppByName(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) return false;
        String q = rawName.trim().toLowerCase(Locale.ROOT)
            .replaceAll("\\b(mere|mare|mera|my|phone|mobile|device|mai|mein|me|se|pe|ko|app|application|open|khol|kholo|kar|karo|chalu|launch|start|please|plz|es|esa|ye|yeh|the|in|on)\\b", " ")
            .replaceAll("\\s+", " ").trim();
        if (q.isEmpty()) q = rawName.trim().toLowerCase(Locale.ROOT);

        // Special system intents for Phone / Dialer / Camera / Settings
        if (q.equals("call") || q.equals("phone") || q.equals("dialer") || q.equals("dial")) {
            return openDialer("");
        }
        if (q.equals("camera") || q.equals("cam")) {
            try {
                Intent cam = new Intent("android.media.action.STILL_IMAGE_CAMERA");
                cam.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(cam);
                return true;
            } catch (Exception ignored) {}
        }
        if (q.equals("settings") || q.equals("setting")) {
            try {
                Intent st = new Intent(Settings.ACTION_SETTINGS);
                st.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(st);
                return true;
            } catch (Exception ignored) {}
        }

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
        // Scan all installed launchable apps (exact match first, then contains)
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        ResolveInfo fallbackMatch = null;
        for (ResolveInfo ri : apps) {
            String label = ri.loadLabel(pm).toString().toLowerCase(Locale.ROOT);
            String pkgLower = ri.activityInfo.packageName.toLowerCase(Locale.ROOT);
            if (label.equals(q)) {
                Intent launch = pm.getLaunchIntentForPackage(ri.activityInfo.packageName);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launch);
                    return true;
                }
            }
            if (fallbackMatch == null && (label.contains(q) || q.contains(label) || (q.length() >= 3 && pkgLower.contains(q)))) {
                fallbackMatch = ri;
            }
        }
        if (fallbackMatch != null) {
            Intent launch = pm.getLaunchIntentForPackage(fallbackMatch.activityInfo.packageName);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                return true;
            }
        }
        return false;
    }

    /** Extracts a phone number from visible screen text if none was given, and opens the Phone Dialer. */
    public boolean openDialer(String rawNumber) {
        String num = rawNumber == null ? "" : rawNumber.replaceAll("[^+0-9]", "");
        if (num.length() < 6) {
            String found = extractFirstPhoneNumberFromScreen();
            if (found != null) num = found;
        }
        try {
            Uri uri = num.isEmpty() ? Uri.parse("tel:") : Uri.parse("tel:" + num);
            Intent dial = new Intent(Intent.ACTION_DIAL, uri);
            dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(dial);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public String extractFirstPhoneNumberFromScreen() {
        String text = readVisibleChat();
        if (text == null || text.isEmpty()) return null;
        Matcher m = Pattern.compile("(?:\\+?\\d[\\d\\s\\-()]{8,16}\\d)").matcher(text);
        while (m.find()) {
            String digits = m.group().replaceAll("[^+0-9]", "");
            String pureDigits = digits.replace("+", "");
            if (pureDigits.length() >= 10 && pureDigits.length() <= 14) {
                return digits;
            }
        }
        return null;
    }

    /** Searches YouTube directly (autoPlay=true plays the first video; autoPlay=false stays on search results). */
    public boolean searchYouTube(String query, boolean autoPlay) {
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
        if (!autoPlay) return true;
        try { Thread.sleep(2100); } catch (InterruptedException ignored) {}
        DisplayMetrics dm = getResources().getDisplayMetrics();
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root != null) {
            AccessibilityNodeInfo videoNode = findFirstYouTubeVideo(root, dm.heightPixels);
            if (videoNode != null && clickNodeOrCenter(videoNode)) {
                return true;
            }
        }
        return tapAt(Math.round(dm.widthPixels * 0.5f), Math.round(dm.heightPixels * 0.32f));
    }

    /** Searches YouTube directly for a song/video query and taps the first playable video result! */
    public boolean playOnYouTube(String query) {
        return searchYouTube(query, true);
    }

    /** Plays a song, artist, or playlist directly inside Spotify using Android's native MEDIA_PLAY_FROM_SEARCH intent with search fallback. */
    public boolean playOnSpotify(String query) {
        String cleanQuery = (query == null || query.trim().isEmpty()) ? "top hits" : query.trim();
        try {
            Intent sp = new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
            sp.setPackage("com.spotify.music");
            sp.putExtra(android.app.SearchManager.QUERY, cleanQuery);
            sp.putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
            sp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(sp);
            return true;
        } catch (Exception e) {
            try {
                Intent uri = new Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(cleanQuery)));
                uri.setPackage("com.spotify.music");
                uri.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(uri);
                try { Thread.sleep(1800); } catch (InterruptedException ignored) {}
                DisplayMetrics dm = getResources().getDisplayMetrics();
                tapAt(Math.round(dm.widthPixels * 0.5f), Math.round(dm.heightPixels * 0.30f));
                return true;
            } catch (Exception ignored) {
                return openUrlInBrowser("https://open.spotify.com/search/" + Uri.encode(cleanQuery));
            }
        }
    }

    /** Opens a website or smart site shortcut (e.g. "google play console", "github.com", "youtube studio") directly in Chrome or default browser. */
    public boolean openUrlInBrowser(String rawSiteOrUrl) {
        if (rawSiteOrUrl == null || rawSiteOrUrl.trim().isEmpty()) return false;
        String s = rawSiteOrUrl.trim();
        String lower = s.toLowerCase(Locale.ROOT);
        String url;
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            url = s;
        } else if (lower.contains("play console") || lower.contains("google play console")) {
            url = "https://play.google.com/console";
        } else if (lower.contains("youtube studio")) {
            url = "https://studio.youtube.com";
        } else if (lower.contains("github")) {
            url = "https://github.com";
        } else if (lower.contains("chatgpt")) {
            url = "https://chatgpt.com";
        } else if (lower.contains("gemini")) {
            url = "https://gemini.google.com";
        } else if (lower.contains("lovable")) {
            url = "https://lovable.dev";
        } else if (lower.contains("supabase")) {
            url = "https://supabase.com/dashboard";
        } else if (lower.contains("gmail")) {
            url = "https://mail.google.com";
        } else if (lower.contains("google drive") || lower.equals("drive")) {
            url = "https://drive.google.com";
        } else if (!s.contains(" ") && s.contains(".")) {
            url = "https://" + s;
        } else {
            url = "https://www.google.com/search?q=" + Uri.encode(s);
        }
        try {
            Intent chrome = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            chrome.setPackage("com.android.chrome");
            chrome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(chrome);
            return true;
        } catch (Exception e) {
            try {
                Intent any = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                any.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(any);
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    /** Opens a URL directly inside a fresh Chrome Incognito tab via Accessibility automation. */
    public boolean openUrlInChromeIncognito(String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return false;
        String url = rawUrl.trim();
        if (!url.toLowerCase(Locale.ROOT).startsWith("http://") && !url.toLowerCase(Locale.ROOT).startsWith("https://")) {
            url = "https://" + url;
        }
        try {
            // 1. Bring Chrome to foreground
            Intent chrome = getPackageManager().getLaunchIntentForPackage("com.android.chrome");
            if (chrome == null) {
                return openUrlInBrowser(url);
            }
            chrome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(chrome);
            Thread.sleep(750);

            // 2. Tap 3-dot "More options" menu in Chrome
            boolean menuOpened = clickNodeByQuery("More options") || clickNodeByQuery("Customize and control") || clickNodeByQuery("menu");
            if (!menuOpened) {
                // Tap top-right 3-dot corner dynamically (SpaceDive coordinate fallback)
                int sw = getResources().getDisplayMetrics().widthPixels;
                int sh = getResources().getDisplayMetrics().heightPixels;
                tapAt(Math.round(sw * 0.94f), Math.round(sh * 0.075f));
            }
            Thread.sleep(450);

            // 3. Tap "New Incognito tab"
            boolean incognitoTapped = clickNodeByQuery("New Incognito tab")
                || clickNodeByQuery("New incognito tab")
                || clickNodeByQuery("Incognito");
            if (!incognitoTapped) {
                // Retry once in case menu took slightly longer
                Thread.sleep(350);
                incognitoTapped = clickNodeByQuery("New Incognito tab") || clickNodeByQuery("Incognito");
            }
            if (!incognitoTapped) {
                return openUrlInBrowser(url);
            }
            Thread.sleep(600);

            // 4. Focus URL bar & type URL + Enter
            clickNodeByQuery("Search or type web address");
            Thread.sleep(200);
            if (!typeText(url, true)) {
                AccessibilityNodeInfo root = getActiveAppRoot();
                AccessibilityNodeInfo ed = findAnyEditable(root);
                if (ed != null) {
                    ed.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    ed.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                    Bundle args = new Bundle();
                    args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, url);
                    ed.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
                    Thread.sleep(150);
                    ed.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
                    return true;
                }
                return false;
            }
            return true;
        } catch (Exception e) {
            return openUrlInBrowser(url);
        }
    }

    /** Runs a Google search directly inside Chrome. */
    public boolean webSearch(String query) {
        String clean = (query == null || query.trim().isEmpty()) ? "" : query.trim();
        if (clean.isEmpty()) return false;
        return openUrlInBrowser("https://www.google.com/search?q=" + Uri.encode(clean));
    }

    /** Opens Comments on a Reel/Short/Video/Post, types the comment, and taps Post/Send. */
    public boolean commentOnCurrentMedia(String commentText) {
        if (commentText == null || commentText.trim().isEmpty()) return false;
        String text = commentText.trim();
        AccessibilityNodeInfo root = getActiveAppRoot();
        AccessibilityNodeInfo existingEdit = root != null ? findEditable(root) : null;
        if (existingEdit == null) {
            boolean opened = clickNodeByQuery("comment") || clickNodeByQuery("comments") || clickNodeByQuery("add a comment");
            if (!opened) return false;
            try { Thread.sleep(850); } catch (InterruptedException ignored) {}
            clickNodeByQuery("add a comment");
            try { Thread.sleep(450); } catch (InterruptedException ignored) {}
        }
        return typeText(text, false);
    }

    /** Finds and taps Add to Cart / Add to Bag / Add button, scrolling down up to 3 times if needed. */
    public boolean addToCartOnScreen() {
        String[] queries = new String[]{"add to cart", "add to bag", "add to basket", "add item", "buy now"};
        for (int attempt = 0; attempt < 4; attempt++) {
            for (String q : queries) {
                if (clickNodeByQuery(q)) return true;
            }
            if (attempt < 3) {
                performVerticalSwipe(true);
                try { Thread.sleep(650); } catch (InterruptedException ignored) {}
            }
        }
        return clickNodeByQuery("add");
    }

    /** Types and sends a DM in current chat, or taps Message/Share button on a profile/reel first. */
    public boolean sendDmOnScreen(String message) {
        if (message == null || message.trim().isEmpty()) return false;
        String msg = message.trim();
        AccessibilityNodeInfo root = getActiveAppRoot();
        AccessibilityNodeInfo box = root != null ? findEditable(root) : null;
        if (box == null) {
            if (clickNodeByQuery("message") || clickNodeByQuery("send message") || clickNodeByQuery("chat")) {
                try { Thread.sleep(950); } catch (InterruptedException ignored) {}
            }
        }
        return typeText(msg, false);
    }

    /**
     * If the user asks to analyze THEIR OWN profile while sitting on Reels/Feed (Instagram, YouTube, X, LinkedIn),
     * automatically taps the Profile tab first and waits for the actual profile page to load!
     */
    public boolean navigateToOwnProfileIfNeeded() {
        String pkg = lastPackage == null ? "" : lastPackage.toLowerCase(Locale.ROOT);
        String visible = readVisibleChat();
        String lower = visible == null ? "" : visible.toLowerCase(Locale.ROOT);
        boolean alreadyOnProfile = lower.contains("edit profile") || lower.contains("share profile")
            || (lower.contains("followers") && lower.contains("following"))
            || lower.contains("manage videos") || lower.contains("view channel");
        if (alreadyOnProfile) return false;

        boolean tapped = false;
        if (pkg.contains("instagram") || pkg.contains("twitter") || pkg.contains("linkedin") || pkg.contains("youtube") || pkg.contains("musically") || pkg.contains("tiktok")) {
            tapped = clickNodeByQuery("profile") || clickNodeByQuery("you");
            if (!tapped && pkg.contains("instagram")) {
                DisplayMetrics dm = getResources().getDisplayMetrics();
                tapped = tapAt(Math.round(dm.widthPixels * 0.90f), Math.round(dm.heightPixels * 0.955f));
            }
        }
        if (tapped) {
            try { Thread.sleep(1350); } catch (InterruptedException ignored) {}
        }
        return tapped;
    }

    /** Expands YouTube video description ("...more") briefly if visible so AI gets richer context for video summaries. */
    public void expandYouTubeDescriptionIfVisible() {
        String pkg = lastPackage == null ? "" : lastPackage.toLowerCase(Locale.ROOT);
        if (!pkg.contains("youtube")) return;
        if (clickNodeByQuery("...more") || clickNodeByQuery("more")) {
            try { Thread.sleep(600); } catch (InterruptedException ignored) {}
        }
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

    /** Produces a compact map of up to 45 interactive UI elements with (x, y) coordinates for AI action planning. */
    public String dumpInteractiveElements() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return "";
        DisplayMetrics dm = getResources().getDisplayMetrics();
        String pkg = root.getPackageName() == null ? lastPackage : root.getPackageName().toString();
        StringBuilder sb = new StringBuilder();
        sb.append("Screen: ").append(dm.widthPixels).append("x").append(dm.heightPixels)
          .append(" | App: ").append(pkg).append('\n');
        List<String> lines = new ArrayList<>();
        collectInteractive(root, lines, 60);
        for (String l : lines) sb.append(l).append('\n');
        return sb.toString();
    }

    private void collectInteractive(AccessibilityNodeInfo n, List<String> out, int limit) {
        if (n == null || out.size() >= limit || !n.isVisibleToUser() || n.isPassword()) return;
        boolean interactive = n.isClickable() || n.isEditable();
        String txt = n.getText() == null ? "" : n.getText().toString().trim();
        String desc = n.getContentDescription() == null ? "" : n.getContentDescription().toString().trim();
        String label = !txt.isEmpty() ? txt : desc;
        if (interactive) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (!r.isEmpty() && r.width() > 8 && r.height() > 8) {
                String cls = n.getClassName() == null ? "" : n.getClassName().toString();
                if (!label.isEmpty()) {
                    if (label.length() > 42) label = label.substring(0, 42) + "…";
                    label = label.replace('\n', ' ');
                    String kind = n.isEditable() ? "input" : "btn";
                    out.add("- [" + kind + "] \"" + label + "\" @(" + r.centerX() + "," + r.centerY() + ")");
                } else if (cls.contains("Image") && r.width() >= 90 && r.height() >= 90) {
                    out.add("- [photo] \"Tile\" @(" + r.centerX() + "," + r.centerY() + ")");
                }
            }
        }
        for (int i = 0; i < n.getChildCount() && out.size() < limit; i++) {
            collectInteractive(n.getChild(i), out, limit);
        }
    }

    // ==================== SCREENSHOT & SCREEN READING ====================

    /** Captures a compressed JPEG data URL of the current display on Android 11+ (call off main thread). */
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
                            target.compress(Bitmap.CompressFormat.JPEG, 66, baos);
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

    /** Controlled 60% vertical swipe for overlapping multi-frame scans (never skips a gallery row!). */
    private boolean performDeepScrollSwipe(boolean scrollDown) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels * 0.5f;
        float startY = scrollDown ? dm.heightPixels * 0.78f : dm.heightPixels * 0.22f;
        float endY = scrollDown ? dm.heightPixels * 0.18f : dm.heightPixels * 0.78f;
        Path path = new Path();
        path.moveTo(x, startY);
        path.lineTo(x, endY);
        GestureDescription.StrokeDescription stroke = new GestureDescription.StrokeDescription(path, 0, 340);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    /** Captures visible text, interactive UI map, and up to 4 overlapping scrolled visual screenshots. */
    public ScreenScanResult deepScanScreen(boolean shouldScroll, int maxPages) {
        int pages = shouldScroll ? Math.max(1, Math.min(4, maxPages)) : 1;
        StringBuilder allText = new StringBuilder();
        Set<String> seen = new HashSet<>();
        List<String> images = new ArrayList<>();
        String interactive = dumpInteractiveElements();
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
            if (p == pages - 1 || allText.length() > 8000) break;
            if (!performDeepScrollSwipe(true)) break;
            scrolledSteps++;
            try { Thread.sleep(620); } catch (InterruptedException ignored) { break; }
        }

        // Smoothly swipe back up so the user returns right where they started.
        for (int s = 0; s < scrolledSteps; s++) {
            if (!performDeepScrollSwipe(false)) break;
            try { Thread.sleep(360); } catch (InterruptedException ignored) { break; }
        }

        String text = allText.length() > 8500 ? allText.substring(0, 8500) : allText.toString();
        return new ScreenScanResult(text, images, interactive);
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
        if (n == null || n.isPassword() || n.isEditable() || !n.isVisibleToUser()) return;
        Rect nodeRect = new Rect();
        n.getBoundsInScreen(nodeRect);
        if (nodeRect.bottom <= screen.top || nodeRect.top >= screen.bottom || nodeRect.right <= screen.left || nodeRect.left >= screen.right) return;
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
            if (!id.contains("search") && !hint.contains("search")) return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findEditable(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }

    private AccessibilityNodeInfo findAnyEditable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isEditable() && !n.isPassword() && n.isVisibleToUser()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findAnyEditable(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }
}
