package app.riffli;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.KeyEvent;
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

/**
 * Reads visible content on explicit bubble tap/command, captures visual frames, maps interactive
 * UI, and executes user-requested device actions.
 */
public class RiffAccessibilityService extends AccessibilityService {
    public static volatile RiffAccessibilityService instance;
    public static volatile String lastPackage = "";
    public static volatile String dismissedPackage = "";
    public static volatile boolean lastDetectedChatMode = false;
    static volatile Set<String> assistantFirst = java.util.Collections.emptySet();
    public static final Set<String> enabledApps =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static final Set<String> enabledPackages =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    public static final Set<String> disabledPackages =
            java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Pattern NOISE_TIME = Pattern.compile("^\\d{1,2}:\\d{2}(\\s?[AaPp][Mm])?$");
    private static final Set<String> CHAT_APPS =
            new HashSet<>(
                    Arrays.asList(
                            "com.whatsapp",
                            "com.whatsapp.w4b",
                            "com.instagram.android",
                            "com.tinder",
                            "com.bumble.app",
                            "co.hinge.app",
                            "org.telegram.messenger",
                            "org.thoughtcrime.securesms",
                            "com.snapchat.android",
                            "com.facebook.orca",
                            "com.facebook.katana",
                            "com.discord",
                            "com.google.android.apps.messaging",
                            "com.linkedin.android",
                            "com.twitter.android",
                            "com.Slack",
                            "com.microsoft.teams",
                            "com.google.android.gm",
                            "co.yellw.yellowapp",
                            "com.aisle.app",
                            "com.ftw_and_co.happn",
                            "enterprises.dating.boo",
                            "com.okcupid.okcupid",
                            "com.dilmil.app",
                            "com.trulymadly.android.app",
                            "com.quackquack",
                            "com.badoo.mobile",
                            "com.schmooze.app",
                            "com.grindrapp.android",
                            "com.tantan.app",
                            "com.pof.android",
                            "com.match.android.matchmobile",
                            "com.coffeemeetsbagel",
                            "com.pure.app"));
    private static final Set<String> COMMENT_APPS =
            new HashSet<>(
                    Arrays.asList(
                            "com.google.android.youtube",
                            "com.instagram.android",
                            "com.instagram.barcelona",
                            "com.zhiliaoapp.musically",
                            "com.reddit.frontpage",
                            "com.facebook.katana",
                            "com.twitter.android"));
    private static final Set<String> ASSISTANT_APPS =
            new HashSet<>(
                    Arrays.asList(
                            "com.android.chrome",
                            "com.openai.chatgpt",
                            "com.google.android.apps.bard",
                            "com.anthropic.claude",
                            "com.google.android.apps.photos",
                            "com.google.android.youtube",
                            "com.miui.gallery",
                            "com.sec.android.gallery3d",
                            "com.coloros.gallery3d",
                            "com.vivo.gallery",
                            "com.oneplus.gallery",
                            "com.android.gallery3d",
                            "com.google.android.apps.nbu.files",
                            "com.instagram.barcelona",
                            "com.zhiliaoapp.musically",
                            "com.pinterest",
                            "com.google.android.keep",
                            "com.google.android.apps.docs",
                            "com.amazon.mShop.android.shopping",
                            "in.amazon.mShop.android.shopping",
                            "com.flipkart.android",
                            "com.grofers.customerapp",
                            "com.zeptoconsumerapp",
                            "in.swiggy.android",
                            "com.application.zomato",
                            "com.myntra.android",
                            "com.meesho.supply",
                            "com.spotify.music",
                            "com.reddit.frontpage",
                            "co.yellw.yellowapp",
                            "com.lemon.lvoverseas",
                            "com.capcut.android",
                            "com.canva.editor",
                            "com.camerasideas.instashot",
                            "com.frontrow.vlog",
                            "com.nexstreaming.app.kinemasterfree",
                            "com.alightcreative.motion",
                            "com.picsart.studio",
                            "com.adobe.lrmobile",
                            "com.adobe.premiererush.videoeditor",
                            "naukriApp.appModules.login",
                            "com.indeed.android.jobsearch",
                            "com.apnatime",
                            "com.chess",
                            "org.lichess.mobileapp",
                            "com.king.candycrushsaga",
                            "com.ludo.king"));
    private static final Set<String> NOISE_LABELS =
            new HashSet<>(
                    Arrays.asList(
                            "online",
                            "typing...",
                            "typing…",
                            "today",
                            "yesterday",
                            "message",
                            "type a message",
                            "active now",
                            "seen",
                            "delivered",
                            "sent",
                            "unread",
                            "audio call",
                            "video call",
                            "search",
                            "camera",
                            "gallery",
                            "send",
                            "reply",
                            "forward",
                            "copy"));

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
        APP_ALIASES.put("gallery", "com.google.android.apps.photos");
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
        return true;
    }

    private void reviveBubbleServiceIfNeeded(boolean visible, boolean assistantTheme) {
        if (RiffBubbleService.running) return;
        if (!hasAllRequiredSetup()) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastReviveAttemptMs < 1500L) return;
        lastReviveAttemptMs = now;
        try {
            Intent svc = new Intent(this, RiffBubbleService.class);
            svc.putExtra("visible", visible);
            svc.putExtra("assistantTheme", assistantTheme);
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
            else startService(svc);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onServiceConnected() {
        instance = this;
        loadSavedPackages();
        homePackage();
        reviveBubbleServiceIfNeeded(false, false);
        ui.removeCallbacks(recovery);
        ui.postDelayed(recovery, 300);
        android.content.IntentFilter filter = new android.content.IntentFilter(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        if (!watchingScreen) {
            androidx.core.content.ContextCompat.registerReceiver(this, screenEvents, filter,
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            watchingScreen = true;
        }
        refreshActiveApp();
    }

    @Override
    public void onDestroy() {
        if (watchingScreen) { unregisterReceiver(screenEvents); watchingScreen = false; }
        if (cue != null) cue.clear();
        instance = null;
        enabledWindow = false;
        monitor.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        RiffBubbleService.setChatVisible(this, false);
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {}

    public void loadSavedPackages() {
        SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
        assistantFirst =
                new HashSet<>(
                        pref.getStringSet("assistantFirst", java.util.Collections.emptySet()));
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
            String label =
                    String.valueOf(pm.getApplicationLabel(ai)).trim().toLowerCase(Locale.ROOT);
            for (String name : enabledApps) {
                if (name == null) continue;
                String n = name.trim().toLowerCase(Locale.ROOT);
                if (!n.isEmpty()
                        && (label.equals(n) || (n.length() >= 4 && label.startsWith(n + " ")))) {
                    return true;
                }
            }
            boolean otherDatingOn =
                    enabledApps.isEmpty()
                            || enabledApps.contains("Other dating")
                            || enabledApps.contains("Other dating apps");
            if (otherDatingOn
                    && Build.VERSION.SDK_INT >= 26
                    && ai.category == ApplicationInfo.CATEGORY_SOCIAL) {
                return true;
            }
            if (otherDatingOn) {
                String combined = (pkg + " " + label).toLowerCase(Locale.ROOT);
                if (combined.contains("dating")
                        || combined.contains("match")
                        || combined.contains("swipe")
                        || combined.contains("yubo")
                        || combined.contains("flirt")
                        || combined.contains("meet")) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private final Set<String> homePackages = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile long launcherUpdated = -60000;

    private Set<String> homePackage() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - launcherUpdated > 30000) {
            Set<String> found = new HashSet<>();
            try {
                PackageManager pm = getPackageManager();
                Intent homeIntent =
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
                ResolveInfo def = pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
                if (def != null
                        && def.activityInfo != null
                        && !"android".equals(def.activityInfo.packageName)) {
                    found.add(def.activityInfo.packageName);
                }
                List<ResolveInfo> all = pm.queryIntentActivities(homeIntent, 0);
                if (all != null) {
                    for (ResolveInfo ri : all) {
                        if (ri != null
                                && ri.activityInfo != null
                                && !"android".equals(ri.activityInfo.packageName)) {
                            found.add(ri.activityInfo.packageName);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
            homePackages.clear();
            homePackages.addAll(found);
            launcherUpdated = now;
        }
        return homePackages;
    }

    boolean home(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (homePackage().contains(pkg)) return true;
        String low = pkg.toLowerCase(Locale.ROOT);
        return low.contains("launcher")
                || low.equals("com.miui.home")
                || low.equals("com.oppo.launcher")
                || low.equals("com.bbk.launcher2")
                || low.equals("com.huawei.android.launcher");
    }

    private volatile int googleWindowId = -1;
    private volatile String googleActivity = "";
    private volatile boolean hostedGemini;
    private final Runnable settle = this::refreshActiveApp;
    private final Runnable secondLook = this::refreshActiveApp;

    private boolean isHostedGemini(AccessibilityNodeInfo root) {
        if (!BubbleVisibility.GOOGLE.contentEquals(root.getPackageName())) return false;
        AccessibilityWindowInfo w = root.getWindow();
        String title = w == null ? "" : String.valueOf(w.getTitle());
        String cls = root.getWindowId() == googleWindowId ? googleActivity : "";
        if (BubbleVisibility.geminiWindow(
                BubbleVisibility.GOOGLE,
                cls,
                title,
                root.getViewIdResourceName(),
                String.valueOf(root.getHintText()))) return true;
        AccessibilityNodeInfo editor = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (editor != null
                && !isSecret(editor)
                && BubbleVisibility.geminiWindow(
                        BubbleVisibility.GOOGLE,
                        null,
                        null,
                        editor.getViewIdResourceName(),
                        String.valueOf(editor.getHintText()))) return true;
        // Compose may publish its prompt only as an accessibility hint, without a focussed editor.
        return hasGeminiControl(root, new int[] {42}, 0);
    }

    private boolean hasGeminiControl(AccessibilityNodeInfo n, int[] budget, int depth) {
        if (n == null || --budget[0] < 0 || depth > 11 || n.isPassword()) return false;
        if (n.isVisibleToUser()
                && BubbleVisibility.geminiWindow(
                        BubbleVisibility.GOOGLE,
                        null,
                        null,
                        n.getViewIdResourceName(),
                        String.valueOf(n.getHintText()))) return true;
        for (int i = 0; i < n.getChildCount() && budget[0] > 0; i++)
            if (hasGeminiControl(n.getChild(i), budget, depth + 1)) return true;
        return false;
    }

    private boolean allowed(String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(getPackageName())) return false;
        if (BubbleVisibility.GOOGLE.equals(pkg))
            return BubbleVisibility.permitGoogle(
                    hostedGemini,
                    disabledPackages.contains(BubbleVisibility.GEMINI),
                    enabledPackages.contains(pkg),
                    disabledPackages.contains(pkg));
        if (disabledPackages.contains(pkg)) return false;
        if (home(pkg)) return !disabledPackages.contains("riffli.device.home");
        return pkg.equals("com.grofers.customerapp")
                || enabledPackages.contains(pkg)
                || CHAT_APPS.contains(pkg)
                || ASSISTANT_APPS.contains(pkg)
                || pkg.contains("gallery")
                || pkg.toLowerCase(Locale.ROOT).contains("chess")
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

    public boolean adjustVolume(boolean up) {
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return false;
            int dir = up ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER;
            am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, dir, android.media.AudioManager.FLAG_SHOW_UI);
            am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, dir, android.media.AudioManager.FLAG_SHOW_UI);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean adjustMute(boolean unmute) {
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            if (am == null) return false;
            am.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    unmute ? AudioManager.ADJUST_UNMUTE : AudioManager.ADJUST_MUTE,
                    AudioManager.FLAG_SHOW_UI);
            if (unmute && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                am.setStreamVolume(
                        AudioManager.STREAM_MUSIC, Math.max(1, max / 2), AudioManager.FLAG_SHOW_UI);
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /**
     * True only when user is inside a real messaging/email chat conversation with an editable reply
     * box.
     */
    private static final String[] ADULT_NSFW_MARKERS =
            new String[] {
                "pornhub",
                "xvideos",
                "xnxx",
                "xhamster",
                "redtube",
                "youporn",
                "spankbang",
                "onlyfans",
                "chaturbate",
                "stripchat",
                "brazzers",
                "bangbros",
                "naughtyamerica",
                "cam4",
                "livejasmin",
                "myfreecams",
                "rule34",
                "hentai",
                "javhd",
                "eporner",
                "pornography",
                "explicit adult",
                "18+ only",
                "adult video",
                "nsfw video",
                "sex video",
                "xxx video",
                "nude video",
                "escort service"
            };

    private static final String[] SENSITIVE_PACKAGES =
            new String[] {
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

    private static final String[] SENSITIVE_TEXT_MARKERS =
            new String[] {
                "enter upi pin",
                "upi pin",
                "enter mpin",
                "enter cvv",
                "card number",
                "netbanking password",
                "confirm payment",
                "pay securely",
                "verify you are human",
                "i'm not a robot",
                "recaptcha",
                "hcaptcha"
            };

    /**
     * Returns "18+" or "sensitive" if Riff Assistant must stay paused on this screen, or null if
     * safe.
     */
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

    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService monitor =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final AtomicBoolean scheduled = new AtomicBoolean(false);
    private volatile String candidate = "";
    private volatile long lastCheck;
    private boolean watchingScreen;
    private final android.content.BroadcastReceiver screenEvents = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context ctx, Intent event) {
            if (Intent.ACTION_SCREEN_OFF.equals(event.getAction())) {
                enabledWindow = false;
                RiffBubbleService.hideNow(ctx);
            } else {
                ui.removeCallbacks(secondLook);
                ui.postDelayed(secondLook, 400);
            }
        }
    };
    private final Runnable recovery = new Runnable() {
        @Override public void run() {
            if (instance != RiffAccessibilityService.this || monitor.isShutdown()) return;
            boolean screen = getSystemService(android.os.PowerManager.class).isInteractive();
            if (screen && !scheduled.get() && BubbleVisibility.recover(
                    getSharedPreferences("riff", MODE_PRIVATE).getBoolean("bubbleEnabled",false),
                    !getSystemService(android.app.KeyguardManager.class).isKeyguardLocked(),
                    MainActivity.foreground, RiffBubbleService.bubbleShown(),
                    !dismissedPackage.isEmpty() && candidate.equals(dismissedPackage),
                    android.os.SystemClock.uptimeMillis() - lastCheck)) refreshActiveApp();
            ui.postDelayed(this, screen ? 3000 : 15000);
        }
    };
    public static volatile boolean enabledWindow;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (BubbleVisibility.isTransientPackage(pkg)) return;
        if (pkg.equals(getPackageName())) {
            if (MainActivity.foreground && enabledWindow) {
                enabledWindow = false;
                candidate = "";
                RiffBubbleService.hideNow(this);
            }
            return;
        }
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (BubbleVisibility.GOOGLE.equals(pkg)) {
                String cls = String.valueOf(e.getClassName());
                if (googleWindowId != e.getWindowId() || cls.startsWith("com.google.")) {
                    googleWindowId = e.getWindowId();
                    googleActivity = cls;
                }
            } else {
                googleWindowId = -1;
                googleActivity = "";
            }
            // The shell may finish before the host window's root has been attached.
            ui.removeCallbacks(settle);
            ui.removeCallbacks(secondLook);
            ui.postDelayed(settle, 210);
            // Slow launches, keyboard dismissal and Custom Tabs can all attach late.
            ui.postDelayed(secondLook, 760);
        }
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED
                && enabledWindow
                && pkg.equals(lastPackage)) {
            String cls = String.valueOf(e.getClassName()).toLowerCase(Locale.ROOT);
            if (Build.VERSION.SDK_INT < 28
                    || e.getScrollDeltaX() == 0
                    || Math.abs(e.getScrollDeltaY()) > Math.abs(e.getScrollDeltaX()))
                RiffBubbleService.feedScrolled(
                        pkg,
                        cls.contains("pager") || e.getFromIndex() == e.getToIndex()
                                ? e.getFromIndex()
                                : -1);
        }
        boolean change = !candidate.equals(pkg);
        candidate = pkg;
        if (!scheduled.compareAndSet(false, true)) return;
        long wait =
                change ? 0 : Math.max(0, 180 - (android.os.SystemClock.uptimeMillis() - lastCheck));
        ui.postDelayed(
                () -> {
                    String target = candidate;
                    if (!monitor.isShutdown())
                        monitor.execute(
                                () -> {
                                    try {
                                        updateWindow();
                                    } finally {
                                        scheduled.set(false);
                                        if (!target.equals(candidate) && !monitor.isShutdown())
                                            ui.post(
                                                    () -> {
                                                        if (!monitor.isShutdown())
                                                            monitor.execute(this::updateWindow);
                                                    });
                                    }
                                });
                },
                wait);
    }

    void refreshActiveApp() {
        ui.post(
                () -> {
                    if (instance == this && !monitor.isShutdown())
                        monitor.execute(this::updateWindow);
                });
    }

    private void updateWindow() {
        lastCheck = android.os.SystemClock.uptimeMillis();
        try {
            if (!hasAllRequiredSetup()) {
                if (enabledWindow) RiffBubbleService.hideNow(this);
                enabledWindow = false;
                return;
            }
            AccessibilityNodeInfo root = getActiveAppRoot();
            if (root == null || root.getPackageName() == null) return;
            String p = root.getPackageName().toString();
            if (BubbleVisibility.isTransientPackage(p) || p.equals(getPackageName())) return;
            boolean hosted = isHostedGemini(root);
            boolean same = p.equals(lastPackage) && hosted == hostedGemini,
                    previous = enabledWindow;
            if (hosted != hostedGemini && p.equals(lastPackage)) {
                dismissedPackage = "";
                RiffBubbleService.hideNow(this);
            }
            hostedGemini = hosted;
            if (!same && !p.equals(dismissedPackage)) dismissedPackage = "";
            boolean can =
                    allowed(p)
                            && !p.equals(dismissedPackage)
                            && checkRestrictedScreen("", p) == null
                            && !getSystemService(android.app.KeyguardManager.class)
                                    .isKeyguardLocked();
            if (can && isSecret(root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT))) can = false;
            boolean chat = false;
            if (can
                    && !home(p)
                    && !assistantFirst.contains(p)
                    && !BubbleVisibility.GOOGLE.equals(p)
                    && !BubbleVisibility.GEMINI.equals(p)
                    && !"com.grofers.customerapp".equals(p)
                    && (CHAT_APPS.contains(p)
                            || COMMENT_APPS.contains(p)
                            || enabledPackages.contains(p) || matchesEnabledAppLabel(p))) {
                AccessibilityNodeInfo editor = findEditable(root);
                chat = editor != null && editor.isEnabled() && !isSecret(editor) && !searchLabel(editor)
                        && (CHAT_APPS.contains(p) || COMMENT_APPS.contains(p)
                            || label(editor).matches("(?s).*(chat_input|message_input|compose_message|message|messenger|type a reply|write a reply|comment|संदेश|मैसेज|जवाब|સંદેશ|મેસેજ|જવાબ|mensaje|responder|mensagem|رسالة|消息|メッセージ|답장|nachricht|сообщение).*"));
            }
            if (instance != this || MainActivity.foreground || !hasAllRequiredSetup()
                    || !getSystemService(android.os.PowerManager.class).isInteractive()) return;
            lastPackage = p;
            enabledWindow = can;
            boolean modeChanged = lastDetectedChatMode != chat;
            lastDetectedChatMode = chat;
            if (!same || !can) cancelCue();
            if (!same) RiffBubbleService.windowChanged(p, can);
            if (same && previous && !can) RiffBubbleService.hideNow(this);
            if (!can) {
                if (previous || !same) RiffBubbleService.setChatVisible(this, false);
                return;
            }
            if (!RiffBubbleService.running) reviveBubbleServiceIfNeeded(true, !chat);
            else {
                if (!previous || !same || !RiffBubbleService.bubbleShown())
                    RiffBubbleService.setChatVisible(this, true);
                if ((!previous || modeChanged || !same || !RiffBubbleService.bubbleShown()) && !RiffBubbleService.isBusyOrOpen())
                    RiffBubbleService.setAssistantBubbleMode(!chat);
            }
        } catch (RuntimeException ignored) {
            /* A stale node is retried on the next event. */
        }
    }

    private AccessibilityNodeInfo getActiveAppRoot() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null && root.getPackageName() != null) {
            String pkg = root.getPackageName().toString();
            if (!pkg.equals(getPackageName()) && !BubbleVisibility.isTransientPackage(pkg))
                return root;
        }
        for (AccessibilityWindowInfo w : getWindows()) {
            if (w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
            AccessibilityNodeInfo app = w.getRoot();
            if (app == null || app.getPackageName() == null) continue;
            String pkg = app.getPackageName().toString();
            if (!pkg.equals(getPackageName()) && !BubbleVisibility.isTransientPackage(pkg))
                return app;
        }
        return null;
    }

    boolean matches(String pkg) {
        if (BubbleVisibility.GEMINI.equals(pkg)
                && hostedGemini
                && BubbleVisibility.GOOGLE.equals(lastPackage)) pkg = lastPackage;
        if (!enabledWindow
                || pkg == null
                || !pkg.equals(lastPackage)
                || pkg.equals(dismissedPackage)
                || !allowed(pkg)
                || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())
            return false;
        AccessibilityNodeInfo root = getActiveAppRoot();
        return root != null
                && root.getPackageName() != null
                && pkg.contentEquals(root.getPackageName())
                && (!BubbleVisibility.GOOGLE.equals(pkg) || hostedGemini == isHostedGemini(root))
                && !isSecret(root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT));
    }

    boolean safeFrame(String pkg) {
        AccessibilityNodeInfo top = getRootInActiveWindow();
        return top != null
                && pkg.contentEquals(top.getPackageName())
                && !home(pkg)
                && matches(pkg)
                && !hasProtectedInput(top, new int[] {500}, 0)
                && checkRestrictedScreen(visibleLabels(), pkg) == null;
    }

    private boolean hasProtectedInput(AccessibilityNodeInfo n, int[] remaining, int depth) {
        if (n == null || !n.isVisibleToUser()) return false;
        if (depth > 36 || remaining[0]-- <= 0 || isSecret(n)) return true;
        for (int i = 0; i < n.getChildCount(); i++)
            if (hasProtectedInput(n.getChild(i), remaining, depth + 1)) return true;
        return false;
    }

    private static boolean isSecret(AccessibilityNodeInfo n) {
        if (n == null) return false;
        int type =
                n.getInputType()
                        & (android.text.InputType.TYPE_MASK_CLASS
                                | android.text.InputType.TYPE_MASK_VARIATION);
        if (type == 0x81 || type == 0x91 || type == 0xe1 || type == 0x12) return true;
        String label =
                (n.getViewIdResourceName()
                                + " "
                                + n.getHintText()
                                + " "
                                + n.getContentDescription())
                        .toLowerCase(Locale.ROOT)
                        .replace('_', ' ');
        return n.isPassword()
                || label.matches(
                        ".*(password|passcode|verification.code|security.pin|otpinput|one.time.code|one.time.password|cardnumber|\\botp\\b|card.number|security.code|\\bpin\\b|\\bcvv\\b).*");
    }

    private static String label(AccessibilityNodeInfo n) {
        return (n.getViewIdResourceName()
                        + " "
                        + n.getContentDescription()
                        + " "
                        + n.getHintText()
                        + " "
                        + (n.isShowingHintText() || !n.isEditable() ? n.getText() : ""))
                .toLowerCase(Locale.ROOT);
    }

    private static boolean searchLabel(AccessibilityNodeInfo n) {
        String s = label(n);
        return s.matches(
                "(?s).*(search|query_input|find jobs|job title|खोज|શોધ|buscar|recherch|بحث|搜索).*");
    }

    String visibleLabels() {
        StringBuilder out = new StringBuilder();
        AccessibilityNodeInfo root = getActiveAppRoot();
        appendLabels(root, out, new int[] {220}, 0);
        StringBuilder map = new StringBuilder();
        int[] sz = realScreenSize();
        appendInteractiveMap(root, map, new int[] {45}, 0, Math.max(1, sz[0]), Math.max(1, sz[1]));
        if (map.length() > 0) {
            out.append("\n[INTERACTIVE_ELEMENTS (x,y in 0..1000)]\n").append(map);
        }
        return out.substring(0, Math.min(out.length(), 6800)).trim();
    }

    private void appendInteractiveMap(
            AccessibilityNodeInfo n, StringBuilder out, int[] budget, int depth, int sw, int sh) {
        if (n == null || budget[0] <= 0 || depth >= 26 || isSecret(n) || out.length() > 2400) return;
        if (n.isVisibleToUser() && n.isEnabled() && (n.isClickable() || n.isEditable())) {
            CharSequence v = n.getText();
            if (v == null || v.length() == 0) v = n.getContentDescription();
            if (v != null && v.length() > 0) {
                android.graphics.Rect r = new android.graphics.Rect();
                n.getBoundsInScreen(r);
                if (!r.isEmpty() && r.width() > 6 && r.height() > 6) {
                    int nx = Math.max(0, Math.min(1000, (r.centerX() * 1000) / sw));
                    int ny = Math.max(0, Math.min(1000, (r.centerY() * 1000) / sh));
                    String tag = n.isEditable() ? "INPUT" : "BTN";
                    String label = v.toString().replace('\n', ' ').trim();
                    if (label.length() > 60) label = label.substring(0, 60);
                    out.append("[").append(nx).append(",").append(ny).append("] (").append(tag).append(") ").append(label).append('\n');
                    budget[0]--;
                }
            }
        }
        for (int i = 0; i < n.getChildCount() && budget[0] > 0; i++) {
            appendInteractiveMap(n.getChild(i), out, budget, depth + 1, sw, sh);
        }
    }

    private void appendLabels(AccessibilityNodeInfo n, StringBuilder out, int[] budget, int depth) {
        if (n == null || budget[0]-- <= 0 || depth >= 30 || isSecret(n) || out.length() > 5900)
            return;
        if (n.isVisibleToUser() && !n.isEditable()) {
            CharSequence value = n.getText();
            if (value == null || value.length() == 0) value = n.getContentDescription();
            if (value != null && value.length() > 0)
                out.append(value, 0, Math.min(1600, value.length())).append('\n');
        }
        for (int i = 0; i < n.getChildCount() && budget[0] > 0; i++)
            appendLabels(n.getChild(i), out, budget, depth + 1);
    }

    // ==================== DEVICE ACTION ENGINE ====================

    private MotionCue cue;

    private void indicate(float x, float y, float tx, float ty, int ms) {
        String pkg = lastPackage;
        ui.post(
                () -> {
                    if (instance != this
                            || !RiffBubbleService.running
                            || !enabledWindow
                            || !pkg.equals(lastPackage)) return;
                    try {
                        RiffBubbleService.glideBubbleTo(tx, ty, Math.max(170, Math.min(340, ms)));
                        if (cue == null) cue = new MotionCue(this);
                        cue.play(x, y, tx, ty, ms);
                    } catch (RuntimeException ignored) {
                    }
                });
    }

    private void indicate(AccessibilityNodeInfo node) {
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        if (!r.isEmpty()) indicate(r.centerX(), r.centerY(), r.centerX(), r.centerY(), 85);
    }

    void cancelCue() {
        ui.post(
                () -> {
                    if (cue != null) cue.clear();
                });
    }

    public boolean tapAt(int x, int y) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float cx = Math.max(2f, Math.min(dm.widthPixels - 2f, x));
        float cy = Math.max(2f, Math.min(dm.heightPixels - 2f, y));
        Path p = new Path();
        p.moveTo(cx, cy);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(p, 0, 75);
        indicate(cx, cy, cx, cy, 75);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    public boolean doubleTapAt(int x, int y) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int tx = x > 0 ? x : Math.round(dm.widthPixels * 0.5f);
        int ty = y > 0 ? y : Math.round(dm.heightPixels * 0.48f);
        boolean first = tapAt(tx, ty);
        try {
            Thread.sleep(85);
        } catch (InterruptedException ignored) {
        }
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
        GestureDescription g =
                new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(p, 0, 650))
                        .build();
        indicate(cx, cy, cx, cy, 650);
        return dispatchGestureSync(g);
    }

    private int[] realScreenSize() {
        try {
            android.view.WindowManager wm = (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
            if (wm != null) {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Rect b = wm.getMaximumWindowMetrics().getBounds();
                    if (b.width() > 0 && b.height() > 0) return new int[] {b.width(), b.height()};
                } else {
                    DisplayMetrics real = new DisplayMetrics();
                    wm.getDefaultDisplay().getRealMetrics(real);
                    if (real.widthPixels > 0 && real.heightPixels > 0)
                        return new int[] {real.widthPixels, real.heightPixels};
                }
            }
        } catch (Exception ignored) {
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return new int[] {dm.widthPixels, dm.heightPixels};
    }

    private float toScreenX(float v) {
        int w = realScreenSize()[0];
        float px = (v >= 0f && v <= 1000f) ? (v / 1000f) * w : v;
        return Math.max(1f, Math.min(w - 1f, px));
    }

    private float toScreenY(float v) {
        int h = realScreenSize()[1];
        float py = (v >= 0f && v <= 1000f) ? (v / 1000f) * h : v;
        return Math.max(1f, Math.min(h - 1f, py));
    }

    public boolean performTap(float x, float y) {
        if (x < 0 || y < 0) return false;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 70);
        indicate(x, y, x, y, 140);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    public boolean tapNormalized(float nx, float ny) {
        if (nx < 0 || ny < 0) return false;
        return performTap(toScreenX(nx), toScreenY(ny));
    }

    public boolean doubleTapNormalized(float nx, float ny) {
        if (nx < 0 || ny < 0) return false;
        float x = toScreenX(nx);
        float y = toScreenY(ny);
        Path p1 = new Path();
        p1.moveTo(x, y);
        Path p2 = new Path();
        p2.moveTo(x, y);
        GestureDescription g =
                new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(p1, 0, 55))
                        .addStroke(new GestureDescription.StrokeDescription(p2, 115, 55))
                        .build();
        indicate(x, y, x, y, 180);
        return dispatchGestureSync(g);
    }

    public boolean longPressNormalized(float nx, float ny) {
        if (nx < 0 || ny < 0) return false;
        float x = toScreenX(nx);
        float y = toScreenY(ny);
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription g =
                new GestureDescription.Builder()
                        .addStroke(new GestureDescription.StrokeDescription(p, 0, 620))
                        .build();
        indicate(x, y, x, y, 620);
        return dispatchGestureSync(g);
    }

    public boolean swipeNormalized(float nx1, float ny1, float nx2, float ny2) {
        if (nx1 < 0 || ny1 < 0 || nx2 < 0 || ny2 < 0) return false;
        float x1 = toScreenX(nx1);
        float y1 = toScreenY(ny1);
        float x2 = toScreenX(nx2);
        float y2 = toScreenY(ny2);
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 240);
        indicate(x1, y1, x2, y2, 240);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    /** Freehand stroke from normalized 0..1000 points ("x1,y1;x2,y2;...") for doodling/drawing. */
    public boolean drawPathNormalized(String pointsSpec) {
        if (pointsSpec == null || pointsSpec.trim().isEmpty()) return false;
        String[] pairs = pointsSpec.trim().split("[;|\\s]+");
        List<float[]> pts = new ArrayList<>();
        for (String pair : pairs) {
            if (pts.size() >= 40) break;
            String[] xy = pair.split(",");
            if (xy.length != 2) continue;
            try {
                float x = toScreenX(Float.parseFloat(xy[0].trim()));
                float y = toScreenY(Float.parseFloat(xy[1].trim()));
                pts.add(new float[] {x, y});
            } catch (NumberFormatException ignored) {
            }
        }
        if (pts.size() < 2) return false;
        Path path = new Path();
        float[] first = pts.get(0);
        float[] last = pts.get(pts.size() - 1);
        path.moveTo(first[0], first[1]);
        for (int i = 1; i < pts.size(); i++) {
            path.lineTo(pts.get(i)[0], pts.get(i)[1]);
        }
        int dur = Math.min(1400, Math.max(260, pts.size() * 65));
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, dur);
        indicate(first[0], first[1], last[0], last[1], dur);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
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
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 160);
        indicate(x, startY, x, endY, 160);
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
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 150);
        indicate(startX, y, endX, y, 150);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    private boolean dispatchGestureSync(GestureDescription gesture) {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicBoolean ok = new AtomicBoolean(false);
        boolean dispatched =
                dispatchGesture(
                        gesture,
                        new GestureResultCallback() {
                            @Override
                            public void onCompleted(GestureDescription gd) {
                                ok.set(true);
                                latch.countDown();
                            }

                            @Override
                            public void onCancelled(GestureDescription gd) {
                                latch.countDown();
                            }
                        },
                        null);
        if (!dispatched) return false;
        try {
            latch.await(2400, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        return ok.get();
    }

    public boolean performBack() {
        return performGlobalAction(GLOBAL_ACTION_BACK);
    }

    public boolean performHome() {
        return performGlobalAction(GLOBAL_ACTION_HOME);
    }

    public boolean performRecents() {
        return performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    /**
     * Finds and clicks any visible node matching text/contentDescription, with coordinate tap
     * fallback.
     */
    public boolean clickNodeByQuery(String query) {
        if (query == null || query.trim().isEmpty()) return false;
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return false;
        String q = query.trim().toLowerCase(Locale.ROOT);
        String clean = q.replaceAll("\\b(the|this|that|button|btn|tab|icon|video|song|option|link|item|card)\\b", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (clean.isEmpty()) clean = q;
        AccessibilityNodeInfo match = findNodeMatching(root, q, true);
        if (match == null && !clean.equals(q)) match = findNodeMatching(root, clean, true);
        if (match == null) match = findNodeMatching(root, clean, false);
        if (match == null) {
            String compact = clean.replaceAll("\\s+", "");
            if (compact.length() >= 2 && !compact.equals(clean)) match = findNodeMatching(root, compact, false);
        }
        if (match == null) return false;
        return clickNodeOrCenter(match);
    }

    private AccessibilityNodeInfo findNodeMatching(
            AccessibilityNodeInfo n, String q, boolean exact) {
        if (n == null || !n.isVisibleToUser()) return null;
        String txt =
                n.getText() == null ? "" : n.getText().toString().trim().toLowerCase(Locale.ROOT);
        String desc =
                n.getContentDescription() == null
                        ? ""
                        : n.getContentDescription().toString().trim().toLowerCase(Locale.ROOT);
        boolean hit =
                exact
                        ? (txt.equals(q) || desc.equals(q))
                        : ((!txt.isEmpty() && txt.contains(q))
                                || (!desc.isEmpty() && desc.contains(q)));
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
                if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    indicate(cur);
                    return true;
                }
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
        String desc =
                n.getContentDescription() == null
                        ? ""
                        : n.getContentDescription().toString().trim().toLowerCase(Locale.ROOT);
        String id =
                n.getViewIdResourceName() == null
                        ? ""
                        : n.getViewIdResourceName().toLowerCase(Locale.ROOT);
        boolean looksLike =
                (desc.equals("like")
                                || desc.startsWith("like ")
                                || desc.contains("like this video")
                                || desc.contains("like video")
                                || id.contains("like_button")
                                || id.contains("row_feed_button_like"))
                        && !desc.contains("unlike")
                        && !desc.contains("dislike")
                        && !desc.contains("liked");
        if (looksLike) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findLikeNode(n.getChild(i));
            if (f != null) return f;
        }
        return null;
    }

    private void collectFields(AccessibilityNodeInfo n, FormRequest request, List<AccessibilityNodeInfo> found, int depth) {
        if (n==null || depth>35 || found.size()>1 || !n.isVisibleToUser() || isSecret(n)) return;
        if (n.isEditable() && n.isEnabled()) {
            String hint = n.getHintText()==null ? "" : n.getHintText().toString();
            String desc = n.getContentDescription()==null ? "" : n.getContentDescription().toString();
            String id = n.getViewIdResourceName()==null ? "" : n.getViewIdResourceName().replaceFirst("^.*/","");
            String info = (hint+" "+desc+" "+id).toLowerCase(Locale.ROOT).replace('_',' ');
            if(!searchLabel(n) && !info.matches(".*(url|omnibox|search|browser|card|billing|account|password|login|payment|checkout|recipient|confirm|otp|upi).*")
                    && (request.matches(hint) || request.matches(desc) || request.matches(id))) found.add(n);
        }
        for(int i=0;i<n.getChildCount();i++) collectFields(n.getChild(i),request,found,depth+1);
    }

    AccessibilityNodeInfo emptyField(String pkg, FormRequest request) {
        if (!matches(pkg) || home(pkg) || checkRestrictedScreen(visibleLabels(),pkg)!=null) return null;
        AccessibilityNodeInfo root = getActiveAppRoot();
        if(root==null || !pkg.contentEquals(root.getPackageName()) || hasProtectedInput(root,new int[]{500},0)) return null;
        List<AccessibilityNodeInfo> found = new ArrayList<>();
        collectFields(root,request,found,0);
        if(found.size()!=1)return null;
        AccessibilityNodeInfo field=found.get(0);
        return field.isShowingHintText() || field.getText()==null || field.getText().length()==0 ? field : null;
    }

    boolean fillReviewed(String pkg, FormRequest request, AccessibilityNodeInfo original) {
        AccessibilityNodeInfo field=emptyField(pkg,request);
        if(field==null || !field.equals(original) || field.getWindowId()!=original.getWindowId()
                || !field.refresh() || isSecret(field) || !field.isVisibleToUser()
                || !field.isEditable() || !field.isEnabled() || !matches(pkg)
                || !pkg.contentEquals(field.getPackageName())
                || (!field.isShowingHintText() && field.getText()!=null && field.getText().length()!=0)) return false;
        Bundle value=new Bundle();
        value.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,request.value);
        boolean filled = field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,value);
        if (filled) indicate(field);
        return filled;
    }

    /** An in-memory target, never persisted or transmitted. Bind a card to the same
     * window, underlying editor and surrounding conversation before setting any text. */
    static final class ReplyTarget {
        final AccessibilityNodeInfo editor;
        final String pkg, subject, identity;
        ReplyTarget(String pkg, AccessibilityNodeInfo editor, String subject, String identity) {
            this.pkg = pkg;
            this.editor = editor;
            this.subject = subject;
            this.identity = identity;
        }
        boolean sameAs(ReplyTarget other) {
            return other != null && pkg.equals(other.pkg) && editor.equals(other.editor)
                    && editor.getWindowId() == other.editor.getWindowId()
                    && subject.equals(other.subject) && identity.equals(other.identity);
        }
    }

    private void collectFields(AccessibilityNodeInfo node, String pkg, List<AccessibilityNodeInfo> fields,
                               int[] budget, int depth) {
        if (node == null || depth > 34 || budget[0]-- <= 0 || isSecret(node)) return;
        if (node.isVisibleToUser() && node.isEnabled() && node.isEditable()
                && pkg.contentEquals(node.getPackageName()) && !searchLabel(node)) fields.add(node);
        for (int i = 0; i < node.getChildCount() && budget[0] > 0; i++)
            collectFields(node.getChild(i), pkg, fields, budget, depth+1);
    }

    ReplyTarget replyTarget(String pkg) {
        if (!matches(pkg) || home(pkg)) return null;
        boolean gmail = ScreenContext.GMAIL.equals(pkg);
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || !pkg.contentEquals(root.getPackageName()) ||
                hasProtectedInput(root, new int[]{650}, 0)) return null;
        List<AccessibilityNodeInfo> fields = new ArrayList<>();
        collectFields(root, pkg, fields, new int[]{650}, 0);
        String subject = "";
        AccessibilityNodeInfo editor = null;
        StringBuilder scope = new StringBuilder();
        for (AccessibilityNodeInfo n : fields) {
            String description = label(n);
            if (gmail && ScreenContext.mailSubject(description)) {
                if (!n.isShowingHintText() && n.getText() != null) subject = n.getText().toString().trim();
                continue;
            }
            if (gmail && !ScreenContext.mailBody(description)) {
                scope.append(n.getText()).append('\n');
                continue;
            }
            if (!gmail && !CHAT_APPS.contains(pkg) && !description.matches(
                    "(?su).*(?:message|chat_input|comment|reply|मैसेज|संदेश|જવાબ|મેસેજ|mensaje|responder|mensagem|رسالة|消息|メッセージ|답장|nachricht|сообщение).*")) continue;
            if (editor != null) return null;
            editor = n;
        }
        if (editor == null || !matches(pkg)) return null;
        String labels = visibleLabels();
        if (checkRestrictedScreen(labels, pkg) != null) return null;
        // The first visible lines usually hold the chat name. Keep them local only.
        scope.append(gmail ? labels : labels.split("\\n", 2)[0]);
        return new ReplyTarget(pkg, editor, subject, scope.toString());
    }

    private static boolean isEffectivelyEmpty(AccessibilityNodeInfo box) {
        if (box == null) return false;
        if (box.isShowingHintText()) return true;
        CharSequence cs = box.getText();
        if (cs == null) return true;
        String t = cs.toString().trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return true;
        return t.equals("message")
                || t.equals("type a message")
                || t.equals("message…")
                || t.equals("message...")
                || t.startsWith("add a comment")
                || t.startsWith("write a comment")
                || t.startsWith("write a reply")
                || t.equals("reply")
                || t.equals("search")
                || t.equals("follow up")
                || t.startsWith("ask anything")
                || t.startsWith("send a message");
    }

    boolean insertReply(ReplyTarget target, String text) {
        if (text == null || text.trim().isEmpty()) return false;
        if (target != null) {
            ReplyTarget fresh = replyTarget(target.pkg);
            if (fresh != null && fresh.editor != null) {
                AccessibilityNodeInfo field = fresh.editor;
                if (field.refresh()
                        && field.isEditable()
                        && !isSecret(field)
                        && !searchLabel(field)
                        && isEffectivelyEmpty(field)
                        && matches(target.pkg)) {
                    if (putText(field, text)) return true;
                }
            }
        }
        return typeText(text, false);
    }

    /** Insert text into any editable field (including search bars when allowSearch is true). */
    public boolean typeIntoAnyBox(String text, boolean submit) {
        if (text == null || text.trim().isEmpty()) return false;
        AccessibilityNodeInfo box = findEditable(getActiveAppRoot());
        if (box == null || isSecret(box) || !box.isEnabled()) return false;
        boolean ok = putText(box, text);
        if (ok && submit) {
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    box.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
                }
            } catch (Exception ignored) {}
        }
        return ok;
    }

    /** Insert a draft without the clipboard. The user decides whether to send. */
    public boolean typeText(String text, boolean submit) {
        if (ScreenContext.GMAIL.equals(lastPackage)) {
            ReplyTarget rt = replyTarget(lastPackage);
            if (rt != null && rt.editor != null && putText(rt.editor, text)) return true;
        }
        AccessibilityNodeInfo box = findEditable(getActiveAppRoot());
        if (box == null || isSecret(box) || !box.isEnabled() || text == null)
            return false;
        if (searchLabel(box) && !submit) return false;
        if (!submit && !isEffectivelyEmpty(box)) return false;
        boolean ok = putText(box, text);
        if (ok && submit) {
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    box.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
                }
            } catch (Exception ignored) {}
        }
        return ok;
    }

    private boolean putText(AccessibilityNodeInfo box, String text) {
        if (!matches(lastPackage)
                || !lastPackage.contentEquals(box.getPackageName())
                || isSecret(box)) return false;
        String target = lastPackage;
        if (!box.isEnabled()
                || !box.isVisibleToUser()
                || (!box.isEditable()
                        && !box.getActionList()
                                .contains(
                                        AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)))
            return false;
        String original = box.isShowingHintText() || box.getText() == null ? "" : box.getText().toString();
        box.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        if (!box.refresh()
                || isSecret(box)
                || !matches(target)
                || !target.contentEquals(box.getPackageName())
                || !original.equals(box.isShowingHintText() || box.getText() == null ? "" : box.getText().toString())) return false;
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        if (!box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false;
        String targetLower = text.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < 4; i++) {
            android.os.SystemClock.sleep(60);
            if (box.refresh()) {
                String current = box.getText() == null ? "" : box.getText().toString().trim();
                String curLower = current.toLowerCase(Locale.ROOT);
                if (text.contentEquals(current)
                        || (!targetLower.isEmpty() && (curLower.contains(targetLower) || targetLower.contains(curLower) && curLower.length() >= 3))) {
                    indicate(box);
                    return true;
                }
            }
        }
        // ACTION_SET_TEXT succeeded on an editable node; allow IME enter even if Omnibox reformatted hint.
        indicate(box);
        return true;
    }

    private AccessibilityNodeInfo searchNode(
            AccessibilityNodeInfo n, boolean editor, int[] budget) {
        if (n == null || budget[0]-- < 0 || isSecret(n)) return null;
        if (n.isVisibleToUser() && n.isEnabled() && searchLabel(n)) {
            boolean writable =
                    n.isEditable()
                            || n.getActionList()
                                    .contains(
                                            AccessibilityNodeInfo.AccessibilityAction
                                                    .ACTION_SET_TEXT);
            if (writable == editor
                    && (editor
                            || n.isClickable()
                            || String.valueOf(n.getText())
                                    .matches("(?i)search( with Meta AI)?|search jobs|खोजें")))
                return n;
        }
        for (int i = 0; i < n.getChildCount() && budget[0] > 0; i++) {
            AccessibilityNodeInfo res = searchNode(n.getChild(i), editor, budget);
            if (res != null) return res;
        }
        return null;
    }

    String targetApp(String label) {
        if (label.isEmpty()) return lastPackage;
        String known = APP_ALIASES.get(label);
        if (known != null) return known;
        String match = null;
        PackageManager pm = getPackageManager();
        for (ResolveInfo row :
                pm.queryIntentActivities(
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            if (row.activityInfo == null
                    || !label.equalsIgnoreCase(String.valueOf(row.loadLabel(pm)).trim())) continue;
            if (match != null && !match.equals(row.activityInfo.packageName)) return null;
            match = row.activityInfo.packageName;
        }
        return match;
    }

    boolean launchTarget(String pkg) {
        if (pkg == null || home(pkg) || !allowed(pkg) || checkRestrictedScreen("", pkg) != null)
            return false;
        try {
            Intent action = getPackageManager().getLaunchIntentForPackage(pkg);
            if (action == null) return false;
            startActivity(action.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String plain(AccessibilityNodeInfo n) {
        CharSequence t = n.getText();
        if (t == null || t.length() == 0) t = n.getContentDescription();
        return t == null ? "" : t.toString().replaceAll("\\s+", " ").trim();
    }

    private void collectControls(
            AccessibilityNodeInfo n,
            String query,
            int[] remaining,
            List<AccessibilityNodeInfo> found) {
        collectControls(n, query, false, remaining, found);
    }

    private void collectControls(
            AccessibilityNodeInfo n,
            String query,
            boolean partial,
            int[] remaining,
            List<AccessibilityNodeInfo> found) {
        if (n == null || remaining[0]-- <= 0 || isSecret(n) || found.size() > 12) return;
        if (n.isVisibleToUser() && n.isEnabled()) {
            String label = plain(n);
            if (!label.isEmpty()) {
                boolean match = partial
                        ? label.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT))
                        : query.equalsIgnoreCase(label);
                if (match) found.add(n);
            }
        }
        for (int i = 0; i < n.getChildCount() && remaining[0] > 0; i++)
            collectControls(n.getChild(i), query, partial, remaining, found);
    }

    String navigate(String pkg, String name, java.util.function.BooleanSupplier live) {
        if (!matches(pkg) || home(pkg) || !live.getAsBoolean() || !TaskPlan.safeLabel(name))
            return "Choose a non-sensitive navigation button.";
        AccessibilityNodeInfo root = getActiveAppRoot();
        String cleanName = name.trim()
                .replaceAll("(?i)\\b(the|this|that|button|btn|tab|icon|video|song|option|link|item|card)\\b", " ")
                .replaceAll("\\s+", " ")
                .trim();
        if (cleanName.isEmpty()) cleanName = name.trim();
        List<AccessibilityNodeInfo> hits = new ArrayList<>();
        collectControls(root, name.trim(), false, new int[] {380}, hits);
        boolean usedPartial = false;
        if (hits.isEmpty() && !cleanName.equalsIgnoreCase(name.trim())) {
            collectControls(root, cleanName, false, new int[] {380}, hits);
            usedPartial = !hits.isEmpty();
        }
        if (hits.isEmpty() && cleanName.length() >= 2) {
            collectControls(root, cleanName, true, new int[] {380}, hits);
            usedPartial = !hits.isEmpty();
        }
        if (hits.isEmpty()) {
            String compact = cleanName.replaceAll("\\s+", "");
            if (compact.length() >= 2 && !compact.equalsIgnoreCase(cleanName)) {
                collectControls(root, compact, true, new int[] {380}, hits);
                usedPartial = !hits.isEmpty();
            }
        }
        if (hits.isEmpty()) return "";
        for (AccessibilityNodeInfo hit : hits) {
            AccessibilityNodeInfo n = hit;
            for (int i = 0; i < 6 && n != null; i++, n = n.getParent()) {
                if (!n.isClickable()) continue;
                String desc = plain(n);
                if (!usedPartial && !desc.equalsIgnoreCase(name) && !desc.equalsIgnoreCase(cleanName) && !desc.isEmpty()) break;
                String id = String.valueOf(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
                if (id.matches(
                        ".*(cart|checkout|confirm|send|post_button|subscribe_button|payment|pay_button|delete|order|permission).*"))
                    break;
                if (!pkg.contentEquals(n.getPackageName())
                        || !n.isEnabled()
                        || !n.isVisibleToUser()
                        || isSecret(n)) break;
                if (live.getAsBoolean()
                        && matches(pkg)
                        && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    indicate(n);
                    return "Tapped “" + cleanName + "”.";
                }
                break;
            }
            if (live.getAsBoolean() && matches(pkg) && hit.isVisibleToUser() && !isSecret(hit)) {
                android.graphics.Rect r = new android.graphics.Rect();
                hit.getBoundsInScreen(r);
                if (!r.isEmpty() && tapAt(r.centerX(), r.centerY())) {
                    indicate(hit);
                    return "Tapped “" + cleanName + "”.";
                }
            }
        }
        return "";
    }

    private AccessibilityNodeInfo safeNamedTarget(String pkg, String name) {
        if (!TaskPlan.safeLabel(name) || home(pkg) || !matches(pkg)) return null;
        List<AccessibilityNodeInfo> hits = new ArrayList<>();
        collectControls(getActiveAppRoot(), name, new int[] {460}, hits);
        if (hits.size() != 1) return null;
        AccessibilityNodeInfo target = hits.get(0), cur = target;
        for (int i = 0; i < 3 && cur != null; i++, cur = cur.getParent()) {
            if (isSecret(cur)
                    || cur.isEditable()
                    || !cur.isEnabled()
                    || !cur.isVisibleToUser()
                    || !pkg.contentEquals(cur.getPackageName())) return null;
            String desc = plain(cur);
            if (!desc.isEmpty() && !TaskPlan.safeLabel(desc)) return null;
            String id = String.valueOf(cur.getViewIdResourceName()).toLowerCase(Locale.ROOT);
            if (id.matches(
                    ".*(checkout|confirm|send|payment|order|delete|permission|share|transfer|account|billing|security|action_buy|cart).*"))
                return null;
        }
        return target;
    }

    String namedGesture(
            String pkg, String from, String to, java.util.function.BooleanSupplier live) {
        String fail = "I need unique, visible labels away from sensitive controls.";
        if (!live.getAsBoolean() || checkRestrictedScreen(visibleLabels(), pkg) != null)
            return fail;
        AccessibilityNodeInfo first = safeNamedTarget(pkg, from);
        if (first == null || !first.refresh()) return fail;
        Rect start = new Rect();
        first.getBoundsInScreen(start);
        if (start.isEmpty()) return fail;
        if (to == null) {
            if (!live.getAsBoolean() || !matches(pkg)) return fail;
            boolean done =
                    first.isLongClickable()
                            ? first.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
                            : longPressAt(start.centerX(), start.centerY());
            if (done && first.isLongClickable()) indicate(first);
            return done ? "Long pressed “" + from + "”." : "Long press interrupted.";
        }
        AccessibilityNodeInfo end = safeNamedTarget(pkg, to);
        if (end == null || !end.refresh()) return fail;
        Rect dest = new Rect();
        end.getBoundsInScreen(dest);
        if (dest.isEmpty()
                || Rect.intersects(start, dest)
                || !live.getAsBoolean()
                || !matches(pkg)
                || !start.equals(pointTo(pkg, from))
                || !dest.equals(pointTo(pkg, to))
                || !live.getAsBoolean()) return fail;
        return dragFromTo(start.centerX(), start.centerY(), dest.centerX(), dest.centerY(), 615)
                ? "Dragged “" + from + "” to “" + to + "”. Check the result."
                : "Drag interrupted.";
    }

    private void collectPosts(
            AccessibilityNodeInfo n, List<AccessibilityNodeInfo> hits, int[] budget) {
        if (n == null || budget[0]-- <= 0 || isSecret(n)) return;
        if (n.isEnabled() && n.isVisibleToUser() && !n.isEditable()) {
            String desc = label(n);
            if (desc.matches(
                            "(?s).*(?:media_grid_item|search_result_media|photo by |video by |reel"
                                + " by |post by |grid_media_thumbnail).*")
                    && !desc.matches(
                            "(?s).*(sponsored|promoted|advertisement|buy now|shop now|follow"
                                + " button).*"))
                hits.add(n);
        }
        for (int i = 0; i < n.getChildCount() && budget[0] > 0; i++)
            collectPosts(n.getChild(i), hits, budget);
    }

    private AccessibilityNodeInfo resultNode(TaskPlan t, String pkg) {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || !pkg.contentEquals(root.getPackageName())) return null;
        AccessibilityNodeInfo box = searchNode(root, true, new int[] {320});
        boolean chat = t.goal == TaskPlan.Goal.DRAFT;
        if (box == null || !plain(box).equalsIgnoreCase(t.query)) return null;
        List<AccessibilityNodeInfo> hits = new ArrayList<>();
        if (chat) collectControls(root, t.query, new int[] {650}, hits);
        else collectPosts(root, hits, new int[] {650});
        Rect input = new Rect();
        box.getBoundsInScreen(input);
        Rect best = new Rect();
        AccessibilityNodeInfo result = null;
        for (AccessibilityNodeInfo n : hits) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (r.isEmpty()
                    || r.top < input.bottom
                    || n.isEditable()
                    || !pkg.contentEquals(n.getPackageName())) continue;
            if (chat) {
                String id = String.valueOf(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
                if (!id.matches(
                        ".*(contact_name|conversation.*name|contact_row|chat_name|conversations_row_contact|name_text).*"))
                    continue;
                if (result != null) return null;
            } else if (result != null
                    && (r.top > best.top || (r.top == best.top && r.left >= best.left))) continue;
            result = n;
            best.set(r);
        }
        return result;
    }

    boolean verifiedChat(String pkg, String name) {
        if (!TaskPlan.WA.equals(pkg) || !matches(pkg)) return false;
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null
                || findEditable(root) == null
                || searchNode(root, true, new int[] {200}) != null) return false;
        List<AccessibilityNodeInfo> hits = new ArrayList<>();
        collectControls(root, name, new int[] {450}, hits);
        int count = 0;
        for (AccessibilityNodeInfo n : hits) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            if (!n.isEditable()
                    && !r.isEmpty()
                    && r.centerY() < getResources().getDisplayMetrics().heightPixels * .21f)
                count++;
        }
        return count == 1 && checkRestrictedScreen(visibleLabels(), pkg) == null;
    }

    boolean openSearchResult(TaskPlan t, String pkg, java.util.function.BooleanSupplier live) {
        boolean chat = t.goal == TaskPlan.Goal.DRAFT;
        if (!(chat ? TaskPlan.WA : TaskPlan.IG).equals(pkg)) return false;
        Rect prior = new Rect();
        String previous = "";
        for (int pass = 0; pass < 16 && live.getAsBoolean() && matches(pkg); pass++) {
            android.os.SystemClock.sleep(185);
            if (!live.getAsBoolean()
                    || !matches(pkg)
                    || checkRestrictedScreen(visibleLabels(), pkg) != null) return false;
            AccessibilityNodeInfo n = resultNode(t, pkg);
            if (n == null) {
                prior.setEmpty();
                continue;
            }
            Rect loc = new Rect();
            n.getBoundsInScreen(loc);
            String signature = label(n);
            if (!loc.equals(prior) || !signature.equals(previous)) {
                prior.set(loc);
                previous = signature;
                continue;
            }
            for (int depth = 0; depth < 4 && n != null; depth++, n = n.getParent()) {
                if (!n.isClickable()) continue;
                if (!n.refresh()
                        || !pkg.contentEquals(n.getPackageName())
                        || !n.isEnabled()
                        || !n.isVisibleToUser()
                        || isSecret(n)
                        || n.isEditable()
                        || label(n).matches(
                                        "(?s).*(?:send_button|call_button|video_call|add_contact|payment|sponsored|subscribe|follow_button|promoted).*"))
                    return false;
                Rect row = new Rect();
                n.getBoundsInScreen(row);
                if (!row.contains(loc.centerX(), loc.centerY())
                        || row.height() > getResources().getDisplayMetrics().heightPixels * .65f)
                    return false;
                if (!live.getAsBoolean()
                        || !matches(pkg)
                        || !n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false;
                indicate(n);
                return true;
            }
            return false;
        }
        return false;
    }

    boolean verifyResult(TaskPlan t, String pkg, java.util.function.BooleanSupplier live) {
        for (int i = 0; i < 14 && live.getAsBoolean() && matches(pkg); i++) {
            android.os.SystemClock.sleep(175);
            if (!live.getAsBoolean() || !matches(pkg)) return false;
            if (t.goal == TaskPlan.Goal.DRAFT) {
                if (verifiedChat(pkg, t.query) && readVisibleChat().startsWith("VISIBLE_CHAT_ONLY"))
                    return true;
            } else {
                String page = visibleLabels().toLowerCase(Locale.ROOT);
                if (searchNode(getActiveAppRoot(), true, new int[] {220}) == null
                        && checkRestrictedScreen(page, pkg) == null
                        && page.contains("comment")
                        && (page.contains("share") || page.contains("save"))
                        && !page.contains("sponsored")) return true;
            }
        }
        return false;
    }

    Rect pointTo(String pkg, String name) {
        if (name.isEmpty() || !matches(pkg)) return null;
        List<AccessibilityNodeInfo> hit = new ArrayList<>();
        collectControls(getActiveAppRoot(), name, new int[] {350}, hit);
        if (hit.size() != 1 || !pkg.contentEquals(hit.get(0).getPackageName())) return null;
        Rect bounds = new Rect();
        hit.get(0).getBoundsInScreen(bounds);
        return bounds.isEmpty() ? null : bounds;
    }

    // No arbitrary taps. Only the exact, enabled Add control inside one bounded priced product
    // card.
    private static final class Product {
        final String details;
        final AccessibilityNodeInfo button;

        Product(String text, AccessibilityNodeInfo node) {
            details = text;
            button = node;
        }
    }

    private List<Product> products(String query) {
        List<Product> out = new ArrayList<>();
        if (!matches(TaskPlan.BLINKIT)) return out;
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return out;
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        List<AccessibilityNodeInfo> buttons = new ArrayList<>();
        collectControls(root, "add", new int[] {440}, buttons);
        for (AccessibilityNodeInfo child : buttons) {
            AccessibilityNodeInfo button = null;
            AccessibilityNodeInfo row = child;
            for (int i = 0; i < 7 && row != null; i++, row = row.getParent()) {
                if (!TaskPlan.BLINKIT.contentEquals(row.getPackageName())
                        || isSecret(row)
                        || !row.isVisibleToUser()
                        || !row.isEnabled()) break;
                Rect r = new Rect();
                row.getBoundsInScreen(r);
                if (r.isEmpty() || r.height() > screen.height() * .56) break;
                if (button == null
                        && i < 3
                        && row.isClickable()
                        && r.width() < screen.width() * .54
                        && r.height() < screen.height() * .15) button = row;
                if (button == null) continue;
                StringBuilder raw = new StringBuilder();
                int[] limit = {60};
                appendLabels(row, raw, limit, 0);
                if (limit[0] <= 0) break;
                String info = raw.toString().replaceAll("\\s+", " ").trim();
                if (info.length() > 200) break;
                if (!TaskPlan.matchesProduct(query, info)) continue;
                List<AccessibilityNodeInfo> verify = new ArrayList<>();
                collectControls(row, "add", new int[] {65}, verify);
                if (verify.size() != 1) break;
                if (button != child
                        && !plain(button).isEmpty()
                        && !"add".equalsIgnoreCase(plain(button))) break;
                out.add(new Product(info, button));
                break;
            }
        }
        return out;
    }

    List<String> reviewProducts(String query) {
        List<String> cards = new ArrayList<>();
        Set<String> duplicates = new HashSet<>();
        for (Product item : products(query)) {
            if (cards.contains(item.details)) duplicates.add(item.details);
            else cards.add(item.details);
        }
        cards.removeAll(duplicates);
        return new ArrayList<>(cards.subList(0, Math.min(cards.size(), 4)));
    }

    String addReviewed(String query, String choice, java.util.function.BooleanSupplier live) {
        String pkg = TaskPlan.BLINKIT;
        if (!live.getAsBoolean()
                || !matches(pkg)
                || checkRestrictedScreen(visibleLabels(), pkg) != null)
            return "Screen changed. Nothing added.";
        Product match = null;
        for (Product item : products(query)) {
            if (!item.details.equals(choice)) continue;
            if (match != null) return "More than one match. Please select the product in Blinkit.";
            match = item;
        }
        if (match == null
                || !live.getAsBoolean()
                || !matches(pkg)
                || !match.button.refresh()
                || !match.button.isVisibleToUser()
                || !match.button.isEnabled()
                || !match.button.isClickable()
                || (!plain(match.button).isEmpty() && !"add".equalsIgnoreCase(plain(match.button))))
            return "The item or price changed. Nothing added.";
        if (!live.getAsBoolean() || !match.button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            return "Add was unavailable. Review the item in Blinkit.";
        indicate(match.button);
        // Quantity sheets and replacements are not proof an item reached the cart. Do not retry.
        for (int i = 0; i < 6 && live.getAsBoolean() && matches(pkg); i++) {
            android.os.SystemClock.sleep(200);
            if (!matches(pkg)) break;
            String current = visibleLabels().toLowerCase(Locale.ROOT);
            if (current.contains("added to cart") || current.contains("item added to bag"))
                return "Blinkit reported an item added. Review your cart. No order placed.";
        }
        return "Tapped Add once. Check quantity or variant in Blinkit. Cart change unconfirmed. No"
                + " order placed.";
    }

    String search(String query, String pkg) {
        return search(query, pkg, () -> true);
    }

    String search(String query, String pkg, java.util.function.BooleanSupplier live) {
        if (query.isEmpty() || query.length() > 220) return "Enter a short query.";
        boolean clicked = false;
        for (int i = 0; i < 16 && live.getAsBoolean() && matches(pkg); i++) {
            AccessibilityNodeInfo root = getActiveAppRoot();
            AccessibilityNodeInfo box = searchNode(root, true, new int[] {220});
            if (box != null) {
                if (checkRestrictedScreen(visibleLabels(), pkg) != null)
                    return "Search paused on a sensitive screen.";
                if (!live.getAsBoolean() || !matches(pkg) || !putText(box, query))
                    return "I couldn’t verify the search text. Check the field before submitting.";
                boolean sent =
                        Build.VERSION.SDK_INT >= 30
                                && matches(pkg)
                                && live.getAsBoolean()
                                && box.performAction(
                                        AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER
                                                .getId());
                return sent
                        ? "Submitted search for “" + query + "”."
                        : "Entered “" + query + "”. Review the suggestions or press Search.";
            }
            if (!clicked) {
                AccessibilityNodeInfo hint = searchNode(root, false, new int[] {220});
                if (hint != null && live.getAsBoolean() && matches(pkg)) {
                    AccessibilityNodeInfo target = hint;
                    for (int k = 0; k < 3 && target != null; k++, target = target.getParent()) {
                        if (!target.isClickable()) continue;
                        if (target.isEnabled()
                                && target.isVisibleToUser()
                                && pkg.contentEquals(target.getPackageName())
                                && (target == hint
                                        || plain(target).isEmpty()
                                        || searchLabel(target))) {
                            clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                            if (clicked) indicate(target);
                        }
                        break;
                    }
                }
            }
            android.os.SystemClock.sleep(140);
        }
        return null;
    }

    boolean openFeed(boolean shorts, java.util.function.BooleanSupplier live) {
        String target = shorts ? "com.google.android.youtube" : "com.instagram.android";
        if (disabledPackages.contains(target) || !live.getAsBoolean()) return false;
        if (!matches(target)) {
            try {
                startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(shorts ? "https://www.youtube.com/shorts/" : "https://www.instagram.com/reels/"))
                        .setPackage(target).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException missing) {
                if (!live.getAsBoolean() || !openAppByName(shorts ? "youtube" : "instagram")) return false;
            }
        }
        for (int i = 0; i < 14 && live.getAsBoolean(); i++) {
            if (matches(target)) {
                AccessibilityNodeInfo n =
                        findTab(getActiveAppRoot(), shorts ? "shorts" : "reels", new int[] {300});
                if (n != null && live.getAsBoolean() && matches(target))
                    return n.isSelected() || clickNodeOrCenter(n);
            }
            android.os.SystemClock.sleep(175);
        }
        return false;
    }

    private AccessibilityNodeInfo findTab(AccessibilityNodeInfo n, String tab, int[] budget) {
        if (n == null || budget[0]-- <= 0) return null;
        if (n.isVisibleToUser()
                && (String.valueOf(n.getContentDescription())
                                .toLowerCase(Locale.ROOT)
                                .matches(tab + "( tab|,? tab [0-9].*)?")
                        || tab.equalsIgnoreCase(String.valueOf(n.getText()))
                        || label(n).matches(tab.equals("reels")
                            ? "(?s).*(clips_tab|reels_tab|रील्स|રીલ્સ|ريلز).*"
                            : "(?s).*(shorts_tab|शॉर्ट्स|શોર્ટ્સ|شورتس).*"))) {
            Rect bounds = new Rect();
            n.getBoundsInScreen(bounds);
            if (n.isSelected()
                    || bounds.centerY() > getResources().getDisplayMetrics().heightPixels * .6)
                return n;
        }
        for (int i = 0; i < n.getChildCount() && budget[0] > 0; i++) {
            AccessibilityNodeInfo v = findTab(n.getChild(i), tab, budget);
            if (v != null) return v;
        }
        return null;
    }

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
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(
                        path, 0, Math.max(180L, Math.min(900L, durationMs)));
        GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
        indicate(sx, sy, ex, ey, (int) Math.min(900L, Math.max(180L, durationMs)));
        return dispatchGestureSync(gesture);
    }

    /**
     * Smart form-field filler: matches a visible input field by label/hint/desc/id and fills value
     * (blocks sensitive password/OTP/card fields).
     */
    public boolean fillFieldByLabel(String fieldLabel, String value) {
        if (fieldLabel == null || value == null) return false;
        String lbl = fieldLabel.trim().toLowerCase(Locale.ROOT);
        if (lbl.contains("password")
                || lbl.contains("otp")
                || lbl.contains("pin")
                || lbl.contains("cvv")
                || lbl.contains("card")) {
            return false;
        }
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return false;
        List<AccessibilityNodeInfo> edits = new ArrayList<>();
        collectEditableNodes(root, edits);
        AccessibilityNodeInfo best = null;
        for (AccessibilityNodeInfo ed : edits) {
            if (ed.isPassword()) continue;
            String hint =
                    Build.VERSION.SDK_INT >= 26 && ed.getHintText() != null
                            ? ed.getHintText().toString().toLowerCase(Locale.ROOT)
                            : "";
            String desc =
                    ed.getContentDescription() != null
                            ? ed.getContentDescription().toString().toLowerCase(Locale.ROOT)
                            : "";
            String id =
                    ed.getViewIdResourceName() != null
                            ? ed.getViewIdResourceName().toLowerCase(Locale.ROOT)
                            : "";
            String txt =
                    ed.getText() != null ? ed.getText().toString().toLowerCase(Locale.ROOT) : "";
            if (hint.contains(lbl) || desc.contains(lbl) || id.contains(lbl) || txt.contains(lbl)) {
                best = ed;
                break;
            }
        }
        if (best == null && !edits.isEmpty()) {
            // Try clicking label text first to focus the adjacent input
            if (clickNodeByQuery(lbl)) {
                try {
                    Thread.sleep(240);
                } catch (InterruptedException ignored) {
                }
                root = getActiveAppRoot();
                if (root != null) best = findEditable(root);
            }
        }
        if (best == null || best.isPassword()) return false;
        best.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        best.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        return !isSecret(best) && best.isShowingHintText() && putText(best, value);
    }

    private void collectEditableNodes(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        if (n == null || !n.isVisibleToUser()) return;
        String cls = n.getClassName() == null ? "" : n.getClassName().toString();
        if (n.isEditable() || cls.contains("EditText")) out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) collectEditableNodes(n.getChild(i), out);
    }

    /** Launches any installed app by alias, display name, or Hinglish phrase. */
    String openVerified(String name) {
        String target = APP_ALIASES.get(name);
        if (!openAppByName(name))
            return "Couldn’t open “" + name + "”. Make sure it’s installed and added in Riffli → Apps tab, then try again.";
        if (target != null) {
            for (int i = 0; i < 9; i++) {
                AccessibilityNodeInfo top = getActiveAppRoot();
                if (top != null
                        && top.getPackageName() != null
                        && target.contentEquals(top.getPackageName()))
                    return "Opened " + name + ".";
                android.os.SystemClock.sleep(90);
            }
        }
        return "Launch requested for " + name + ".";
    }

    public boolean openAppByName(String rawName) {
        if (rawName == null || rawName.trim().isEmpty()) return false;
        String q =
                rawName.trim()
                        .toLowerCase(Locale.ROOT)
                        .replaceAll(
                                "\\b(mere|mare|mera|my|phone|mobile|device|mai|mein|me|se|pe|ko|app|application|open|khol|kholo|kar|karo|chalu|launch|start|please|plz|es|esa|ye|yeh|the|in|on)\\b",
                                " ")
                        .replaceAll("\\s+", " ")
                        .trim();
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
            } catch (Exception ignored) {
            }
        }
        if (q.equals("settings") || q.equals("setting")) {
            try {
                Intent st = new Intent(Settings.ACTION_SETTINGS);
                st.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(st);
                return true;
            } catch (Exception ignored) {
            }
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
        // Scan all installed launchable apps by exact app label
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);

        String qNorm = q.replaceAll("[^a-z0-9]", "");
        String fuzzyPkg = null;
        int fuzzyHits = 0;
        for (ResolveInfo ri : apps) {
            String label = ri.loadLabel(pm).toString().trim().toLowerCase(Locale.ROOT);
            String lNorm = label.replaceAll("[^a-z0-9]", "");
            if (label.equals(q) || (!qNorm.isEmpty() && lNorm.equals(qNorm))) {
                Intent launch = pm.getLaunchIntentForPackage(ri.activityInfo.packageName);
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(launch);
                    return true;
                }
            }
            if (qNorm.length() >= 3 && (lNorm.startsWith(qNorm) || lNorm.contains(qNorm) || qNorm.contains(lNorm))) {
                fuzzyPkg = ri.activityInfo.packageName;
                fuzzyHits++;
            }
        }
        if (fuzzyHits == 1 && fuzzyPkg != null) {
            Intent launch = pm.getLaunchIntentForPackage(fuzzyPkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                return true;
            }
        }
        return false;
    }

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

    /**
     * Searches YouTube directly (autoPlay=true plays the first video; autoPlay=false stays on
     * search results).
     */
    public boolean searchYouTube(String query, boolean autoPlay) {
        String cleanQuery =
                (query == null || query.trim().isEmpty()) ? "trending hit songs" : query.trim();
        try {
            Intent ytSearch = new Intent(Intent.ACTION_SEARCH);
            ytSearch.setPackage("com.google.android.youtube");
            ytSearch.putExtra("query", cleanQuery);
            ytSearch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(ytSearch);
        } catch (Exception e) {
            try {
                Intent webYt =
                        new Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(
                                        "https://www.youtube.com/results?search_query="
                                                + Uri.encode(cleanQuery)));
                webYt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(webYt);
            } catch (Exception ignored) {
                return false;
            }
        }
        if (!autoPlay) return true;
        try {
            Thread.sleep(2100);
        } catch (InterruptedException ignored) {
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root != null) {
            AccessibilityNodeInfo videoNode = findFirstYouTubeVideo(root, dm.heightPixels);
            if (videoNode != null && clickNodeOrCenter(videoNode)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Searches YouTube directly for a song/video query and taps the first playable video result!
     */
    public boolean playOnYouTube(String query) {
        return searchYouTube(query, true);
    }

    /**
     * Plays a song, artist, or playlist directly inside Spotify using Android's native
     * MEDIA_PLAY_FROM_SEARCH intent with search fallback.
     */
    public boolean playOnSpotify(String query) {
        String cleanQuery = (query == null || query.trim().isEmpty()) ? "top hits" : query.trim();
        try {
            Intent sp =
                    new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
            sp.setPackage("com.spotify.music");
            sp.putExtra(android.app.SearchManager.QUERY, cleanQuery);
            sp.putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*");
            sp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(sp);
            return true;
        } catch (Exception e) {
            try {
                Intent uri =
                        new Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("spotify:search:" + Uri.encode(cleanQuery)));
                uri.setPackage("com.spotify.music");
                uri.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(uri);
                try {
                    Thread.sleep(1800);
                } catch (InterruptedException ignored) {
                }
                DisplayMetrics dm = getResources().getDisplayMetrics();
                tapAt(Math.round(dm.widthPixels * 0.5f), Math.round(dm.heightPixels * 0.30f));
                return true;
            } catch (Exception ignored) {
                return openUrlInBrowser(
                        "https://open.spotify.com/search/" + Uri.encode(cleanQuery));
            }
        }
    }

    /**
     * Opens a website or smart site shortcut (e.g. "google play console", "github.com", "youtube
     * studio") directly in Chrome or default browser.
     */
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
            if (!url.equals(Commands.uniqueUrl(url))) return false;
            if (disabledPackages.contains("com.android.chrome")) throw new IllegalStateException();
            Intent chrome = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            chrome.setPackage("com.android.chrome");
            chrome.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(chrome);
            return true;
        } catch (Exception e) {
            try {
                // Resolve the default browser on a neutral host so an app link cannot
                // silently launch the social app when the user explicitly asked for web.
                Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.org/"))
                        .addCategory(Intent.CATEGORY_BROWSABLE);
                android.content.ComponentName browser = probe.resolveActivity(getPackageManager());
                if (browser == null || "android".equals(browser.getPackageName())
                        || disabledPackages.contains(browser.getPackageName())) return false;
                Intent any = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(browser.getPackageName());
                any.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(any);
                return true;
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    /** Request an ephemeral Chrome Custom Tab. Never fall back to regular browsing. */
    public boolean openUrlInChromeIncognito(String rawUrl) {
        String pkg = "com.android.chrome";
        try {
            if (rawUrl == null
                    || !rawUrl.equals(Commands.uniqueUrl(rawUrl))
                    || !androidx.browser.customtabs.CustomTabsClient.isEphemeralBrowsingSupported(
                            this, pkg)) return false;
            androidx.browser.customtabs.CustomTabsIntent tab =
                    new androidx.browser.customtabs.CustomTabsIntent.Builder()
                            .setEphemeralBrowsingEnabled(true)
                            .build();
            tab.intent
                    .setPackage(pkg)
                    .addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            tab.launchUrl(this, Uri.parse(rawUrl));
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    boolean openTool(boolean timer, String value) {
        try {
            Intent intent =
                    timer
                            ? new Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                                    .putExtra(
                                            android.provider.AlarmClock.EXTRA_LENGTH,
                                            Integer.parseInt(value))
                                    .putExtra(
                                            android.provider.AlarmClock.EXTRA_MESSAGE,
                                            "Riffli timer")
                                    .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                            : new Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("geo:0,0?q=" + Uri.encode(value)));
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    boolean setAlarm(String hhmm) {
        try {
            String[] parts = hhmm.split(":");
            int hr = Integer.parseInt(parts[0]);
            int min = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            Intent intent =
                    new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                            .putExtra(android.provider.AlarmClock.EXTRA_HOUR, hr)
                            .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, min)
                            .putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, "Riffli alarm")
                            .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    boolean addCalendarEvent(String title) {
        try {
            Intent intent =
                    new Intent(Intent.ACTION_INSERT)
                            .setData(android.provider.CalendarContract.Events.CONTENT_URI)
                            .putExtra(
                                    android.provider.CalendarContract.Events.TITLE,
                                    title.isEmpty() ? "Riffli Event" : title)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    boolean openSettingsPage(String query) {
        try {
            String q = query.toLowerCase(Locale.ROOT);
            String action = Settings.ACTION_SETTINGS;
            if (q.contains("wifi") || q.contains("wi-fi")) action = Settings.ACTION_WIFI_SETTINGS;
            else if (q.contains("bluetooth")) action = Settings.ACTION_BLUETOOTH_SETTINGS;
            else if (q.contains("battery"))
                action = Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS;
            else if (q.contains("display") || q.contains("brightness"))
                action = Settings.ACTION_DISPLAY_SETTINGS;
            else if (q.contains("sound") || q.contains("volume"))
                action = Settings.ACTION_SOUND_SETTINGS;
            else if (q.contains("location")) action = Settings.ACTION_LOCATION_SOURCE_SETTINGS;
            else if (q.contains("app")) action = Settings.ACTION_APPLICATION_SETTINGS;
            startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    boolean dialNumber(String number) {
        try {
            startActivity(
                    new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    public boolean webSearch(String query) {
        String clean = (query == null || query.trim().isEmpty()) ? "" : query.trim();
        if (clean.isEmpty()) return false;
        return openUrlInBrowser("https://www.google.com/search?q=" + Uri.encode(clean));
    }

    private AccessibilityNodeInfo findFirstYouTubeVideo(AccessibilityNodeInfo n, int screenH) {
        if (n == null || !n.isVisibleToUser()) return null;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        String desc =
                n.getContentDescription() == null
                        ? ""
                        : n.getContentDescription().toString().toLowerCase(Locale.ROOT);
        if (r.top > Math.round(screenH * 0.14f)
                && r.bottom < Math.round(screenH * 0.72f)
                && r.height() > Math.round(screenH * 0.08f)) {
            if (desc.contains("play video")
                    || desc.contains("views")
                    || desc.contains("minutes")
                    || desc.contains("seconds")
                    || desc.contains("go to channel")) {
                return n;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findFirstYouTubeVideo(n.getChild(i), screenH);
            if (f != null) return f;
        }
        return null;
    }

    /**
     * Produces a compact map of up to 45 interactive UI elements with (x, y) coordinates for AI
     * action planning.
     */
    public String dumpInteractiveElements() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null) return "";
        DisplayMetrics dm = getResources().getDisplayMetrics();
        String pkg = root.getPackageName() == null ? lastPackage : root.getPackageName().toString();
        StringBuilder sb = new StringBuilder();
        sb.append("Screen: ")
                .append(dm.widthPixels)
                .append("x")
                .append(dm.heightPixels)
                .append(" | App: ")
                .append(pkg)
                .append('\n');
        List<String> lines = new ArrayList<>();
        collectInteractive(root, lines, 60);
        for (String l : lines) sb.append(l).append('\n');
        return sb.toString();
    }

    private void collectInteractive(AccessibilityNodeInfo n, List<String> out, int limit) {
        if (n == null || out.size() >= limit || !n.isVisibleToUser() || n.isPassword()) return;
        boolean interactive = n.isClickable() || n.isEditable();
        String txt = n.getText() == null ? "" : n.getText().toString().trim();
        String desc =
                n.getContentDescription() == null
                        ? ""
                        : n.getContentDescription().toString().trim();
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
                    out.add(
                            "- ["
                                    + kind
                                    + "] \""
                                    + label
                                    + "\" @("
                                    + r.centerX()
                                    + ","
                                    + r.centerY()
                                    + ")");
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

    private static final java.util.concurrent.ExecutorService frames =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    Bitmap capturePixels(String pkg) {
        if (Build.VERSION.SDK_INT < 30 || !matches(pkg)) return null;
        CountDownLatch wait = new CountDownLatch(1);
        AtomicReference<Bitmap> result = new AtomicReference<>();
        TakeScreenshotCallback callback =
                new TakeScreenshotCallback() {
                    public void onSuccess(ScreenshotResult s) {
                        try (HardwareBuffer buffer = s.getHardwareBuffer()) {
                            Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, s.getColorSpace());
                            if (hardware != null) {
                                result.set(hardware.copy(Bitmap.Config.ARGB_8888, false));
                                hardware.recycle();
                            }
                        } catch (Exception ignored) {
                        } finally {
                            wait.countDown();
                        }
                    }

                    public void onFailure(int e) {
                        wait.countDown();
                    }
                };
        try {
            AccessibilityNodeInfo activeRoot = getActiveAppRoot();
            if (Build.VERSION.SDK_INT >= 34 && activeRoot != null)
                takeScreenshotOfWindow(activeRoot.getWindowId(), frames, callback);
            else takeScreenshot(Display.DEFAULT_DISPLAY, frames, callback);
            if (wait.await(2100, TimeUnit.MILLISECONDS) && (pkg == null || pkg.isEmpty() || matches(pkg)))
                return result.get();
        } catch (Exception ignored) {
        }
        return null;
    }

    static String encodePhoto(Bitmap b) {
        float scale = Math.min(1f, 1440f / Math.max(b.getWidth(), b.getHeight()));
        Bitmap small =
                Bitmap.createScaledBitmap(
                        b,
                        Math.max(1, Math.round(b.getWidth() * scale)),
                        Math.max(1, Math.round(b.getHeight() * scale)),
                        true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int quality : new int[] {84, 68, 50}) {
            out.reset();
            small.compress(Bitmap.CompressFormat.JPEG, quality, out);
            if (out.size() < 1080000) break;
        }
        if (small != b) small.recycle();
        return out.size() < 1080000
                ? "data:image/jpeg;base64,"
                        + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                : null;
    }

    public String captureScreenshotDataUrl() {
        Bitmap frame = capturePixels(lastPackage);
        if (frame == null && Build.VERSION.SDK_INT >= 30) {
            frame = capturePixels("");
        }
        if (frame == null) return null;
        try {
            return encodePhoto(frame);
        } finally {
            frame.recycle();
        }
    }

    String playMove(String pkg, String move, java.util.function.BooleanSupplier live) {
        if (!pkg.toLowerCase(Locale.ROOT).matches(".*(chess|lichess|shatranj).*"))
            return "Open a chess practice board first. I won’t search YouTube.";
        if (Build.VERSION.SDK_INT < 34)
            return "Board control requires Android 14 window capture. No move made.";
        if (visibleLabels()
                .toLowerCase(Locale.ROOT)
                .matches("(?s).*\\b(rated|ranked|tournament|online match)\\b.*"))
            return "Use a practice board for assisted moves.";
        Bitmap before = capturePixels(pkg);
        if (before == null) return "The board is hidden or protected. No move made.";
        Bitmap after = null;
        try {
            BoardProbe board =
                    BoardProbe.locate(before.getWidth(), before.getHeight(), before::getPixel);
            if (board == null) return "I need a full, upright board. No move made.";
            if (move.isEmpty()) {
                if (!board.atStart())
                    return "This isn’t a clear starting position. Specify a move like “e2 to e4” on"
                            + " a white-side practice board.";
                move = "e2e4";
            }
            String from = move.substring(0, 2), to = move.substring(2);
            if (!board.hasWhite(from) || !board.empty(to))
                return "I can’t confirm a white piece and empty destination. No move made.";
            Rect bounds = new Rect();
            getActiveAppRoot().getBoundsInScreen(bounds);
            if (Math.abs(bounds.width() - before.getWidth()) > 4
                    || Math.abs(bounds.height() - before.getHeight()) > 4)
                return "Resize to a full-screen board first.";
            if (!live.getAsBoolean()
                    || !matches(pkg)
                    || !dragFromTo(
                            bounds.left + board.file(from),
                            bounds.top + board.rank(from),
                            bounds.left + board.file(to),
                            bounds.top + board.rank(to),
                            350)) return "Move interrupted. Check the board.";
            android.os.SystemClock.sleep(620);
            after = capturePixels(pkg);
            if (after != null
                    && board.moved(
                            BoardProbe.locate(after.getWidth(), after.getHeight(), after::getPixel),
                            from,
                            to)) return "Verified on the board · " + from + " → " + to;
            return "Couldn’t verify "
                    + from
                    + " → "
                    + to
                    + ". Check the board. I won’t retry automatically.";
        } finally {
            before.recycle();
            if (after != null) after.recycle();
        }
    }

    /** Deliberately overlapping viewports. */
    private boolean performDeepScrollSwipe(boolean scrollDown) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels * 0.5f;
        float startY = scrollDown ? dm.heightPixels * 0.78f : dm.heightPixels * 0.22f;
        float endY = scrollDown ? dm.heightPixels * 0.18f : dm.heightPixels * 0.78f;
        Path path = new Path();
        path.moveTo(x, startY);
        path.lineTo(x, endY);
        GestureDescription.StrokeDescription stroke =
                new GestureDescription.StrokeDescription(path, 0, 340);
        return dispatchGestureSync(new GestureDescription.Builder().addStroke(stroke).build());
    }

    /**
     * Captures visible text, interactive UI map, and up to 4 overlapping scrolled visual
     * screenshots.
     */
    public ScreenScanResult deepScanScreen(String pkg, java.util.function.BooleanSupplier live) {
        int pages = 4;
        StringBuilder allText = new StringBuilder();
        Set<String> seen = new HashSet<>();
        List<String> images = new ArrayList<>();
        String interactive = "";
        int scrolledSteps = 0;

        for (int p = 0; p < pages; p++) {
            if (!live.getAsBoolean() || !matches(pkg)) break;
            String pageText = visibleLabels();
            if (checkRestrictedScreen(pageText, pkg) != null) break;
            if (!pageText.isEmpty()) {
                if (p > 0) allText.append("--- scrolled page ").append(p + 1).append(" ---\n");
                for (String line : pageText.split("\n")) {
                    if (seen.add(line)) allText.append(line).append('\n');
                }
            }
            String shot = captureScreenshotDataUrl();
            if (shot == null || !matches(pkg) || images.contains(shot)) break;
            images.add(shot);
            if (p == pages - 1 || allText.length() > 8000) break;
            if (!live.getAsBoolean() || !matches(pkg) || !performDeepScrollSwipe(true)) break;
            scrolledSteps++;
            try {
                Thread.sleep(620);
            } catch (InterruptedException ignored) {
                break;
            }
        }

        // Best effort return on the same app only.
        for (int s = 0; s < scrolledSteps; s++) {
            if (!live.getAsBoolean() || !matches(pkg) || !performDeepScrollSwipe(false)) break;
            try {
                Thread.sleep(360);
            } catch (InterruptedException ignored) {
                break;
            }
        }

        String text = allText.length() > 8500 ? allText.substring(0, 8500) : allText.toString();
        return new ScreenScanResult(text, images, interactive);
    }

    String readVisibleNote(String pkg) {
        if (!matches(pkg) || !CHAT_APPS.contains(pkg) || home(pkg)) return "";
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null || !pkg.contentEquals(root.getPackageName())
                || hasProtectedInput(root,new int[] {650},0)) return "";
        AccessibilityNodeInfo editor = findEditable(root);
        if (editor == null || !editor.isEnabled() || searchLabel(editor) || isSecret(editor)) return "";
        Rect screen = new Rect(), box = new Rect();
        root.getBoundsInScreen(screen);
        editor.getBoundsInScreen(box);
        List<ChatSnapshot.Message> items = new ArrayList<>();
        collect(root,items,screen,box.top,false,true);
        return matches(pkg) ? ChatSnapshot.note(items) : "";
    }

    public String readVisibleChat() {
        AccessibilityNodeInfo root = getActiveAppRoot();
        if (root == null
                || root.getPackageName() == null
                || !allowed(root.getPackageName().toString())) return "";
        String pkg = root.getPackageName().toString();
        boolean generalScreen = !lastDetectedChatMode && !CHAT_APPS.contains(pkg);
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
        collect(root, messages, screen, composerTop, generalScreen || composer == null,false);
        if (generalScreen || composer == null) {
            if (messages.isEmpty()) return "";
            StringBuilder out =
                    new StringBuilder(
                            "VISIBLE_SCREEN_ONLY; user explicitly requested help.\n"
                                    + "SCREEN_CONTENT:\n");
            int budget = 3800;
            for (ChatSnapshot.Message m : messages) {
                if (m.text.length() + 1 > budget) break;
                out.append(m.text).append('\n');
                budget -= m.text.length() + 1;
            }
            return out.toString();
        }
        String formatted = ChatSnapshot.format(messages);
        if (!formatted.isEmpty()) {
            ChatSnapshot.Message newest =
                    java.util.Collections.max(messages, Comparator.comparingInt(m -> m.top));
            if ("ME".equals(newest.speaker)) return "";
            return formatted;
        }
        return "";
    }

    private void collect(
            AccessibilityNodeInfo n,
            List<ChatSnapshot.Message> out,
            Rect screen,
            int composerTop,
            boolean generalScreen, boolean noteOnly) {
        if (n == null || isSecret(n) || n.isEditable() || !n.isVisibleToUser()) return;
        Rect nodeRect = new Rect();
        n.getBoundsInScreen(nodeRect);
        if (nodeRect.bottom <= screen.top
                || nodeRect.top >= screen.bottom
                || nodeRect.right <= screen.left
                || nodeRect.left >= screen.right) return;
        CharSequence t = n.getText();
        if ((t == null || t.toString().trim().isEmpty())
                && generalScreen
                && n.getContentDescription() != null) t = "[" + n.getContentDescription() + "]";
        if (t != null
                && (n.getChildCount() == 0
                        || generalScreen
                                && n.getContentDescription() != null
                                && n.getText() == null)) {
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
                if (candidate.width() >= bounds.width()
                        && candidate.width() < screen.width() * .85
                        && candidate.top >= screen.top
                        && candidate.bottom <= composerTop) bubbleBounds.set(candidate);
                parent = parent.getParent();
            }
            boolean messageNode =
                    generalScreen
                            || !ids.toLowerCase(Locale.ROOT)
                                            .matches(
                                                    ".*(pinned|toolbar|quoted|timestamp|header|sender_name|status_bar|action_bar).*")
                                    && (ids.toLowerCase(Locale.ROOT)
                                                    .matches(
                                                            ".*(message|msg|bubble|chat_text|incoming|outgoing|direct_text|chat_item).*")
                                            || (lastDetectedChatMode
                                                    && ids.trim().isEmpty()
                                                    && bounds.top > screen.height() * .22));
            boolean body = ids.toLowerCase(Locale.ROOT).matches(".*(message_text|msg_text|message_body|text_message|direct_text|chat_text|bubble_text|message_content).*");
            if (!text.isEmpty()
                    && (!noteOnly || body)
                    && (text.length() < 1200 || (body && !generalScreen && text.length() <= 6000))
                    && !isNoise(text)
                    && messageNode
                    && (bounds.top > screen.top + Math.round(48 * getResources().getDisplayMetrics().density)
                       || (noteOnly && body && bounds.bottom > screen.top + screen.height() / 3))
                    && bounds.bottom <= composerTop
                    && !bounds.isEmpty()) {
                boolean rtl =
                        getResources().getConfiguration().getLayoutDirection()
                                == android.view.View.LAYOUT_DIRECTION_RTL;
                String speaker =
                        generalScreen
                                ? "UNKNOWN"
                                : ChatSnapshot.speaker(
                                        ids,
                                        bubbleBounds.left,
                                        bubbleBounds.right,
                                        screen.left,
                                        screen.right,
                                        rtl);
                boolean duplicate = false;
                for (ChatSnapshot.Message m : out)
                    if (m.top == bounds.top && m.text.equals(text)) duplicate = true;
                if (!duplicate)
                    out.add(new ChatSnapshot.Message(text.substring(0,Math.min(text.length(),2400)), speaker, bounds.top, bounds.left));
            }
        }
        for (int i = 0; i < n.getChildCount(); i++)
            collect(n.getChild(i), out, screen, composerTop, generalScreen, noteOnly);
    }

    private boolean isNoise(String s) {
        String low = s.toLowerCase(Locale.ROOT);
        return NOISE_LABELS.contains(low)
                || NOISE_TIME.matcher(s).matches()
                || low.startsWith("last seen")
                || low.startsWith("active ");
    }

    public boolean insertIntoMessageBox(String text) {
        return typeText(text, false);
    }

    public boolean clickVisibleButton(String rawTarget) {
        if (rawTarget == null || rawTarget.trim().isEmpty()) return false;
        String q = rawTarget.trim().toLowerCase(Locale.ROOT);
        List<String> aliases = new ArrayList<>();
        aliases.add(q);
        if (q.matches("cancel|cross|pass|nope|reject|dislike|skip|x")) {
            aliases.addAll(
                    Arrays.asList(
                            "cancel", "pass", "nope", "dislike", "close", "dismiss", "skip", "x"));
        } else if (q.matches("like|heart|accept|right|yes")) {
            aliases.addAll(Arrays.asList("like", "heart", "accept", "yes", "match"));
        } else if (q.matches("star|super|superswipe|superlike")) {
            aliases.addAll(Arrays.asList("superswipe", "super like", "star"));
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        AccessibilityNodeInfo hit = findMatchingNode(root, aliases);
        if (hit == null) return false;
        AccessibilityNodeInfo target = hit;
        while (target != null && !target.isClickable()) target = target.getParent();
        if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        Rect r = new Rect();
        hit.getBoundsInScreen(r);
        if (!r.isEmpty() && Build.VERSION.SDK_INT >= 24) {
            Path p = new Path();
            p.moveTo(r.exactCenterX(), r.exactCenterY());
            GestureDescription g =
                    new GestureDescription.Builder()
                            .addStroke(new GestureDescription.StrokeDescription(p, 0, 50))
                            .build();
            return dispatchGesture(g, null, null);
        }
        return false;
    }

    private AccessibilityNodeInfo findMatchingNode(AccessibilityNodeInfo n, List<String> aliases) {
        if (n == null || !n.isVisibleToUser()) return null;
        String txt =
                n.getText() == null ? "" : n.getText().toString().trim().toLowerCase(Locale.ROOT);
        String desc =
                n.getContentDescription() == null
                        ? ""
                        : n.getContentDescription().toString().trim().toLowerCase(Locale.ROOT);
        String id =
                n.getViewIdResourceName() == null
                        ? ""
                        : n.getViewIdResourceName().toLowerCase(Locale.ROOT);
        for (String a : aliases) {
            if ((!txt.isEmpty() && (txt.equals(a) || txt.contains(a)))
                    || (!desc.isEmpty() && (desc.equals(a) || desc.contains(a)))
                    || (a.length() >= 3 && id.contains(a))) {
                return n;
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = findMatchingNode(n.getChild(i), aliases);
            if (f != null) return f;
        }
        return null;
    }

    public boolean createNote(String text) {
        try {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("text/plain");
            i.putExtra(Intent.EXTRA_SUBJECT, "Riff Note");
            i.putExtra(Intent.EXTRA_TEXT, text);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (getPackageManager().getLaunchIntentForPackage("com.google.android.keep") != null) {
                i.setPackage("com.google.android.keep");
            }
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo n) {
        if (n == null) return null;
        if (n.isEditable() && !n.isPassword() && n.isVisibleToUser()) {
            String id = String.valueOf(n.getViewIdResourceName()).toLowerCase(Locale.ROOT);
            String hint = String.valueOf(n.getHintText()).toLowerCase(Locale.ROOT);
            if (!searchLabel(n) && !isSecret(n)) return n;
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
