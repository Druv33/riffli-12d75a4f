package app.riffli;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

import org.json.*;

import java.io.*;
import java.net.*;
import java.util.*;

/**
 * Floating Riff bubble with free placement, drag-to-cancel, Reply mode (3 replies), and
 * command-driven screen assistant.
 */
public class RiffBubbleService extends Service {
    public static volatile boolean running = false;
    private static volatile RiffBubbleService activeInstance = null;
    private static final String DEFAULT_API_BASE = "https://riffli.lovable.app";
    public static volatile String apiBase = DEFAULT_API_BASE,
            tone = "Auto",
            language = "Auto",
            accessToken = "",
            refreshToken = "",
            supabaseUrl = "",
            supabaseKey = "",
            userId = "";
    public static boolean autoMemory = false;
    public static volatile int cachedCredits = -1;
    private volatile long lastBalanceCheckMs = 0L;
    private volatile boolean creditAlertSent = false;
    private boolean waitingSecondTap = false;
    private final Runnable singleTapTask =
            () -> {
                waitingSecondTap = false;
                onBubbleTap(false);
            };
    private LinearLayout inputRow;

    private WindowManager wm;
    private ImageView bubble;
    private ImageView panelMascot;
    private LinearLayout panel;
    private final List<View> attachedPanels = new ArrayList<>();
    private long lastTapHandledAt = 0L;
    private LinearLayout resultsBox;
    private ScrollView resultsScroll;
    private LinearLayout loadingRow;
    private LinearLayout setupGuideView;
    private TextView dismissZone;
    private TextView autoScrollPill;
    private TextView workingPill;
    private WindowManager.LayoutParams workingPillLp;
    private boolean dismissHover = false;
    private volatile boolean autoScrolling = false;
    private volatile boolean taskInProgress = false;
    private int autoScrollIntervalMs = 6000;
    private volatile Runnable autoScrollTask;
    private EditText customInput;
    private TextView sendBtn;
    private TextView tabReply;
    private TextView tabAssistant;
    private HorizontalScrollView toneBar;
    private HorizontalScrollView quickBar;
    private String activeMode = "reply";
    private boolean bubbleAssistantTheme = false;
    private android.animation.ObjectAnimator pulseAnim;
    private android.animation.ObjectAnimator breatheAnim;
    private TextView status;
    private WindowManager.LayoutParams bp;
    private WindowManager.LayoutParams panelLp;
    private volatile int requestSeq = 0;
    private String lastCapturedChat = "";
    private String capturedPackage = "";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final BubbleVisibility visibility = new BubbleVisibility();
    private final java.util.concurrent.ExecutorService workers =
            java.util.concurrent.Executors.newFixedThreadPool(3);
    private volatile boolean visible;
    private volatile boolean localAction;
    private long keepReceiptUntil;
    private boolean compactVoice;
    private String voiceReceipt = "";
    private long receiptAt;
    private String previous = "", attachment;
    private long previousAt;
    private TextView photoBtn;
    private boolean picking;
    private volatile String counterPkg = "", scrollingPkg = "";
    private TextView counter;
    private WindowManager.LayoutParams counterLp;
    private final ReelCounter reels = new ReelCounter();
    private final Runnable recheckCounter = this::verifyCounter;
    private volatile int counterEpoch;
    private int pendingIndex = -1;
    private final Runnable afterScroll = this::sampleFeed;

    private final Runnable pendingHide =
            () -> {
                if (panel != null || autoScrolling || taskInProgress || picking) {
                    visibility.show();
                    return;
                }
                visibility.hidden();
                applyBubbleVisibility(false);
            };

    public static boolean isPanelOpen() {
        RiffBubbleService svc = activeInstance;
        return svc != null && svc.panel != null;
    }

    public static boolean isBusyOrOpen() {
        RiffBubbleService svc = activeInstance;
        return svc != null && (svc.panel != null || svc.taskInProgress || svc.autoScrolling);
    }

    public static void setAssistantBubbleMode(boolean assistant) {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        if (svc.bubbleAssistantTheme != assistant)
            svc.ui.post(() -> svc.applyBubbleTheme(assistant));
    }

    public static void showSetupGuideOverlay(Context ctx, String title, String body) {
        // Disabled: setup instructions are shown cleanly inside the app without floating overlays.
        hideSetupGuideOverlay();
    }

    public static void hideSetupGuideOverlay() {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        svc.ui.post(svc::removeSetupGuide);
    }

    public static void setChatVisible(Context ctx, boolean visible) {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        svc.ui.post(
                () -> {
                    if (visible) {
                        svc.ui.removeCallbacks(svc.pendingHide);
                        svc.visibility.show();
                        svc.applyBubbleVisibility(true);
                    } else {
                        if (svc.panel != null || svc.autoScrolling) return;
                        if (svc.visibility.shouldScheduleHide()) {
                            svc.ui.postDelayed(svc.pendingHide, 450);
                        }
                    }
                });
    }

    public static void hideNow(Context ctx) {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        svc.ui.post(
                () -> {
                    svc.ui.removeCallbacks(svc.pendingHide);
                    svc.stopAutoScroll(false);
                    svc.visibility.hidden();
                    svc.applyBubbleVisibility(false);
                });
    }

    /** Clean round bubble for both Reply & Red Devil Assistant (no red border ring!). */
    private void applyBubbleTheme(boolean assistant) {
        bubbleAssistantTheme = assistant;
        if (bubble != null) {
            bubble.setImageResource(
                    assistant ? R.drawable.riff_devil_bubble : R.drawable.riff_bubble_img);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.parseColor("#FAF3E3"));
            bubble.setBackground(ring);
        }
        if (panelMascot != null) {
            panelMascot.setImageResource(
                    assistant ? R.drawable.riff_devil_bubble : R.drawable.riff_thinking);
        }
    }

    private void applyBubbleVisibility(boolean visible) {
        if (bubble == null) return;
        this.visible = visible;
        if (visible) {
            if (bubble.getVisibility() != View.VISIBLE) {
                bubble.animate().cancel();
                bubble.setVisibility(View.VISIBLE);
                bubble.setScaleX(0.75f);
                bubble.setScaleY(0.75f);
                bubble.setAlpha(0f);
                bubble.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(100)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.05f))
                        .start();
            } else if (bubble.getAlpha() < 0.99f) {
                bubble.animate().cancel();
                bubble.setAlpha(1f);
                bubble.setScaleX(1f);
                bubble.setScaleY(1f);
            }

        } else {
            stopCounter();
            closePanel();
            if (bubble.getVisibility() != View.GONE) {
                bubble.animate().cancel();
                bubble.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            getSharedPreferences("riff", MODE_PRIVATE)
                    .edit()
                    .putBoolean("bubbleEnabled", false)
                    .apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        activeInstance = this;
        startForegroundNote();
        if (intent != null && "SHOW_SETUP_GUIDE".equals(intent.getAction())) {
            if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            String title = intent.getStringExtra("guideTitle");
            String body = intent.getStringExtra("guideBody");
            ui.post(
                    () ->
                            showSetupGuide(
                                    title != null ? title : "Riffli Setup Guide",
                                    body != null
                                            ? body
                                            : "Turn on the switch, then return to Riffli."));
            return START_NOT_STICKY;
        }
        SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
        apiBase = origin();
        if (apiBase != null && apiBase.startsWith("https://")) {
            pref.edit().putString("apiBase", apiBase).apply();
        } else {
            apiBase = pref.getString("apiBase", DEFAULT_API_BASE);
        }
        SharedPreferences.Editor ed = pref.edit();
        ed.putBoolean("bubbleEnabled", true);
        if (tone != null && !tone.isEmpty()) ed.putString("tone", tone);
        else tone = pref.getString("tone", "Auto");
        if (language != null && !language.isEmpty()) ed.putString("language", language);
        else language = pref.getString("language", "Auto");
        if (accessToken != null && !accessToken.isEmpty()) ed.putString("accessToken", accessToken);
        else accessToken = pref.getString("accessToken", "");
        if (refreshToken != null && !refreshToken.isEmpty())
            ed.putString("refreshToken", refreshToken);
        else refreshToken = pref.getString("refreshToken", "");
        if (supabaseUrl != null && !supabaseUrl.isEmpty()) ed.putString("supabaseUrl", supabaseUrl);
        else supabaseUrl = pref.getString("supabaseUrl", "");
        if (supabaseKey != null && !supabaseKey.isEmpty()) ed.putString("supabaseKey", supabaseKey);
        else supabaseKey = pref.getString("supabaseKey", "");
        ed.remove("customApiKey");
        if (userId != null && !userId.isEmpty()) ed.putString("userId", userId);
        else userId = pref.getString("userId", "");
        autoMemory = pref.getBoolean("autoMemory", autoMemory);
        if (cachedCredits < 0) cachedCredits = pref.getInt("cachedCredits", -1);
        ed.putBoolean("autoMemory", autoMemory);
        ed.apply();
        boolean authOk =
                accessToken != null
                        && !accessToken.isEmpty()
                        && userId != null
                        && !userId.isEmpty();
        if (!authOk || !Settings.canDrawOverlays(this)) {
            pref.edit().putBoolean("bubbleEnabled", false).apply();
            running = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        workers.execute(this::detectProtocol);
        boolean startVisible = intent != null && intent.getBooleanExtra("visible", false);
        boolean assistantTheme = intent != null && intent.getBooleanExtra("assistantTheme", false);
        if (bubble == null && Settings.canDrawOverlays(this)) showBubble(startVisible);
        else if (startVisible) applyBubbleVisibility(true);
        applyBubbleTheme(assistantTheme);
        running = true;
        return START_STICKY;
    }

    // ==================== FLOATING SETUP GUIDE ====================

    private void showSetupGuide(String title, String body) {
        removeSetupGuide();
        if (!Settings.canDrawOverlays(this)) return;
        if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        setupGuideView = new LinearLayout(this);
        setupGuideView.setOrientation(LinearLayout.VERTICAL);
        setupGuideView.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#24212B"));
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(2), Color.parseColor("#FF6B35"));
        setupGuideView.setBackground(bg);
        setupGuideView.setElevation(dp(16));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.riff_bubble_img);
        top.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));

        TextView tvTitle = new TextView(this);
        tvTitle.setText("  " + title);
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.parseColor("#FFF0B8"));
        top.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextSize(15);
        close.setTextColor(Color.parseColor("#D4CFC7"));
        close.setPadding(dp(10), dp(2), dp(2), dp(2));
        close.setOnClickListener(v -> removeSetupGuide());
        top.addView(close);
        setupGuideView.addView(top);

        TextView tvBody = new TextView(this);
        tvBody.setText(body);
        tvBody.setTextSize(13);
        tvBody.setLineSpacing(dp(2), 1.05f);
        tvBody.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
        blp.topMargin = dp(6);
        setupGuideView.addView(tvBody, blp);

        int screenW = getResources().getDisplayMetrics().widthPixels;
        WindowManager.LayoutParams lp =
                new WindowManager.LayoutParams(
                        screenW - dp(24),
                        -2,
                        overlayType(),
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(24);
        try {
            wm.addView(setupGuideView, lp);
        } catch (Exception ignored) {
            setupGuideView = null;
        }
    }

    private void removeSetupGuide() {
        if (setupGuideView != null && wm != null) {
            try {
                wm.removeView(setupGuideView);
            } catch (Exception ignored) {
            }
            setupGuideView = null;
        }
    }

    // ==================== DRAG-TO-DISMISS TARGET (X) ====================

    private void showDismissZone() {
        if (dismissZone != null || wm == null) return;
        dismissHover = false;
        dismissZone = new TextView(this);
        dismissZone.setText("✕");
        dismissZone.setGravity(Gravity.CENTER);
        dismissZone.setTextSize(22);
        dismissZone.setTypeface(Typeface.DEFAULT_BOLD);
        dismissZone.setTextColor(Color.WHITE);
        dismissZone.setElevation(dp(10));
        styleDismissZone(false);

        int sz = dp(58);
        WindowManager.LayoutParams lp =
                new WindowManager.LayoutParams(
                        sz,
                        sz,
                        overlayType(),
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(42);
        dismissZone.setAlpha(0f);
        dismissZone.setScaleX(0.6f);
        dismissZone.setScaleY(0.6f);
        try {
            try {
                wm.addView(dismissZone, lp);
            } catch (Exception ignored) {
                dismissZone = null;
            }
            dismissZone.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start();
        } catch (Exception ignored) {
            dismissZone = null;
        }
    }

    private void styleDismissZone(boolean active) {
        if (dismissZone == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(active ? Color.parseColor("#E53935") : Color.parseColor("#CC24212B"));
        bg.setStroke(dp(2), active ? Color.WHITE : Color.parseColor("#88FFFFFF"));
        dismissZone.setBackground(bg);
    }

    private void updateDismissHover(int bubbleCenterX, int bubbleCenterY) {
        if (dismissZone == null) return;
        int sw = getResources().getDisplayMetrics().widthPixels;
        int sh = getResources().getDisplayMetrics().heightPixels;
        int targetX = sw / 2;
        int targetY = sh - dp(71);
        boolean near = Math.hypot(bubbleCenterX - targetX, bubbleCenterY - targetY) < dp(74);
        if (near != dismissHover) {
            dismissHover = near;
            styleDismissZone(near);
            dismissZone
                    .animate()
                    .scaleX(near ? 1.2f : 1f)
                    .scaleY(near ? 1.2f : 1f)
                    .setDuration(120)
                    .start();
            if (near) vibrateShort(18);
        }
    }

    private void hideDismissZone() {
        dismissHover = false;
        if (dismissZone != null && wm != null) {
            try {
                wm.removeView(dismissZone);
            } catch (Exception ignored) {
            }
            dismissZone = null;
        }
    }

    // ==================== ENDLESS AUTO-SCROLL ENGINE ====================

    static void feedScrolled(String pkg, int index) {
        RiffBubbleService s = activeInstance;
        if (s == null || !pkg.equals(s.counterPkg)) return;
        s.ui.post(
                () -> {
                    if (!pkg.equals(s.counterPkg)) return;
                    if (index >= 0) s.pendingIndex = index;
                    s.ui.removeCallbacks(s.afterScroll);
                    s.ui.postDelayed(s.afterScroll, 215);
                });
    }

    private void sampleFeed() {
        String pkg = counterPkg;
        int page = pendingIndex, epoch = counterEpoch;
        pendingIndex = -1;
        if (pkg.isEmpty() || cachedCredits == 0) return;
        workers.execute(
                () -> {
                    RiffAccessibilityService a = RiffAccessibilityService.instance;
                    if (a == null || !a.matches(pkg)) return;
                    String labels = a.visibleLabels();
                    ui.post(
                            () -> {
                                if (epoch != counterEpoch || counter == null) return;
                                if (ReelCounter.feed(pkg, labels)
                                        && reels.update(
                                                labels, page, SystemClock.elapsedRealtime()))
                                    displayCount();
                            });
                });
    }

    private void verifyCounter() {
        int epoch = counterEpoch;
        if (counterPkg.isEmpty()) return;
        workers.execute(
                () -> {
                    try {
                        verifyBalance();
                        ui.post(
                                () -> {
                                    if (counterEpoch == epoch)
                                        ui.postDelayed(recheckCounter, 15000);
                                });
                    } catch (Exception e) {
                        ui.post(
                                () -> {
                                    if (counterEpoch == epoch) {
                                        stopCounter();
                                        setStatus("Counter paused · Check credits or connection");
                                    }
                                });
                    }
                });
    }

    private void displayCount() {
        if (counter != null)
            counter.setText(
                    (counterPkg.contains("youtube") ? "Shorts " : "Reels ") + reels.total + "  ×");
    }

    private void repositionCounter() {
        if (counter == null || bp == null) return;
        counterLp.x =
                Math.max(
                        dp(2),
                        Math.min(
                                bp.x + (bp.width - counterLp.width) / 2,
                                getResources().getDisplayMetrics().widthPixels
                                        - counterLp.width
                                        - dp(2)));
        counterLp.y = bp.y + bp.height + dp(4);
        if (counterLp.y + counterLp.height
                > getResources().getDisplayMetrics().heightPixels - dp(40))
            counterLp.y = bp.y - dp(34);
        if (counter.isAttachedToWindow())
            try {
                wm.updateViewLayout(counter, counterLp);
            } catch (RuntimeException ignored) {
            }
    }

    private void startCounter(String pkg, String labels) {
        stopCounter();
        counterPkg = pkg;
        reels.start(labels);
        counter = new TextView(this);
        counter.setTextSize(11);
        counter.setTypeface(Typeface.DEFAULT_BOLD);
        counter.setGravity(Gravity.CENTER);
        counter.setTextColor(Color.WHITE);
        GradientDrawable badge = new GradientDrawable();
        badge.setColor(0xF422202B);
        badge.setCornerRadius(dp(18));
        counter.setBackground(badge);
        counter.setContentDescription("Stop counting");
        counter.setOnClickListener(
                v -> {
                    int n = reels.total;
                    stopCounter();
                    Toast.makeText(this, "Counted " + n + " videos", Toast.LENGTH_SHORT).show();
                });
        counterLp =
                new WindowManager.LayoutParams(
                        dp(89),
                        dp(30),
                        overlayType(),
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
        counterLp.gravity = Gravity.TOP | Gravity.START;
        displayCount();
        repositionCounter();
        try {
            wm.addView(counter, counterLp);
            ui.postDelayed(recheckCounter, 15000);
        } catch (Exception e) {
            stopCounter();
            setStatus("Couldn’t attach the counter");
        }
    }

    private void stopCounter() {
        counterEpoch++;
        counterPkg = "";
        pendingIndex = -1;
        ui.removeCallbacks(afterScroll);
        ui.removeCallbacks(recheckCounter);
        if (counter != null)
            try {
                wm.removeViewImmediate(counter);
            } catch (Exception ignored) {
            }
        counter = null;
    }

    private void startAutoScroll(int sec) {
        stopAutoScroll(false);
        scrollingPkg = RiffAccessibilityService.lastPackage;
        autoScrollIntervalMs = Math.min(20000, Math.max(3000, sec * 1000));
        autoScrolling = true;
        showAutoScrollPill();
        String pkg = scrollingPkg;
        autoScrollTask =
                new Runnable() {
                    int left = 40;

                    @Override
                    public void run() {
                        if (!autoScrolling || autoScrollTask != this) return;
                        workers.execute(
                                () -> {
                                    RiffAccessibilityService a = RiffAccessibilityService.instance;
                                    boolean ok = false;
                                    try {
                                        verifyBalance();
                                        if (a != null
                                                && autoScrolling
                                                && autoScrollTask == this
                                                && a.matches(pkg)
                                                && ReelCounter.feed(pkg, a.visibleLabels()))
                                            ok = a.performVerticalSwipe(true);
                                    } catch (Exception ignored) {
                                    }
                                    boolean again = ok && --left > 0;
                                    ui.post(
                                            () -> {
                                                if (autoScrollTask != this) return;
                                                if (again)
                                                    ui.postDelayed(this, autoScrollIntervalMs);
                                                else stopAutoScroll(true);
                                            });
                                });
                    }
                };
        ui.postDelayed(autoScrollTask, autoScrollIntervalMs);
    }

    private void stopAutoScroll(boolean notify) {
        boolean wasRunning = autoScrolling;
        autoScrolling = false;
        if (autoScrollTask != null) {
            ui.removeCallbacks(autoScrollTask);
            autoScrollTask = null;
        }
        removeAutoScrollPill();
        if (notify && wasRunning) {
            Toast.makeText(this, "Auto-scroll stopped", Toast.LENGTH_SHORT).show();
        }
    }

    private void showAutoScrollPill() {
        removeAutoScrollPill();
        if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        autoScrollPill = new TextView(this);
        autoScrollPill.setText("⏹  Stop Auto-Scroll");
        autoScrollPill.setTextSize(12);
        autoScrollPill.setTypeface(Typeface.DEFAULT_BOLD);
        autoScrollPill.setTextColor(Color.WHITE);
        autoScrollPill.setPadding(dp(16), dp(9), dp(16), dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#E53935"));
        bg.setCornerRadius(dp(30));
        autoScrollPill.setBackground(bg);
        autoScrollPill.setElevation(dp(10));
        autoScrollPill.setOnClickListener(v -> stopAutoScroll(true));

        WindowManager.LayoutParams lp =
                new WindowManager.LayoutParams(
                        -2,
                        -2,
                        overlayType(),
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                        PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(76);
        try {
            wm.addView(autoScrollPill, lp);
        } catch (Exception ignored) {
            autoScrollPill = null;
        }
    }

    private void removeAutoScrollPill() {
        if (autoScrollPill != null && wm != null) {
            try {
                wm.removeView(autoScrollPill);
            } catch (Exception ignored) {
            }
            autoScrollPill = null;
        }
    }

    // ==================== FOREGROUND NOTIFICATION ====================

    private void startForegroundNote() {
        String ch = "riff_v2";
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel =
                    new NotificationChannel(
                            ch, "Riffli Floating Assistant", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Keeps the Riffli floating bubble ready over your apps");
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi =
                PendingIntent.getActivity(
                        this,
                        10,
                        openIntent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stopPi =
                PendingIntent.getService(
                        this,
                        1,
                        new Intent(this, RiffBubbleService.class).setAction("STOP"),
                        PendingIntent.FLAG_IMMUTABLE);

        Bitmap largeIcon = BitmapFactory.decodeResource(getResources(), R.drawable.riff_bubble_img);
        Notification.Builder nb =
                Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(this, ch)
                        : new Notification.Builder(this);
        Notification n =
                nb.setSmallIcon(R.drawable.ic_stat_riff)
                        .setColor(0xFFFF5A36)
                        .setLargeIcon(largeIcon)
                        .setColor(Color.parseColor("#FF6B35"))
                        .setOngoing(true)
                        .setContentTitle("Riffli is ready")
                        .setContentText("Tap Riff on an enabled screen")
                        .setContentIntent(openPi)
                        .addAction(
                                new Notification.Action.Builder(null, "Open App", openPi).build())
                        .addAction(
                                new Notification.Action.Builder(null, "Turn Off", stopPi).build())
                        .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                    7, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else startForeground(7, n);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void vibrateShort(long ms) {
        try {
            if (Build.VERSION.SDK_INT >= 26)
                ((Vibrator) getSystemService(VIBRATOR_SERVICE))
                        .vibrate(VibrationEffect.createOneShot(ms, 120));
        } catch (Exception ignored) {
        }
    }

    private void saveBubblePosition(int x, int y) {
        getSharedPreferences("riff", MODE_PRIVATE)
                .edit()
                .putInt("bubbleX", x)
                .putInt("bubbleY", y)
                .apply();
    }

    // ==================== FLOATING BUBBLE ====================

    private void showBubble(boolean startVisible) {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        bubble = new ImageView(this);
        bubble.setPadding(0, 0, 0, 0);
        bubble.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bubble.setElevation(dp(8));
        applyBubbleTheme(bubbleAssistantTheme);

        // Drag and tap use the system frame clock, with no idle animator.

        final int size = dp(48);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int margin = dp(8);
        int defaultX = Math.max(margin, (screenW - size) / 2);
        int defaultY = dp(44);
        int clampedX = Math.max(margin, Math.min(screenW - size - margin, defaultX));
        int clampedY = Math.max(dp(36), Math.min(screenH - size - dp(56), defaultY));

        bp =
                new WindowManager.LayoutParams(
                        size,
                        size,
                        overlayType(),
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
        bp.gravity = Gravity.TOP | Gravity.START;
        bp.x = clampedX;
        bp.y = clampedY;
        bubble.setVisibility(startVisible ? View.VISIBLE : View.GONE);

        final int touchSlop = dp(20);
        bubble.setOnTouchListener(
                new View.OnTouchListener() {
                    float sx, sy;
                    int ox, oy;
                    boolean moved;

                    @Override
                    public boolean onTouch(View v, MotionEvent e) {
                        switch (e.getActionMasked()) {
                            case MotionEvent.ACTION_DOWN:
                                sx = e.getRawX();
                                sy = e.getRawY();
                                ox = bp.x;
                                oy = bp.y;
                                moved = false;
                                v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start();
                                return true;
                            case MotionEvent.ACTION_MOVE:
                                {
                                    float dx = e.getRawX() - sx;
                                    float dy = e.getRawY() - sy;
                                    if (!moved && Math.hypot(dx, dy) > touchSlop) {
                                        moved = true;
                                        showDismissZone();
                                    }
                                    if (moved) {
                                        int sw = getResources().getDisplayMetrics().widthPixels;
                                        int sh = getResources().getDisplayMetrics().heightPixels;
                                        bp.x =
                                                Math.max(
                                                        dp(4),
                                                        Math.min(sw - size - dp(4), ox + (int) dx));
                                        bp.y =
                                                Math.max(
                                                        dp(36),
                                                        Math.min(
                                                                sh - size - dp(24), oy + (int) dy));
                                        try {
                                            wm.updateViewLayout(bubble, bp);
                                        } catch (Exception ignored) {
                                        }
                                        repositionPanelUnderBubble();
                                        repositionCounter();
                                        repositionWorkingPill();
                                        updateDismissHover(bp.x + size / 2, bp.y + size / 2);
                                    }
                                    return true;
                                }
                            case MotionEvent.ACTION_UP:
                                v.animate()
                                        .scaleX(1f)
                                        .scaleY(1f)
                                        .setDuration(140)
                                        .setInterpolator(
                                                new android.view.animation.OvershootInterpolator())
                                        .start();
                                boolean shouldDismiss = moved && dismissHover;
                                hideDismissZone();
                                if (shouldDismiss) {
                                    vibrateShort(25);
                                    stopAutoScroll(false);
                                    closePanel();
                                    RiffAccessibilityService.dismissedPackage =
                                            RiffAccessibilityService.lastPackage;
                                    visibility.hidden();
                                    applyBubbleVisibility(false);
                                    Toast.makeText(
                                                    RiffBubbleService.this,
                                                    "Riff hidden for this app · Ready in your next"
                                                            + " app",
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                } else if (!moved) {
                                    if (waitingSecondTap) {
                                        ui.removeCallbacks(singleTapTask);
                                        waitingSecondTap = false;
                                        onBubbleTap(true);
                                    } else {
                                        waitingSecondTap = true;
                                        ui.postDelayed(singleTapTask, 230);
                                    }
                                } else {
                                    saveBubblePosition(bp.x, bp.y);
                                }
                                return true;
                            case MotionEvent.ACTION_CANCEL:
                                v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                                hideDismissZone();
                                return true;
                        }
                        return false;
                    }
                });
        try {
            wm.addView(bubble, bp);
        } catch (Exception ignored) {
            bubble = null;
            return;
        }
        visible = startVisible;
    }

    private TextView pill(String text, boolean primary) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(14);
        b.setTextColor(Color.parseColor(primary ? "#3A2410" : "#24212B"));
        b.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable g =
                primary
                        ? new GradientDrawable(
                                GradientDrawable.Orientation.TOP_BOTTOM,
                                new int[] {
                                    Color.parseColor("#FFF0B8"), Color.parseColor("#FFC184")
                                })
                        : new GradientDrawable();
        if (!primary) g.setColor(Color.parseColor("#F1EEE7"));
        g.setCornerRadius(dp(40));
        b.setBackground(g);
        b.setOnTouchListener(
                (v, e) -> {
                    if (e.getAction() == MotionEvent.ACTION_DOWN)
                        v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80);
                    else if (e.getAction() == MotionEvent.ACTION_UP
                            || e.getAction() == MotionEvent.ACTION_CANCEL)
                        v.animate().scaleX(1f).scaleY(1f).setDuration(160);
                    return false;
                });
        return b;
    }

    static boolean bubbleShown() {
        return activeInstance != null && activeInstance.visible;
    }

    static void summonBubble() {
        RiffBubbleService s = activeInstance;
        if (s == null || !running || MainActivity.foreground) return;
        s.ui.post(
                () -> {
                    RiffAccessibilityService.dismissedPackage = "";
                    RiffAccessibilityService.enabledWindow = true;
                    s.visibility.show();
                    s.applyBubbleVisibility(true);
                });
    }

    static boolean voiceAllowed() {
        return running
                && bubbleShown()
                && cachedCredits != 0
                && RiffAccessibilityService.enabledWindow
                && !MainActivity.foreground
                && RiffAccessibilityService.dismissedPackage.isEmpty();
    }

    static void syncWallet(int n) {
        cachedCredits = n;
        RiffBubbleService s = activeInstance;
        if (s != null && n > 0) s.creditAlertSent = false;
        if (n == 0 && s != null)
            s.ui.post(
                    () -> {
                        if (cachedCredits != 0) return;
                        s.stopCounter();
                        s.stopAutoScroll(false);
                        s.stopService(new Intent(s, HandsFreeService.class));
                        s.notifyCreditsFinished();
                    });
    }

    private void notifyCreditsFinished() {
        if (creditAlertSent) return;
        creditAlertSent = true;
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;
            String ch = "riffli_credits";
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(
                        new NotificationChannel(
                                ch, "Riffli Credits", NotificationManager.IMPORTANCE_HIGH));
            }
            Intent open = new Intent(this, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            open.putExtra(MainActivity.EXTRA_OPEN_PATH, "/pro");
            PendingIntent pi =
                    PendingIntent.getActivity(
                            this,
                            402,
                            open,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b =
                    Build.VERSION.SDK_INT >= 26
                            ? new Notification.Builder(this, ch)
                            : new Notification.Builder(this);
            Notification n =
                    b.setSmallIcon(getApplicationInfo().icon)
                            .setContentTitle("Riffli credits finished")
                            .setContentText("Top up credits to keep using Reply & Assistant.")
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build();
            nm.notify(4021, n);
        } catch (Exception ignored) {
        }
    }

    static void voiceState(String message) {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(() -> s.voiceBadge(message));
    }

    private TextView transcript, liveDot;
    private boolean voiceOpened;
    private volatile int speechEpoch;
    private boolean transcribing;
    private String lastPrompt = "";
    private String lastContext = "chat";
    private final ArrayDeque<Spoken> waiting = new ArrayDeque<>();
    private final Runnable drainSpeech = this::drainSpeech;

    private static final class Spoken {
        final String app, words, account;
        final byte[] wav;
        final long expires = SystemClock.elapsedRealtime() + 16000;

        Spoken(String pkg, String direct, byte[] clip) {
            app = pkg;
            words = direct;
            wav = clip;
            account = userId;
        }

        void clear() {
            if (wav != null) Arrays.fill(wav, (byte) 0);
        }
    }

    static void locked() {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(
                    () -> {
                        s.stopAutoScroll(false);
                        s.stopCounter();
                        s.closePanel();
                        s.voiceReceipt = "";
                        s.reviewUntil = 0;
                        s.lastShopQuery = "";
                        s.previous = "";
                    });
    }

    static boolean useLocalDictation() {
        RiffBubbleService s = activeInstance;
        if (s == null) return false;
        if (SystemClock.elapsedRealtime() >= s.nextVersionCheck && !s.workers.isShutdown())
            s.workers.execute(s::detectProtocol);
        return s.protocol == 22;
    }

    private void voiceBadge(String state) {
        if (liveDot == null) return;
        boolean ready =
                state.startsWith("Listening")
                        || state.startsWith("Heard")
                        || state.startsWith("Hey Riff");
        boolean off = state.startsWith("Voice off") || state.startsWith("Voice stopped");
        liveDot.setTextColor(ready ? 0xFF04795F : 0xFFA14C1E);
        liveDot.setText(ready ? "● Live" : "●");
        liveDot.setContentDescription(state);
        liveDot.setVisibility((!HandsFreeService.active || off) ? View.GONE : View.VISIBLE);
    }

    private void sayLine(String text) {
        if (transcript == null) return;
        boolean hide =
                text == null
                        || text.isEmpty()
                        || "reply".equals(activeMode)
                        || text.startsWith("Hey Riff")
                        || text.startsWith("You  ·");
        transcript.setText(hide ? "" : text);
        transcript.setVisibility(hide ? View.GONE : View.VISIBLE);
    }

    static void awake(String pkg) {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(
                    () -> {
                        if (!voiceAllowed()
                                || !pkg.equals(RiffAccessibilityService.lastPackage)
                                || s.picking
                                || s.taskInProgress
                                || s.transcribing
                                || s.attachment != null) return;
                        // Do not auto-open panel or show Hey Riff · Listening clutter
                        if (s.panel == null) return;
                        s.sayLine("");
                        if (s.voiceOpened) s.quickBar.setVisibility(View.GONE);
                        int token = s.requestSeq;
                        s.ui.postDelayed(
                                () -> {
                                    if (s.requestSeq == token
                                            && !s.transcribing
                                            && !s.taskInProgress
                                            && s.panel != null
                                            && s.customInput.length() == 0
                                            && s.transcript
                                                    .getText()
                                                    .toString()
                                                    .startsWith("Hey Riff  ·")) {
                                        if (s.voiceOpened) s.closePanel();
                                        else s.sayLine("");
                                    }
                                },
                                16500);
                    });
    }

    static void reviewSpeech(String pkg, String words) {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(
                    () -> {
                        if (!voiceAllowed()
                                || !pkg.equals(RiffAccessibilityService.lastPackage)
                                || s.picking
                                || s.taskInProgress
                                || s.attachment != null) return;
                        s.ensureAssistant();
                        if (s.panel == null) return;
                        if (s.customInput.length() == 0 && !words.isEmpty())
                            s.customInput.setText(words);
                        s.sayLine("On-device speech · Check the words");
                        s.setStatus(
                                "Use “Hey Riff, scroll” or type. Longer commands need server 2.4.");
                    });
    }

    private void clearSpeech() {
        speechEpoch++;
        transcribing = false;
        ui.removeCallbacks(drainSpeech);
        while (!waiting.isEmpty()) waiting.remove().clear();
    }

    static void heard(String pkg, String direct, byte[] wav) {
        RiffBubbleService s = activeInstance;
        Spoken next = new Spoken(pkg, direct, wav);
        if (s == null) {
            next.clear();
            return;
        }
        s.ui.post(
                () -> {
                    if (!s.acceptSpeech(next)) {
                        next.clear();
                        return;
                    }
                    if (direct != null) {
                        Commands.Kind kind = Commands.parse(direct).kind;
                        if (kind == Commands.Kind.STOP
                                || kind == Commands.Kind.VOICE_OFF
                                || kind == Commands.Kind.STOP_COUNT) {
                            s.clearSpeech();
                            s.voiceTask(pkg, direct);
                            return;
                        }
                    }
                    if (s.picking
                            || s.attachment != null
                            || (s.customInput != null && s.customInput.length() > 0)) {
                        next.clear();
                        s.setStatus("Finish the open draft before using voice.");
                        return;
                    }
                    if (s.waiting.size() >= 3) {
                        next.clear();
                        s.setStatus("Three commands waiting · Say “Hey Riff, stop” to cancel");
                        return;
                    }
                    s.waiting.add(next);
                    s.drainSpeech();
                });
    }

    private boolean acceptSpeech(Spoken item) {
        return activeInstance == this
                && voiceAllowed()
                && HandsFreeService.active
                && item.account.equals(userId)
                && item.app.equals(RiffAccessibilityService.lastPackage)
                && SystemClock.elapsedRealtime() < item.expires;
    }

    private void drainSpeech() {
        ui.removeCallbacks(drainSpeech);
        while (!waiting.isEmpty() && !acceptSpeech(waiting.peek())) waiting.remove().clear();
        if (waiting.isEmpty()) return;
        if (taskInProgress || transcribing) {
            ui.postDelayed(drainSpeech, 220);
            return;
        }
        Spoken item = waiting.remove();
        if (picking || attachment != null || (customInput != null && customInput.length() > 0)) {
            item.clear();
            clearSpeech();
            setStatus("Waiting for you to finish this draft.");
            return;
        }
        if (item.words != null) {
            voiceTask(item.app, item.words);
            if (!waiting.isEmpty()) ui.postDelayed(drainSpeech, 300);
            return;
        }
        if (panel == null) {
            ensureAssistant();
            voiceOpened = true;
        }
        if (panel == null) {
            item.clear();
            return;
        }
        transcribing = true;
        sayLine("");
        showLoading(true, "Working…");
        int epoch = speechEpoch;
        workers.execute(
                () -> {
                    try {
                        if (epoch != speechEpoch || !acceptSpeech(item)) return;
                        JSONObject out =
                                post(
                                        new JSONObject()
                                                .put("action", "transcribe")
                                                .put(
                                                        "wav",
                                                        android.util.Base64.encodeToString(
                                                                item.wav,
                                                                android.util.Base64.NO_WRAP)),
                                        17500);
                        String words = VoiceRules.strip(out.optString("text", ""));
                        ui.post(
                                () -> {
                                    if (epoch != speechEpoch) return;
                                    if (!acceptSpeech(item)) {
                                        if (panel != null
                                                && item.account.equals(userId)
                                                && item.app.equals(
                                                        RiffAccessibilityService.lastPackage))
                                            sayLine("Command expired · Please speak again");
                                        return;
                                    }
                                    if (words.isEmpty()) {
                                        sayLine("No words detected · Say “Hey Riff” again");
                                        return;
                                    }
                                    if (taskInProgress) {
                                        waiting.addFirst(new Spoken(item.app, words, null));
                                        return;
                                    }
                                    if (attachment == null
                                            && customInput != null
                                            && customInput.length() == 0)
                                        voiceTask(item.app, words);
                                    else setStatus("Finish your draft before using voice.");
                                });
                    } catch (Exception error) {
                        ui.post(
                                () -> {
                                    if (epoch == speechEpoch
                                            && panel != null
                                            && item.account.equals(userId)
                                            && !taskInProgress) {
                                        sayLine("Voice command");
                                        problem(error, "");
                                    }
                                });
                    } finally {
                        item.clear();
                        ui.post(
                                () -> {
                                    if (epoch == speechEpoch) {
                                        transcribing = false;
                                        ui.postDelayed(drainSpeech, 260);
                                    }
                                });
                    }
                });
    }

    private void voiceTask(String pkg, String command) {
        Commands.Kind kind = Commands.parse(command).kind;
        if (taskInProgress
                && kind != Commands.Kind.STOP
                && kind != Commands.Kind.VOICE_OFF
                && kind != Commands.Kind.STOP_COUNT) return;
        if ((picking || attachment != null)
                && kind != Commands.Kind.STOP
                && kind != Commands.Kind.VOICE_OFF)
            return; // A photo is only shared by explicit typed submit.
        boolean needsPanel =
                kind == Commands.Kind.ASK
                        || kind == Commands.Kind.REPLY
                        || kind == Commands.Kind.HELP
                        || kind == Commands.Kind.PLAN;
        boolean minimized = panel == null || voiceOpened;
        if (needsPanel && panel == null) {
            ensureAssistant();
            if (panel == null) return;
        }
        compactVoice = minimized && !needsPanel;
        voiceOpened = false;
        if (panel == null) {
            capturedPackage = pkg;
            activeMode = "assistant";
        }
        handlePromptSend(command);
        sayLine("");
    }

    static void windowChanged(String pkg, boolean supported) {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(
                    () -> {
                        if (s.picking) return;
                        s.removePointer();
                        s.previous = "";
                        s.voiceReceipt = "";
                        if (!TaskPlan.BLINKIT.equals(pkg)) {
                            s.reviewUntil = 0;
                            s.lastShopQuery = "";
                        }
                        if (!pkg.equals(s.counterPkg)) s.stopCounter();
                        if (!pkg.equals(s.scrollingPkg)) s.stopAutoScroll(false);
                        if (s.panel != null && !s.capturedPackage.equals(pkg)) {
                            if (((!s.localAction
                                                    && SystemClock.elapsedRealtime()
                                                            > s.keepReceiptUntil)
                                            || !supported)
                                    && !s.capturedPackage.isEmpty()) s.closePanel();
                            else s.capturedPackage = pkg;
                        }
                    });
    }

    private void offerVoice(boolean explicit) {
        if (HandsFreeService.active || cachedCredits == 0 || !running) return;
        SharedPreferences p = getSharedPreferences("riff", MODE_PRIVATE);
        if (!explicit && !p.getBoolean("voiceConsent3", p.getBoolean("voiceConsent2", true))) {
            setStatus("Voice off · Type “enable voice” to start");
            return;
        }
        try {
            boolean needsConsent =
                    !p.getBoolean("voiceConsent3", false)
                            || checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                                    != android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (needsConsent && panel != null) closePanel();
            startActivity(
                    new Intent(this, VoiceCaptureActivity.class)
                            .addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK
                                            | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Exception ex) {
            setStatus("Allow voice from an unlocked screen with “enable voice”");
        }
    }

    private void onBubbleTap(boolean forceDoubleTap) {
        long now = SystemClock.uptimeMillis();
        if (now - lastTapHandledAt < 160 || picking) return;
        lastTapHandledAt = now;
        ui.removeCallbacks(pendingHide);
        visibility.show();
        if (panel != null) {
            compactVoice = false;
            voiceOpened = false;
            if (forceDoubleTap && !"assistant".equals(activeMode)) {
                switchMode("assistant");
                return;
            }
            if (!forceDoubleTap && "assistant".equals(activeMode)) {
                switchMode("reply");
                return;
            }
            closePanel();
            return;
        }
        boolean assistantMode = forceDoubleTap ? !bubbleAssistantTheme : bubbleAssistantTheme;
        activeMode = assistantMode ? "assistant" : "reply";
        capturedPackage = RiffAccessibilityService.lastPackage;
        lastCapturedChat = "";
        applyBubbleTheme(assistantMode);
        openPanel();
        if (panel == null) return;
        if (cachedCredits == 0) {
            showTopUpCard("Your balance is empty.", 1);
            return;
        }
        if (!assistantMode) {
            if (RiffAccessibilityService.lastDetectedChatMode) triggerReplyGeneration("", "");
            else showGenerateReplyButton();
        } else {
            setStatus(HandsFreeService.active ? "● Listening" : "Speak or type below");
            offerVoice(false);
            if (!voiceReceipt.isEmpty() && SystemClock.elapsedRealtime() - receiptAt < 30000)
                localResult(voiceReceipt, requestSeq);
            voiceReceipt = "";
        }
    }

    private void ensureAssistant() {
        if (panel == null) {
            activeMode = "assistant";
            capturedPackage = RiffAccessibilityService.lastPackage;
            applyBubbleTheme(true);
            openPanel();
        } else if (!activeMode.equals("assistant")) switchMode("assistant");
    }

    private void switchMode(String nextMode) {
        if (nextMode.equals(activeMode) || panel == null) return;
        clearSpeech();
        sayLine("");
        voiceOpened = false;
        requestSeq++;
        taskInProgress = false;
        localAction = false;
        compactVoice = false;
        gestureMode(false);
        activeMode = nextMode;
        lastPrompt = "";
        lastCapturedChat = "";
        lastContext = "chat";
        customInput.setHint("Ask or command Riff…");
        boolean assistant = nextMode.equals("assistant");
        applyBubbleTheme(assistant);
        styleModeTabs();
        clearResultsCompact();
        showLoading(false, null);
        customInput.setText("");
        attachment = null;
        photoBtn.setText("＋ Photo");
        if (toneBar != null) toneBar.setVisibility(assistant ? View.GONE : View.VISIBLE);
        if (quickBar != null) quickBar.setVisibility(View.GONE);
        if (inputRow != null) inputRow.setVisibility(View.VISIBLE);
        if (cachedCredits == 0) {
            showTopUpCard("Your balance is empty.", 1);
            return;
        }
        if (!assistant) showGenerateReplyButton();
        else {
            setStatus(HandsFreeService.active ? "● Listening" : "Speak or type below");
            offerVoice(false);
        }
    }

    static void selectedPhoto(int seq, String jpeg) {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(
                    () -> {
                        s.picking = false;
                        if (s.panel != null) s.panel.setVisibility(View.VISIBLE);
                        if (s.requestSeq != seq || s.photoBtn == null) return;
                        s.attachment = jpeg;
                        s.photoBtn.setText(jpeg == null ? "＋ Photo" : "Photo ×");
                        s.setStatus(
                                jpeg == null
                                        ? "No photo attached"
                                        : "Photo attached · Ask about it or type /edit …");
                    });
    }

    private void choosePhoto() {
        if (taskInProgress || picking) return;
        if (attachment != null) {
            selectedPhoto(requestSeq, null);
            return;
        }
        if (cachedCredits == 0) {
            showTopUpCard("No credits left.", 1);
            return;
        }
        hideKeyboardAndUnfocus();
        picking = true;
        panel.setVisibility(View.INVISIBLE);
        try {
            startActivity(
                    new Intent(this, AttachmentActivity.class)
                            .putExtra("seq", requestSeq)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ex) {
            picking = false;
            panel.setVisibility(View.VISIBLE);
            setStatus("No photo picker available");
        }
    }

    private void showGenerateReplyButton() {
        if (panel == null || resultsBox == null) return;
        clearResultsCompact();
        setStatus("Tap below to generate 3 replies for this screen");
        TextView genBtn = pill("✨  Generate 3 Replies · 1 credit", true);
        genBtn.setGravity(Gravity.CENTER);
        genBtn.setOnClickListener(v -> triggerReplyGeneration("", customInput == null ? "" : customInput.getText().toString().trim()));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, dp(38));
        glp.topMargin = dp(4);
        resultsBox.addView(genBtn, glp);
        if (resultsScroll != null) resultsScroll.setVisibility(View.VISIBLE);
        refreshPanelLayout();
    }

    private void clearResultsCompact() {
        if (resultsBox != null) resultsBox.removeAllViews();
        if (resultsScroll != null) {
            resultsScroll.scrollTo(0, 0);
            resultsScroll.setVisibility(View.GONE);
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        }
        refreshPanelLayout();
    }

    private void refreshPanelLayout() {
        // WRAP_CONTENT already schedules window measurement. Avoid successive binder relayouts.
        if (panel != null && !panel.isLayoutRequested()) panel.requestLayout();
    }

    private void styleModeTabs() {
        if (tabReply == null || tabAssistant == null) return;
        boolean isReply = "reply".equals(activeMode);
        styleTab(tabReply, isReply, "#FF6B35");
        styleTab(tabAssistant, !isReply, "#E53935");
        if (sendBtn != null) {
            GradientDrawable sendBg = new GradientDrawable();
            sendBg.setColor(Color.parseColor(isReply ? "#FF6B35" : "#E53935"));
            sendBg.setCornerRadius(dp(14));
            sendBtn.setBackground(sendBg);
        }
    }

    private void styleTab(TextView tab, boolean active, String activeHex) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        if (active) {
            g.setColor(Color.parseColor(activeHex));
            tab.setTextColor(Color.WHITE);
        } else {
            g.setColor(Color.TRANSPARENT);
            tab.setTextColor(Color.parseColor("#6B6472"));
        }
        tab.setBackground(g);
    }

    // ==================== INSTANT LOCAL DEVICE COMMAND ROUTER (0 CREDITS) ====================

    private void handlePromptSend(String raw) {
        String command = raw.trim();
        Commands c = Commands.parse(command);
        if (c.kind == Commands.Kind.STOP
                || c.kind == Commands.Kind.STOP_COUNT
                || c.kind == Commands.Kind.VOICE_OFF
                || c.kind == Commands.Kind.CLEAR) {
            clearSpeech();
            sayLine("");
            requestSeq++;
            taskInProgress = false;
            localAction = false;
            gestureMode(false);
            showLoading(false, null);
            clearResultsCompact();
            if (c.kind == Commands.Kind.VOICE_OFF) {
                getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", false).apply();
                stopService(new Intent(this, HandsFreeService.class));
                setStatus("Voice off · Type “enable voice” to start");
            } else if (c.kind == Commands.Kind.CLEAR) {
                previous = "";
                lastShopQuery = "";
                reviewUntil = 0;
                attachment = null;
                photoBtn.setText("＋ Photo");
                setStatus("Conversation cleared");
            } else {
                boolean counted = counter != null;
                stopCounter();
                if (c.kind == Commands.Kind.STOP) stopAutoScroll(false);
                setStatus(
                        counted
                                ? "Counted " + reels.total + " videos · Counter stopped"
                                : "Stopped");
            }
            return;
        }
        if (taskInProgress || picking) return;
        if (c.kind == Commands.Kind.VOICE_ON) {
            ensureAssistant();
            offerVoice(true);
            return;
        }
        if (c.kind == Commands.Kind.REPLY && !"reply".equals(activeMode)) {
            switchMode("reply");
            return;
        }
        if ("reply".equals(activeMode) && c.kind == Commands.Kind.ASK) {
            triggerReplyGeneration("", command);
            return;
        }
        if (c.kind == Commands.Kind.REPLY) {
            triggerReplyGeneration("", "");
            return;
        }
        ensureAssistant();
        runTask(command, false);
    }

    private void triggerAssistantCommand(String command) {
        handlePromptSend(command);
    }

    private void triggerReplyGeneration(String unused, String instruction) {
        if (!taskInProgress && "reply".equals(activeMode)) runTask(instruction, true);
    }

    private void gestureMode(boolean on) {
        if (panelLp == null || panel == null) return;
        if (on) {
            panelLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            panelLp.alpha = .72f;
        } else {
            panelLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            panelLp.alpha = 1;
        }
        try {
            wm.updateViewLayout(panel, panelLp);
        } catch (Exception ignored) {
        }
    }

    private void runTask(String raw, boolean reply) {
        if (panel == null || taskInProgress || picking) return;
        removePointer();
        if (cachedCredits == 0) {
            showTopUpCard("Your balance is empty.", 1);
            return;
        }
        if (customInput.hasFocus()) hideKeyboardAndUnfocus();
        if (raw.length() > 1500) {
            setStatus("Shorten your command to 1,500 characters");
            return;
        }
        int seq = ++requestSeq;
        String who = userId;
        String pkg = RiffAccessibilityService.lastPackage;
        capturedPackage = pkg;
        String photo = reply ? null : attachment;
        Commands original = Commands.parse(raw);
        Shortcuts alias =
                original.kind == Commands.Kind.SHORTCUT ? Shortcuts.parse(original.arg) : null;
        String route = raw;
        if (!reply && photo == null && alias != null && !alias.erase && alias.target.isEmpty()) {
            String action =
                    getSharedPreferences("riff-shortcuts", 0).getString(who + "." + alias.name, "");
            if (Shortcuts.permitted(action)) route = action;
        }
        Commands c = Commands.parse(route);
        boolean local = !reply && photo == null && c.kind != Commands.Kind.ASK;
        localAction = local;
        taskInProgress = true;
        clearResultsCompact();
        showLoading(
                true,
                reply
                        ? "Reading this conversation…"
                        : local
                                ? "Running…"
                                : photo != null ? "Working on your photo…" : "Thinking…");
        lastPrompt = raw;
        sayLine(raw.isEmpty() ? "" : "You  ·  " + shorten(raw, 165));
        setStatus(reply ? "Reply · " + tone : "");
        if (local) {
            sendBtn.setText("■");
            sendBtn.setContentDescription("Stop task");
        }
        String history = SystemClock.elapsedRealtime() - previousAt < 300000 ? previous : "";
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        workers.execute(
                () -> {
                    try {
                        if (a == null || !a.matches(pkg))
                            throw new ApiProblem(
                                    409, "Open an enabled, unlocked app and try again.", 1);
                        if (seq != requestSeq || !who.equals(userId)) return;
                        if (local) {
                            ensureCreditsForLocal();
                            if (seq != requestSeq
                                    || !who.equals(userId)
                                    || !a.matches(pkg)
                                    || cachedCredits <= 0) returnOrPause();
                            String screen =
                                    a.home(pkg)
                                                    || c.kind == Commands.Kind.HELP
                                                    || c.kind == Commands.Kind.SHORTCUT
                                                    || c.kind == Commands.Kind.OPEN
                                                    || c.kind == Commands.Kind.HOME
                                                    || c.kind == Commands.Kind.PLAN
                                            ? ""
                                            : a.visibleLabels();
                            if (a.checkRestrictedScreen(screen, pkg) != null)
                                throw new ApiProblem(403, "Paused on a sensitive screen.", 1);
                            if (seq != requestSeq || !a.matches(pkg)) returnOrPause();
                            ui.post(
                                    () -> {
                                        if (seq == requestSeq
                                                && (c.kind == Commands.Kind.FIRST
                                                        || c.kind == Commands.Kind.MOVE
                                                        || c.kind == Commands.Kind.NEXT
                                                        || c.kind == Commands.Kind.PREV
                                                        || c.kind == Commands.Kind.LEFT
                                                        || c.kind == Commands.Kind.RIGHT))
                                            gestureMode(true);
                                    });
                            if (c.kind == Commands.Kind.PLAN
                                    || c.kind == Commands.Kind.CART_REVIEW) {
                                plan(a, pkg, c, seq, who);
                                return;
                            }
                            String result = perform(a, pkg, screen, c, seq);
                            if (result != null && !result.startsWith("Command unavailable")) {
                                deductCreditAsync();
                            }
                            ui.post(
                                    () -> {
                                        if (seq != requestSeq || !who.equals(userId)) return;
                                        localAction = false;
                                        taskInProgress = false;
                                        gestureMode(false);
                                        showLoading(false, null);
                                        if (panel == null) {
                                            if (c.kind == Commands.Kind.START_COUNT
                                                    && result != null
                                                    && result.startsWith("Counting")
                                                    && pkg.equals(RiffAccessibilityService.lastPackage)) {
                                                startCounter(pkg, screen);
                                            } else if (c.kind == Commands.Kind.AUTO
                                                    && result != null
                                                    && result.startsWith("Auto-scroll")
                                                    && pkg.equals(RiffAccessibilityService.lastPackage)) {
                                                startAutoScroll(c.arg.isEmpty() ? 6 : Integer.parseInt(c.arg));
                                            } else if (result != null && !result.isEmpty()) {
                                                Toast.makeText(RiffBubbleService.this, result, Toast.LENGTH_SHORT).show();
                                            }
                                            return;
                                        }
                                        if (result == null) {
                                            setStatus("Couldn’t verify this action.");
                                            return;
                                        }
                                        if (c.kind == Commands.Kind.START_COUNT
                                                && result.startsWith("Counting")
                                                && pkg.equals(
                                                        RiffAccessibilityService.lastPackage)) {
                                            startCounter(pkg, screen);
                                            setStatus(result);
                                        } else if (c.kind == Commands.Kind.AUTO
                                                && result.startsWith("Auto-scroll")
                                                && pkg.equals(
                                                        RiffAccessibilityService.lastPackage)) {
                                            startAutoScroll(
                                                    c.arg.isEmpty() ? 6 : Integer.parseInt(c.arg));
                                            setStatus(result);
                                        } else localResult(result, seq);
                                        if (c.kind == Commands.Kind.OPEN
                                                || c.kind == Commands.Kind.REELS
                                                || c.kind == Commands.Kind.SHORTS)
                                            keepReceiptUntil = SystemClock.elapsedRealtime() + 1800;
                                        if (compactVoice) {
                                            voiceReceipt = result;
                                            receiptAt = SystemClock.elapsedRealtime();
                                            ui.postDelayed(
                                                    () -> {
                                                        if (compactVoice
                                                                && requestSeq == seq
                                                                && panel != null
                                                                && !customInput.hasFocus()
                                                                && customInput.length() == 0)
                                                            closePanel();
                                                    },
                                                    3600);
                                        }
                                    });
                            return;
                        }
                        String text = "";
                        List<String> images = new ArrayList<>();
                        String replyKind = "chat";
                        if (reply) {
                            boolean home = a.home(pkg);
                            String chat = home ? "" : a.readVisibleChat();
                            String labels =
                                    home || chat.startsWith("VISIBLE_CHAT_ONLY")
                                            ? ""
                                            : a.visibleLabels();
                            replyKind = ScreenContext.forReply(home, pkg, labels, chat, raw);
                            if ("empty".equals(replyKind) && !home && (!labels.isEmpty() || !chat.isEmpty())) {
                                replyKind = "chat";
                            }
                            if ("empty".equals(replyKind)) {
                                ui.post(
                                        () -> {
                                            if (seq != requestSeq || panel == null) return;
                                            taskInProgress = false;
                                            showLoading(false, null);
                                            lastCapturedChat = "";
                                            lastContext = "draft";
                                            customInput.setHint("Describe what to write…");
                                            setStatus(
                                                    "Write a draft from a topic, or open a chat or"
                                                            + " post.");
                                        });
                                return;
                            }
                            if ("post".equals(replyKind)) {
                                if (a.checkRestrictedScreen(labels, pkg) != null)
                                    throw new ApiProblem(403, "Screen help is paused here.", 1);
                                text = labels;
                                if (Build.VERSION.SDK_INT >= 34 && a.matches(pkg)) {
                                    String shot = a.captureScreenshotDataUrl();
                                    if (shot != null) images.add(shot);
                                }
                                if (images.isEmpty() && labels.length() < 50 && raw.isEmpty())
                                    throw new ApiProblem(
                                            422,
                                            "Describe the post to get three comment ideas.",
                                            1);
                            } else text = "chat".equals(replyKind) ? (chat.isEmpty() ? labels : chat) : raw;
                        } else if (photo == null
                                && raw.toLowerCase(Locale.ROOT).contains("4 screens")
                                && pkg.toLowerCase(Locale.ROOT)
                                        .matches(".*(photos|gallery|files).*")
                                && Build.VERSION.SDK_INT >= 34) {
                            verifyBalance();
                            if (seq != requestSeq || !a.matches(pkg)) returnOrPause();
                            ui.post(
                                    () -> {
                                        if (seq == requestSeq) {
                                            gestureMode(true);
                                            setStatus("Scanning up to 4 views…");
                                        }
                                    });
                            RiffAccessibilityService.ScreenScanResult scan;
                            try {
                                scan =
                                        a.deepScanScreen(
                                                pkg, () -> requestSeq == seq && cachedCredits > 0);
                            } finally {
                                ui.post(
                                        () -> {
                                            if (seq == requestSeq) gestureMode(false);
                                        });
                            }
                            text = scan.text;
                            images.addAll(scan.images);
                            if (images.isEmpty())
                                throw new ApiProblem(
                                        422, "Couldn’t capture a clear photo grid.", 1);
                        } else if (photo == null
                                && !raw.startsWith("/image ")
                                && !raw.toLowerCase(Locale.ROOT).startsWith("remember ")
                                && !a.home(pkg)
                                && Commands.screenNeeded(raw)) {
                            text = a.visibleLabels();
                            if (a.checkRestrictedScreen(text, pkg) != null)
                                throw new ApiProblem(403, "Screen help is paused here.", 1);
                            if (Build.VERSION.SDK_INT >= 34) {
                                String img = a.captureScreenshotDataUrl();
                                if (img != null) images.add(img);
                            }
                            if (text.isEmpty() && images.isEmpty())
                                throw new ApiProblem(
                                        422,
                                        "I can’t read this screen. Attach a photo or paste the"
                                                + " text.",
                                        1);
                        }
                        if (a.checkRestrictedScreen(text, pkg) != null)
                            throw new ApiProblem(403, "Paused on a sensitive screen.", 1);
                        if (seq != requestSeq || !who.equals(userId)) return;
                        if (!a.matches(pkg)) returnOrPause();
                        String snapshot = text;
                        String context = replyKind;
                        JSONObject body =
                                new JSONObject()
                                        .put("mode", reply ? "reply" : "assistant")
                                        .put("replyContext", context)
                                        .put("text", shorten(text, 8800))
                                        .put("platform", a.home(pkg) ? "Android Home" : pkg)
                                        .put("language", language)
                                        .put("tone", tone)
                                        .put(
                                                "goal",
                                                reply
                                                        ? "post".equals(context)
                                                                ? "Write 3 public comments about"
                                                                      + " this post. Do not invent"
                                                                      + " a DM."
                                                                : "draft".equals(context)
                                                                        ? "Write three standalone"
                                                                                + " drafts for this"
                                                                                + " topic."
                                                                        : "Reply to the latest"
                                                                              + " incoming message"
                                                        : shorten(raw, 1180))
                                        .put("custom", raw)
                                        .put("autoMemory", autoMemory);
                        if (photo != null) body.put("attachment", photo);
                        if (!images.isEmpty()) body.put("images", new JSONArray(images));
                        if (!reply
                                && !history.isEmpty()
                                && photo == null
                                && !raw.startsWith("/image ")
                                && images.isEmpty()
                                && text.isEmpty()) body.put("previousSteps", history);
                        JSONObject response = post(body, 110000);
                        if (seq != requestSeq || !who.equals(userId)) return;
                        JSONArray suggestions = response.getJSONArray("suggestions");
                        int left = response.getInt("creditsRemaining");
                        if (reply && !a.matches(pkg))
                            throw new ApiProblem(
                                    409,
                                    "Switched app before reply finished. Tap Riff again.",
                                    1);
                        String image = response.optString("generatedImageUrl", "");
                        String answer = suggestions.getJSONObject(0).getString("text");
                        ui.post(
                                () -> {
                                    if (seq != requestSeq || panel == null || !who.equals(userId))
                                        return;
                                    taskInProgress = false;
                                    if (reply) {
                                        lastContext = context;
                                        lastCapturedChat = "chat".equals(context) ? snapshot : "";
                                        showReplySuggestions(suggestions, left, seq);
                                    } else {
                                        if (photo != null) {
                                            attachment = null;
                                            photoBtn.setText("＋ Photo");
                                        }
                                        previous =
                                                photo == null && image.isEmpty()
                                                        ? "User: "
                                                                + shorten(raw, 320)
                                                                + "\nAssistant: "
                                                                + shorten(answer, 800)
                                                        : "";
                                        previousAt = SystemClock.elapsedRealtime();
                                        showAssistantAnswer(suggestions, left, seq, image);
                                    }
                                });
                    } catch (Exception e) {
                        ui.post(
                                () -> {
                                    if (seq == requestSeq && who.equals(userId))
                                        problem(e, reply ? "" : raw);
                                });
                    }
                });
    }

    private static void returnOrPause() throws ApiProblem {
        throw new ApiProblem(
                409, "The active app changed or is locked. Nothing else was attempted.", 1);
    }

    private void localResult(String text, int seq) {
        try {
            showAssistantAnswer(
                    new JSONArray()
                            .put(new JSONObject().put("label", "Command result").put("text", text)),
                    -1,
                    seq);
        } catch (Exception e) {
            setStatus(text);
        }
    }

    private void stage(int seq, String label) {
        ui.post(
                () -> {
                    if (seq != requestSeq || panel == null || loadingRow == null) return;
                    TextView text = loadingRow.findViewWithTag("loadText");
                    if (text != null) text.setText("  " + label);
                });
    }

    private volatile String lastShopQuery = "", shopOwner = "";
    private volatile long reviewUntil;

    private void rememberQuery(String pkg, String query, String report, int seq) {
        if (!TaskPlan.BLINKIT.equals(pkg)
                || seq != requestSeq
                || report == null
                || !report.matches("^(Entered|Submitted).*")) return;
        lastShopQuery = query;
        shopOwner = userId;
        reviewUntil = SystemClock.elapsedRealtime() + 60000;
    }

    private void plan(
            RiffAccessibilityService a, String from, Commands c, int seq, String account) {
        boolean follow = c.kind == Commands.Kind.CART_REVIEW;
        if (follow
                && (!TaskPlan.BLINKIT.equals(from)
                        || SystemClock.elapsedRealtime() >= reviewUntil
                        || !account.equals(shopOwner))) {
            finishPlan(seq, "Search in Blinkit first, then say “add it to cart” within a minute.");
            return;
        }
        TaskPlan spec = follow ? TaskPlan.review(lastShopQuery) : TaskPlan.parse(c.arg);
        if (spec == null) {
            finishPlan(seq, "Say “Open Blinkit and search for water bottle”.");
            return;
        }
        String dest = spec.app.isEmpty() ? from : a.targetApp(spec.app);
        String title = spec.app.isEmpty() ? "current app" : spec.app;
        java.util.function.BooleanSupplier live =
                () -> requestSeq == seq && account.equals(userId) && running && cachedCredits > 0;
        if (dest == null
                || a.home(dest)
                || RiffAccessibilityService.disabledPackages.contains(dest)) {
            finishPlan(seq, "Choose an installed app and enable it in Riffli → Apps.");
            return;
        }
        if (spec.cart && !TaskPlan.BLINKIT.equals(dest)) {
            finishPlan(seq, "Use “Open Blinkit and search for …” for a cart review.");
            return;
        }
        if (!live.getAsBoolean() || !a.matches(from)) {
            finishPlan(seq, "App changed · Stopped.");
            return;
        }
        if (!dest.equals(from)) {
            stage(seq, "1 / 3  ·  Opening " + title);
            if (!a.launchTarget(dest)) {
                finishPlan(seq, "Couldn’t open " + title + ". Check Apps in Riffli.");
                return;
            }
            for (int i = 0; i < 32 && live.getAsBoolean() && !a.matches(dest); i++)
                SystemClock.sleep(110);
        }
        if (!live.getAsBoolean()
                || !a.matches(dest)
                || a.checkRestrictedScreen(a.visibleLabels(), dest) != null) {
            finishPlan(seq, "I couldn’t verify the destination. Search paused.");
            return;
        }
        stage(seq, "2 / 3  ·  Searching for " + shorten(spec.query, 45));
        String report =
                follow ? "Entered search · " + spec.query : a.search(spec.query, dest, live);
        if (!follow) rememberQuery(dest, spec.query, report, seq);
        if (!live.getAsBoolean()) return;
        if (report == null) {
            finishPlan(
                    seq,
                    "I couldn’t verify a search field in "
                            + title
                            + ". Select the search box and ask again.");
            return;
        }
        if (!spec.cart || !report.matches("^(Entered|Submitted).*")) {
            finishPlan(seq, title + " · " + report);
            return;
        }
        String note =
                spec.preference.isEmpty()
                        ? "Checkout stays with you."
                        : "Choose " + spec.preference + " at checkout if available.";
        stage(seq, "3 / 3  ·  Matching names and prices");
        List<String> last = Collections.emptyList();
        for (int i = 0; i < 10 && live.getAsBoolean() && a.matches(dest); i++) {
            SystemClock.sleep(240);
            if (!live.getAsBoolean()
                    || !a.matches(dest)
                    || a.checkRestrictedScreen(a.visibleLabels(), dest) != null) break;
            List<String> cards = a.reviewProducts(spec.query);
            if (!cards.isEmpty() && last.equals(cards)) {
                ui.post(
                        () -> {
                            if (!live.getAsBoolean()
                                    || panel == null
                                    || !dest.equals(RiffAccessibilityService.lastPackage)) return;
                            localAction = false;
                            taskInProgress = false;
                            compactVoice = false;
                            showLoading(false, null);
                            gestureMode(false);
                            quickBar.setVisibility(View.GONE);
                            setStatus("Choose one to add · " + note);
                            resultsBox.removeAllViews();
                            resultsScroll.setVisibility(View.VISIBLE);
                            long expires = SystemClock.elapsedRealtime() + 25000;
                            for (String card : cards) {
                                TextView choice = pill(card, false);
                                choice.setSingleLine(false);
                                choice.setMaxLines(6);
                                choice.setTextSize(12);
                                choice.setText("Add 1   ·   " + card);
                                choice.setFilterTouchesWhenObscured(true);
                                choice.setOnClickListener(
                                        v -> {
                                            if (seq != requestSeq || taskInProgress) return;
                                            if (!live.getAsBoolean()
                                                    || SystemClock.elapsedRealtime() > expires) {
                                                clearResultsCompact();
                                                setStatus("Selection expired. Search again.");
                                                return;
                                            }
                                            reviewUntil = 0;
                                            lastShopQuery = "";
                                            int id = ++requestSeq;
                                            taskInProgress = true;
                                            clearResultsCompact();
                                            showLoading(true, "Checking item and price…");
                                            workers.execute(
                                                    () -> {
                                                        try {
                                                            verifyBalance();
                                                            if (requestSeq != id
                                                                    || !account.equals(userId))
                                                                return;
                                                            String result =
                                                                    a.addReviewed(
                                                                            spec.query,
                                                                            card,
                                                                            () ->
                                                                                    requestSeq == id
                                                                                            && account
                                                                                                    .equals(
                                                                                                            userId)
                                                                                            && cachedCredits
                                                                                                    > 0);
                                                            finishPlan(id, result + " " + note);
                                                        } catch (Exception e) {
                                                            ui.post(
                                                                    () -> {
                                                                        if (requestSeq == id)
                                                                            problem(e, "");
                                                                    });
                                                        }
                                                    });
                                        });
                                LinearLayout.LayoutParams lp =
                                        new LinearLayout.LayoutParams(-1, -2);
                                lp.topMargin = dp(4);
                                resultsBox.addView(choice, lp);
                            }
                            refreshPanelLayout();
                        });
                return;
            }
            last = cards;
        }
        finishPlan(
                seq,
                report
                        + " No single priced product card was verified. Choose the variant in"
                        + " Blinkit. Nothing added. "
                        + note);
    }

    private void finishPlan(int seq, String result) {
        ui.post(
                () -> {
                    if (requestSeq != seq || panel == null) return;
                    taskInProgress = false;
                    localAction = false;
                    compactVoice = false;
                    gestureMode(false);
                    localResult(result, seq);
                });
    }

    private View pointer;

    private void removePointer() {
        if (pointer != null) {
            try {
                wm.removeViewImmediate(pointer);
            } catch (Exception ignored) {
            }
            pointer = null;
        }
    }

    private void point(int seq, String pkg, Rect r) {
        if (seq != requestSeq || panel == null || !pkg.equals(RiffAccessibilityService.lastPackage))
            return;
        removePointer();
        View halo = new View(this);
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(14));
        ring.setStroke(dp(3), 0xFFF14A33);
        ring.setColor(0x12FF5B31);
        halo.setBackground(ring);
        WindowManager.LayoutParams lp =
                new WindowManager.LayoutParams(
                        r.width() + dp(8),
                        r.height() + dp(8),
                        overlayType(),
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = Math.max(0, r.left - dp(4));
        lp.y = Math.max(0, r.top - dp(4));
        lp.alpha = .68f;
        try {
            wm.addView(halo, lp);
            pointer = halo;
            ui.postDelayed(
                    () -> {
                        if (pointer == halo) removePointer();
                    },
                    2800);
        } catch (RuntimeException ignored) {
            removePointer();
        }
    }

    private String perform(
            RiffAccessibilityService a, String pkg, String screen, Commands c, int seq) {
        if (seq != requestSeq || cachedCredits < 1 || !a.matches(pkg)) return "Task paused.";
        String q = c.arg;
        switch (c.kind) {
            case SHORTCUT:
                {
                    Shortcuts shortcut = Shortcuts.parse(q);
                    if (shortcut == null || shortcut.name.isEmpty())
                        return "Use learn shortcut focus = open YouTube.";
                    SharedPreferences prefs = getSharedPreferences("riff-shortcuts", 0);
                    String key = userId + "." + shortcut.name;
                    if (shortcut.erase) {
                        prefs.edit().remove(key).apply();
                        return "Removed shortcut “" + shortcut.name + "”.";
                    }
                    if (shortcut.target.isEmpty())
                        return "No shortcut with that name. Use learn shortcut focus = open"
                                + " YouTube.";
                    if (!Shortcuts.permitted(shortcut.target))
                        return "Choose app launch, search, Reels, Shorts, Home, highlight or a"
                                + " timer. No personal details.";
                    if (!prefs.contains(key) && prefs.getAll().size() >= 30)
                        return "You have 30 shortcuts. Forget one first.";
                    prefs.edit().putString(key, shortcut.target).apply();
                    return "Learned “"
                            + shortcut.name
                            + "” → "
                            + shortcut.target
                            + ". Say “Hey Riff, run shortcut "
                            + shortcut.name
                            + "”.";
                }
            case NAVIGATE:
                return a.navigate(pkg, q, () -> seq == requestSeq && cachedCredits > 0);
            case HELP:
                return "Say “Hey Riff” before each command, or type.\n\n"
                        + "Open Instagram · Next reel · Count my reels · Stop counting\n\n"
                        + "Open Blinkit and search for water bottle and add it to cart ·"
                        + " Highlight Search · Tap Jobs\n\n"
                        + "Learn shortcut focus = open YouTube · Run shortcut focus · Forget"
                        + " shortcut focus\n\n"
                        + "Take a screenshot · Explain this screen · Write a caption for this"
                        + " reel · Research the latest jobs in Surat\n\n"
                        + "Stop · Stop listening · Enable voice";
            case GUIDE:
                {
                    if (a.home(pkg)) return "Open the target app first.";
                    Rect control = a.pointTo(pkg, q);
                    if (control == null || !a.matches(pkg))
                        return "I need one visible control with this exact label.";
                    ui.post(() -> point(seq, pkg, control));
                    return "Found “" + q + "” on this screen. Tap it to continue.";
                }
            case SCREENSHOT:
                {
                    if (Build.VERSION.SDK_INT < 34 || a.home(pkg))
                        return "Single-window screenshots need Android 14+ and an open app.";
                    Bitmap frame = a.capturePixels(pkg);
                    if (frame == null) return "This window couldn’t be captured.";
                    try {
                        if (requestSeq != seq
                                || !a.matches(pkg)
                                || a.checkRestrictedScreen(a.visibleLabels(), pkg) != null)
                            return "Capture cancelled.";
                        return saveBitmapToGallery(frame)
                                ? "Screenshot saved to Pictures / Riffli."
                                : "Couldn’t save to Pictures.";
                    } finally {
                        frame.recycle();
                    }
                }
            case FIRST:
            case MOVE:
                return a.playMove(pkg, q, () -> seq == requestSeq && cachedCredits > 0);
            case PRIVATE:
                {
                    String link = Commands.uniqueUrl(q);
                    if (link == null) link = Commands.uniqueUrl(screen);
                    if (link == null)
                        return "I need exactly one visible web link. Paste the intended https://"
                                + " link with “open in private mode”.";
                    return a.openUrlInChromeIncognito(link)
                            ? "Requested an isolated Chrome session for "
                                    + android.net.Uri.parse(link).getHost()
                                    + "."
                            : "Private tabs are unavailable in this Chrome version. The link stayed"
                                    + " closed.";
                }
            case START_COUNT:
                return ReelCounter.feed(pkg, screen)
                        ? "Counting from this video · Tap × to stop"
                        : "Open a Reel or Short with playback controls visible.";
            case AUTO:
                return ReelCounter.feed(pkg, screen)
                        ? "Auto-scroll · Up to 40 swipes. Tap Stop anytime."
                        : "Open a Reel or Short before starting auto-scroll.";
            case NEXT:
            case PREV:
            case LEFT:
            case RIGHT:
                {
                    boolean sent =
                            (c.kind == Commands.Kind.LEFT || c.kind == Commands.Kind.RIGHT)
                                    ? a.performHorizontalSwipe(c.kind == Commands.Kind.LEFT)
                                    : a.performVerticalSwipe(c.kind == Commands.Kind.NEXT);
                    if (!sent) return "Swipe interrupted.";
                    SystemClock.sleep(250);
                    if (!a.home(pkg) && a.matches(pkg) && !screen.equals(a.visibleLabels()))
                        return "Done.";
                    if (c.kind == Commands.Kind.LEFT || c.kind == Commands.Kind.RIGHT) {
                        if (a.clickVisibleButton(c.kind == Commands.Kind.LEFT ? "cancel" : "like"))
                            return c.kind == Commands.Kind.LEFT ? "Swiped left." : "Swiped right.";
                    }
                    return "Done.";
                }
            case TIMER:
                return a.openTool(true, q)
                        ? "Asked Clock to start a " + q + " second timer."
                        : "No compatible clock app.";
            case ALARM:
                return a.setAlarm(q)
                        ? "Alarm set for " + q + "."
                        : "Couldn’t open Clock to set alarm.";
            case CALENDAR:
                return a.addCalendarEvent(q)
                        ? "Opened Calendar to save “" + (q.isEmpty() ? "Event" : shorten(q, 45)) + "”."
                        : "No calendar app available.";
            case SETTINGS:
                return a.openSettingsPage(q)
                        ? "Opened requested Settings."
                        : "Settings unavailable.";
            case CALL:
                return a.dialNumber(q)
                        ? "Opened dialer for " + q + "."
                        : "Dialer unavailable.";
            case MAPS:
                return a.openTool(false, q)
                        ? "Requested a map for “" + q + "”."
                        : "No compatible maps app.";
            case HOME:
                return a.performHome() ? "Home requested." : "Home unavailable.";
            case BACK:
                return a.performBack() ? "Back requested." : "Back unavailable.";
            case RECENTS:
                return a.performRecents() ? "Recent apps requested." : "Recent apps unavailable.";
            case REELS:
            case SHORTS:
                return a.openFeed(
                                c.kind == Commands.Kind.SHORTS,
                                () -> requestSeq == seq && cachedCredits > 0)
                        ? "Selected the video tab."
                        : "Couldn’t verify the video tab. Check the app is enabled.";
            case OPEN:
                {
                    String link = Commands.uniqueUrl(q);
                    if (link != null)
                        return a.openUrlInBrowser(link)
                                ? "Browser requested."
                                : "No browser available.";
                    return a.openVerified(q);
                }
            case TYPE:
                return a.typeText(q, false)
                        ? "Draft inserted. Review it before sending."
                        : "Choose an empty message field first. I won’t overwrite a draft.";
            case SEARCH:
            case JOBS:
                {
                    String report = a.search(q, pkg, () -> requestSeq == seq && cachedCredits > 0);
                    rememberQuery(pkg, q, report, seq);
                    if (report != null) return report;
                    if (seq != requestSeq || !a.matches(pkg))
                        return "Search paused because the app changed.";
                    if (c.kind == Commands.Kind.JOBS)
                        return a.webSearch(q + " jobs posted this week")
                                ? "No job search field here. Requested a web search for “"
                                        + q
                                        + "”."
                                : "Search unavailable. Try the Jobs tab.";
                    if (pkg.contains("instagram") && q.matches("@?[a-z0-9_.]{1,30}"))
                        return a.openUrlInBrowser(
                                        "https://www.instagram.com/" + q.replace("@", "") + "/")
                                ? "Requested the Instagram profile for " + q + "."
                                : "Profile unavailable.";
                    return "No editable search field was exposed. Try “web search "
                            + shorten(q, 100)
                            + "”.";
                }
            case WEB:
                return a.webSearch(q)
                        ? "Requested a web search for “" + q + "”."
                        : "No browser available.";
            case UNMUTE:
                return a.adjustMute(true) ? "Audio unmuted." : "Couldn’t change audio.";
            case MUTE:
                return a.adjustMute(false) ? "Audio muted." : "Couldn’t change audio.";
            case TAP:
                return a.clickVisibleButton(q) ? "Tapped “" + q + "”." : "Couldn’t find “" + q + "” on screen.";
            case NOTE:
                return a.createNote(q) ? "Opened Notes with your note." : "No Notes app found.";
            case MATH:
                return evalSimpleMath(q);
            case PAUSE:
            case RESUME:
                return a.dispatchMediaKey(
                                c.kind == Commands.Kind.PAUSE
                                        ? KeyEvent.KEYCODE_MEDIA_PAUSE
                                        : KeyEvent.KEYCODE_MEDIA_PLAY)
                        ? "Playback control sent."
                        : "Playback control unavailable.";
            case MUSIC:
                return a.playOnSpotify(q) ? "Spotify request sent." : "Spotify unavailable.";
            case VIDEO:
                return a.searchYouTube(q, false)
                        ? "YouTube search requested for “" + q + "”."
                        : "YouTube unavailable.";
            default:
                return "Command unavailable.";
        }
    }

    private void setPanelFocusable(boolean focusable) {
        if (panel == null || panelLp == null || wm == null) return;
        int nextFlags =
                focusable
                        ? (WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
                        : (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        panelLp.softInputMode =
                focusable
                        ? (WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                                | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
                        : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        if (focusable) {
            // Keep floating bubble panel cleanly above the Android soft keyboard while typing
            panelLp.y = Math.min(panelLp.y, dp(52));
        } else {
            computePanelPosition(panelLp.width);
        }
        panelLp.flags = nextFlags;
        try {
            wm.updateViewLayout(panel, panelLp);
        } catch (Exception ignored) {
        }
    }

    private void hideKeyboardAndUnfocus() {
        if (customInput != null) {
            customInput.clearFocus();
            try {
                InputMethodManager imm =
                        (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(customInput.getWindowToken(), 0);
            } catch (Exception ignored) {
            }
        }
        setPanelFocusable(false);
    }

    private String[][] quickActionsForPackage(String pkg) {
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        if (reader != null && reader.home(pkg))
            return new String[][] {
                {"Commands", "show commands"},
                {"Open Instagram", "open instagram"},
                {"Open Blinkit", "open blinkit"},
                {"Open YouTube", "open youtube"},
                {"Timer · 5 min", "set a timer for 5 minutes"}
            };
        if (TaskPlan.BLINKIT.equals(pkg))
            return new String[][] {
                {
                    "Compare prices",
                    "Compare the visible products on this screen by unit price and pack size. Point"
                            + " out unclear fees."
                },
                {"Find search", "highlight search"},
                {"Commands", "show commands"}
            };
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        if (p.contains("chess"))
            return new String[][] {
                {"First move", "play first move"},
                {
                    "Explain board",
                    "Explain this visible chess position for practice. If uncertain, ask for FEN."
                }
            };
        if (p.contains("linkedin")
                || p.contains("indeed")
                || p.contains("naukri")
                || p.contains("apnatime"))
            return new String[][] {
                {
                    "Job fit",
                    "Analyze this visible role. List must-have skills, missing details and three"
                            + " questions for the recruiter."
                },
                {"Recruiter DM", "Draft a concise DM on this role. Never invent experience."},
                {
                    "Interview prep",
                    "Create 5 realistic interview questions from this job post and outline strong"
                            + " answers."
                }
            };
        if (p.contains("gallery") || p.contains("photos") || p.contains("files")) {
            return new String[][] {
                {
                    "🧹 What to delete?",
                    "Look at these photos and tell me which duplicates, screenshots, or blurry"
                            + " photos I should delete (give exact row/column)"
                },
                {"✨ Best photo", "Which photo here looks the sharpest and best to keep or post?"},
                {
                    "Scan 4 screens",
                    "Scan these photos across 4 screens. List likely duplicates and best picks by"
                        + " frame, row and column. Identify overlapping views without counting them"
                        + " twice."
                }
            };
        }
        if (p.contains("tinder") || p.contains("bumble") || p.contains("hinge")) {
            return new String[][] {
                {
                    "🔥 Roast & fix profile",
                    "Analyze this dating profile thoroughly: tell me which photos to keep/cut, and"
                            + " rewrite the bio/prompts to get more matches"
                },
                {
                    "💬 Opening line",
                    "Give me 1 standout, natural opening message based on this dating profile"
                },
                {
                    "⭐ Rate 1–10",
                    "Rate this dating profile honestly out of 10 with the top 3 improvements"
                }
            };
        }
        if (p.contains("youtube")) {
            return new String[][] {
                {"Count Shorts", "count my shorts"},
                {
                    "Hook ideas",
                    "Give three original hooks and a cut-by-cut edit plan based on this visible"
                            + " frame"
                },
                {
                    "📝 Short summary",
                    "Summarize this YouTube video/screen in 3–4 crisp bullet points"
                },
                {"💡 Comment idea", "Suggest 1 smart, natural comment for this video"},
                {"🔍 Key takeaways", "List the main actionable takeaways from this screen"}
            };
        }
        if (p.contains("instagram") || p.contains("musically")) {
            return new String[][] {
                {"Count Reels", "count my reels"},
                {
                    "Edit plan",
                    "Based on this visible frame, write a hook, shot list, caption and editing"
                            + " beats."
                },
                {
                    "Image prompt",
                    "Write an image prompt matching this visible post, including lens, lighting and"
                            + " framing."
                },
                {
                    "📝 Summarize",
                    "Briefly explain what this post/reel is about and the key takeaway"
                },
                {"💡 Caption / Comment", "Suggest a sharp, natural comment or caption for this"},
                {"🔥 Profile audit", "Analyze this profile/feed and suggest top improvements"}
            };
        }
        if (p.contains("gm") || p.contains("mail") || p.contains("outlook")) {
            return new String[][] {
                {
                    "✉️ Write email",
                    "Write a clear, polished, ready-to-send email reply for what's on screen"
                },
                {"📝 Summarize", "Summarize this email thread and list action items"},
                {"✨ Polish tone", "Rewrite this email so it sounds confident, polite, and concise"}
            };
        }
        return new String[][] {
            {"📝 Short summary", "Summarize what's on this screen clearly in short bullet points"},
            {"🔍 Analyze screen", "Analyze this screen and tell me the smartest next step"},
            {
                "✉️ Draft message",
                "Write a clean, ready-to-send email or message based on this screen"
            }
        };
    }

    private String evalSimpleMath(String expr) {
        try {
            String s = expr.toLowerCase(Locale.ROOT).replace("×", "*").replace("x", "*").replace("÷", "/").trim();
            java.util.regex.Matcher pm =
                    java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:%|percent of)\\s*(?:of\\s+)?(\\d+(?:\\.\\d+)?)")
                            .matcher(s);
            if (pm.matches()) {
                double pct = Double.parseDouble(pm.group(1));
                double base = Double.parseDouble(pm.group(2));
                double ans = (pct / 100.0) * base;
                return (ans == Math.floor(ans)) ? String.valueOf((long) ans) : String.format(Locale.US, "%.2f", ans);
            }
            java.util.regex.Matcher bm =
                    java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*([+\\-*/])\\s*(\\d+(?:\\.\\d+)?)")
                            .matcher(s);
            if (bm.matches()) {
                double a = Double.parseDouble(bm.group(1));
                String op = bm.group(2);
                double b = Double.parseDouble(bm.group(3));
                double ans = "+".equals(op) ? a + b : "-".equals(op) ? a - b : "*".equals(op) ? a * b : (b == 0 ? 0 : a / b);
                return (ans == Math.floor(ans)) ? String.valueOf((long) ans) : String.format(Locale.US, "%.2f", ans);
            }
        } catch (Exception ignored) {
        }
        return "Try a simpler expression like 245 * 18 or 15% of 4200.";
    }

    private void deductCreditAsync() {
        if (cachedCredits > 0) cachedCredits = Math.max(0, cachedCredits - 1);
        if (cachedCredits == 0) ui.post(this::notifyCreditsFinished);
        workers.execute(
                () -> {
                    try {
                        JSONObject res = post(new JSONObject().put("action", "charge"), 12000);
                        int left = res.optInt("creditsRemaining", -1);
                        if (left >= 0) syncWallet(left);
                    } catch (Exception ignored) {
                    }
                });
    }

    // ==================== FLOATING PANEL UI ====================

    private void openPanel() {
        if (panel != null) return;
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), 0xFFE5E2EC);
        panel.setClipToOutline(true);
        panel.setBackground(bg);
        panel.setElevation(dp(14));

        // Top row: Mascot + Reply/Assistant tabs + Live dot + Close (compact classic layout)
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        panelMascot = new ImageView(this);
        panelMascot.setImageResource(
                "assistant".equals(activeMode)
                        ? R.drawable.riff_devil_bubble
                        : R.drawable.riff_thinking);
        top.addView(panelMascot, new LinearLayout.LayoutParams(dp(24), dp(24)));

        LinearLayout modeWrap = new LinearLayout(this);
        modeWrap.setOrientation(LinearLayout.HORIZONTAL);
        modeWrap.setPadding(dp(2), dp(2), dp(2), dp(2));
        GradientDrawable mwBg = new GradientDrawable();
        mwBg.setColor(0xFFEBEAEF);
        mwBg.setCornerRadius(dp(18));
        modeWrap.setBackground(mwBg);

        tabReply = new TextView(this);
        tabReply.setText("Reply");
        tabReply.setTextSize(12);
        tabReply.setTypeface(Typeface.DEFAULT_BOLD);
        tabReply.setPadding(dp(11), dp(4), dp(11), dp(4));
        tabReply.setOnClickListener(v -> switchMode("reply"));
        modeWrap.addView(tabReply);

        tabAssistant = new TextView(this);
        tabAssistant.setText("Assistant");
        tabAssistant.setTextSize(12);
        tabAssistant.setTypeface(Typeface.DEFAULT_BOLD);
        tabAssistant.setPadding(dp(11), dp(4), dp(11), dp(4));
        tabAssistant.setOnClickListener(v -> switchMode("assistant"));
        modeWrap.addView(tabAssistant);

        LinearLayout.LayoutParams mwLp = new LinearLayout.LayoutParams(-2, -2);
        mwLp.leftMargin = dp(7);
        top.addView(modeWrap, mwLp);

        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        liveDot = new TextView(this);
        liveDot.setTextSize(10);
        liveDot.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(liveDot);
        voiceBadge(HandsFreeService.state);

        TextView close = new TextView(this);
        close.setContentDescription("Close panel and cancel pending tasks");
        close.setText("✕");
        close.setTextSize(15);
        close.setTextColor(Color.parseColor("#6B6472"));
        close.setPadding(dp(8), dp(2), dp(4), dp(2));
        close.setOnClickListener(v -> closePanel());
        top.addView(close);
        panel.addView(top);

        // Reply Mode Tone pills (visible in Reply Mode, hidden in Assistant Mode)
        toneBar = new HorizontalScrollView(this);
        toneBar.setHorizontalScrollBarEnabled(false);
        LinearLayout toneRow = new LinearLayout(this);
        String[] tones = {
            "Auto", "Natural", "Funny", "Confident", "Polite", "Flirty", "Professional"
        };
        List<TextView> toneViews = new ArrayList<>();
        for (String t : tones) {
            TextView b = pill(t, t.equals(tone));
            b.setTextSize(11);
            b.setPadding(dp(10), dp(4), dp(10), dp(4));
            toneViews.add(b);
            b.setOnClickListener(
                    v -> {
                        tone = t;
                        for (TextView tv : toneViews)
                            styleTonePill(tv, tv.getText().toString().equals(tone));
                        triggerReplyGeneration(lastCapturedChat, lastPrompt);
                    });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(5);
            toneRow.addView(b, lp);
        }
        toneBar.addView(toneRow);
        LinearLayout.LayoutParams tbl = new LinearLayout.LayoutParams(-1, -2);
        tbl.topMargin = dp(6);
        toneBar.setVisibility("reply".equals(activeMode) ? View.VISIBLE : View.GONE);
        panel.addView(toneBar, tbl);

        // Assistant quick suggestion chips stay HIDDEN (clean Assistant panel)
        quickBar = new HorizontalScrollView(this);
        quickBar.setVisibility(View.GONE);
        photoBtn = new TextView(this);
        photoBtn.setVisibility(View.GONE);

        transcript = new TextView(this);
        transcript.setTextSize(12);
        transcript.setTextColor(0xFF1F1B26);
        transcript.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        transcript.setPadding(dp(9), dp(4), dp(9), dp(4));
        GradientDrawable hudBg = new GradientDrawable();
        hudBg.setColor(0x9EFFFFFF);
        hudBg.setCornerRadius(dp(12));
        hudBg.setStroke(dp(1), 0xC8FFFFFF);
        transcript.setBackground(hudBg);
        transcript.setMaxLines(2);
        transcript.setEllipsize(android.text.TextUtils.TruncateAt.END);
        transcript.setVisibility(View.GONE);
        transcript.setOnClickListener(
                v -> transcript.setMaxLines(transcript.getMaxLines() == 2 ? 5 : 2));
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-1, -2);
        trLp.topMargin = dp(5);
        panel.addView(transcript, trLp);
        // Loading bar
        loadingRow = new LinearLayout(this);
        loadingRow.setOrientation(LinearLayout.HORIZONTAL);
        loadingRow.setGravity(Gravity.CENTER_VERTICAL);
        loadingRow.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(0xA8FFFFFF);
        lbg.setCornerRadius(dp(12));
        loadingRow.setBackground(lbg);
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        pb.setIndeterminate(true);
        loadingRow.addView(pb, new LinearLayout.LayoutParams(dp(16), dp(16)));
        TextView lt = new TextView(this);
        lt.setTag("loadText");
        lt.setText("  Working…");
        lt.setTextSize(11);
        lt.setTypeface(Typeface.DEFAULT_BOLD);
        lt.setTextColor(Color.parseColor("#C2410C"));
        loadingRow.addView(lt);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2);
        llp.topMargin = dp(6);
        loadingRow.setVisibility(View.GONE);
        panel.addView(loadingRow, llp);

        status = new TextView(this);
        status.setTextSize(11);
        status.setTextColor(0xFF554E5E);
        status.setPadding(dp(2), dp(4), dp(2), dp(2));
        status.setMaxLines(2);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        panel.addView(status);

        // Results ScrollView starts GONE so empty/loading panel stays super compact!
        resultsScroll =
                new ScrollView(this) {
                    @Override
                    protected void onMeasure(int w, int h) {
                        int screen = getResources().getDisplayMetrics().heightPixels;
                        int max = Math.min(dp(195), Math.round(screen * .22f));
                        super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
                    }
                };
        resultsScroll.setVerticalScrollBarEnabled(true);
        resultsScroll.setVisibility(View.GONE);
        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        resultsScroll.addView(resultsBox, new ScrollView.LayoutParams(-1, -2));
        panel.addView(resultsScroll, new LinearLayout.LayoutParams(-1, -2));

        // Bottom prompt row: translucent Liquid Glass pill (Assistant mode only)
        inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setVisibility(View.VISIBLE);

        customInput = new EditText(this);
        customInput.setHint("Ask or command Riff…");
        customInput.setTextSize(12);
        customInput.setSingleLine(true);
        customInput.setTextColor(Color.parseColor("#24212B"));
        customInput.setHintTextColor(Color.parseColor("#9A93A1"));
        customInput.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(0xB8FFFFFF);
        inputBg.setCornerRadius(dp(16));
        inputBg.setStroke(dp(1), 0xD8FFFFFF);
        customInput.setBackground(inputBg);
        customInput.setOnTouchListener(
                (v, e) -> {
                    if (e.getAction() == MotionEvent.ACTION_DOWN) setPanelFocusable(true);
                    return false;
                });
        customInput.setOnEditorActionListener(
                (v, actionId, event) -> {
                    String cmd = customInput.getText().toString().trim();
                    if (!cmd.isEmpty()
                            && (!taskInProgress
                                    || Commands.parse(cmd).kind == Commands.Kind.STOP)) {
                        if (transcribing) clearSpeech();
                        customInput.setText("");
                        handlePromptSend(cmd);
                    }
                    return true;
                });

        sendBtn = new TextView(this);
        sendBtn.setText("➤");
        sendBtn.setContentDescription("Send command");
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setTextSize(15);
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setOnClickListener(
                v -> {
                    if (taskInProgress && localAction) {
                        handlePromptSend("stop");
                        return;
                    }
                    String cmd = customInput == null ? "" : customInput.getText().toString().trim();
                    if (!cmd.isEmpty()
                            && (!taskInProgress
                                    || Commands.parse(cmd).kind == Commands.Kind.STOP)) {
                        if (transcribing) clearSpeech();
                        customInput.setText("");
                        handlePromptSend(cmd);
                    } else {
                        Toast.makeText(this, "Type a question or command first", Toast.LENGTH_SHORT)
                                .show();
                    }
                });
        styleModeTabs();

        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        inputRow.addView(customInput, ilp);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(40), dp(38));
        slp.leftMargin = dp(6);
        inputRow.addView(sendBtn, slp);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(7);
        panel.addView(inputRow, rowLp);

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int panelW = Math.min(dp(298), screenW - dp(20));
        panelLp =
                new WindowManager.LayoutParams(
                        panelW,
                        -2,
                        overlayType(),
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;

        computePanelPosition(panelW);
        panel.setAlpha(1f);
        panel.setScaleY(1f);
        try {
            wm.addView(panel, panelLp);
            attachedPanels.add(panel);
        } catch (Exception ignored) {
            panel = null;
            panelLp = null;
            return;
        }
    }

    private void styleTonePill(TextView b, boolean primary) {
        b.setTextColor(Color.parseColor(primary ? "#3A2410" : "#24212B"));
        GradientDrawable g =
                primary
                        ? new GradientDrawable(
                                GradientDrawable.Orientation.TOP_BOTTOM,
                                new int[] {
                                    Color.parseColor("#FFF0B8"), Color.parseColor("#FFC184")
                                })
                        : new GradientDrawable();
        if (!primary) g.setColor(Color.parseColor("#F1EEE7"));
        g.setCornerRadius(dp(40));
        b.setBackground(g);
    }

    private void computePanelPosition(int panelW) {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int bx = bp != null ? bp.x : Math.max(dp(8), screenW - dp(56));
        int by = bp != null ? bp.y : Math.round(screenH * 0.34f);
        int x = bx + dp(24) - panelW / 2;
        x = Math.max(dp(10), Math.min(screenW - panelW - dp(10), x));
        int bh = (bubble != null && bubble.getHeight() > 0) ? bubble.getHeight() : dp(46);
        int y = by + bh + dp(2);
        if (y > screenH - dp(260)) {
            y = Math.max(dp(44), by - dp(220));
        }
        panelLp.x = x;
        panelLp.y = y;
    }

    private void repositionPanelUnderBubble() {
        if (panel == null || panelLp == null || wm == null) return;
        computePanelPosition(panelLp.width);
        try {
            wm.updateViewLayout(panel, panelLp);
        } catch (Exception ignored) {
        }
    }

    private void showWorkingPill(String label) {
        if (wm == null || bubble == null || bp == null) return;
        String txt = (label == null || label.trim().isEmpty()) ? "Working…" : label.trim();
        if (workingPill == null) {
            workingPill = new TextView(this);
            workingPill.setTextSize(12);
            workingPill.setTypeface(Typeface.DEFAULT_BOLD);
            workingPill.setTextColor(Color.WHITE);
            workingPill.setPadding(dp(12), dp(6), dp(12), dp(6));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xE816161E);
            bg.setCornerRadius(dp(999));
            bg.setStroke(dp(1), 0x38FFFFFF);
            workingPill.setBackground(bg);
            workingPill.setElevation(dp(10));
            workingPill.setOnClickListener(
                    v -> {
                        requestSeq++;
                        taskInProgress = false;
                        localAction = false;
                        hideWorkingPill();
                        if (panel != null) panel.setVisibility(View.VISIBLE);
                    });
            workingPillLp =
                    new WindowManager.LayoutParams(
                            -2,
                            -2,
                            overlayType(),
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                            PixelFormat.TRANSLUCENT);
            workingPillLp.gravity = Gravity.TOP | Gravity.START;
            repositionWorkingPill();
            try {
                wm.addView(workingPill, workingPillLp);
            } catch (Exception ignored) {
                workingPill = null;
                return;
            }
        }
        workingPill.setText("●  " + txt + "   ×");
        workingPill.setVisibility(View.VISIBLE);
        repositionWorkingPill();
    }

    private void repositionWorkingPill() {
        if (workingPill == null || workingPillLp == null || bp == null || wm == null) return;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int bw = (bubble != null && bubble.getWidth() > 0) ? bubble.getWidth() : dp(48);
        int bh = (bubble != null && bubble.getHeight() > 0) ? bubble.getHeight() : dp(48);
        workingPill.measure(
                View.MeasureSpec.makeMeasureSpec(screenW - dp(16), View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(dp(64), View.MeasureSpec.AT_MOST));
        int pw = workingPill.getMeasuredWidth();
        if (pw <= 0) pw = dp(112);
        workingPillLp.x = Math.max(dp(8), Math.min(screenW - pw - dp(8), bp.x + bw / 2 - pw / 2));
        workingPillLp.y = bp.y + bh + dp(4);
        try {
            wm.updateViewLayout(workingPill, workingPillLp);
        } catch (Exception ignored) {
        }
    }

    private void hideWorkingPill() {
        if (workingPill != null && wm != null) {
            try {
                wm.removeView(workingPill);
            } catch (Exception ignored) {
            }
        }
        workingPill = null;
        workingPillLp = null;
    }

    private void showLoading(boolean show, String label) {
        {
            if (show && "assistant".equals(activeMode)) {
                showWorkingPill(label != null ? label : "Working…");
                if (panel != null) panel.setVisibility(View.INVISIBLE);
                return;
            }
            if (!show) {
                hideWorkingPill();
                if (panel != null && !picking) panel.setVisibility(View.VISIBLE);
            }
            if (loadingRow == null) return;
            if (show) {
                if (quickBar != null) quickBar.setVisibility(View.GONE);
                if (toneBar != null) toneBar.setVisibility(View.GONE);
                TextView lt = loadingRow.findViewWithTag("loadText");
                if (lt != null && label != null) lt.setText("  " + label);
                loadingRow.setVisibility(View.VISIBLE);
                if (pulseAnim != null) pulseAnim.cancel();
                pulseAnim =
                        android.animation.ObjectAnimator.ofFloat(loadingRow, "alpha", 0.55f, 1f);
                pulseAnim.setDuration(550);
                pulseAnim.setRepeatCount(-1);
                pulseAnim.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                pulseAnim.start();
            } else {
                if (pulseAnim != null) {
                    pulseAnim.cancel();
                    pulseAnim = null;
                }
                loadingRow.setVisibility(View.GONE);
                if (sendBtn != null) {
                    sendBtn.setText("➤");
                    sendBtn.setContentDescription("Send command");
                }
                if (quickBar != null) quickBar.setVisibility(View.GONE);
                if (toneBar != null)
                    toneBar.setVisibility("reply".equals(activeMode) ? View.VISIBLE : View.GONE);
            }
            refreshPanelLayout();
        }
    }

    private void setStatus(String s) {
        if (status != null) {
            status.setText(s);
            status.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private void closePanel() {
        lastPrompt = "";
        lastCapturedChat = "";
        lastContext = "chat";
        clearSpeech();
        removePointer();
        transcript = null;
        liveDot = null;
        voiceOpened = false;
        requestSeq++;
        taskInProgress = false;
        if (pulseAnim != null) {
            pulseAnim.cancel();
            pulseAnim = null;
        }
        if (wm != null && !attachedPanels.isEmpty()) {
            for (View pView : new ArrayList<>(attachedPanels)) {
                try {
                    wm.removeViewImmediate(pView);
                } catch (Exception e) {
                    try {
                        wm.removeView(pView);
                    } catch (Exception ignored) {
                    }
                }
            }
            attachedPanels.clear();
        }
        if (panel != null) {

            panel = null;
            panelMascot = null;
            resultsBox = null;
            resultsScroll = null;
            loadingRow = null;
            status = null;
            panelLp = null;
            customInput = null;
            sendBtn = null;
            tabReply = null;
            tabAssistant = null;
            hideWorkingPill();
            toneBar = null;
            quickBar = null;
            inputRow = null;
        }
        localAction = false;
        attachment = null;
        photoBtn = null;
        previous = "";
        picking = false;
        compactVoice = false;
        keepReceiptUntil = 0;
    }

    // ==================== AUTHENTICATED API ====================

    private synchronized boolean refreshAccessTokenSync() {
        if (refreshToken == null
                || refreshToken.isEmpty()
                || supabaseUrl == null
                || supabaseUrl.isEmpty()
                || supabaseKey == null
                || supabaseKey.isEmpty()) {
            return false;
        }
        HttpURLConnection rc = null;
        try {
            String who = userId, originalRefresh = refreshToken;
            String url =
                    supabaseUrl.replaceAll("/+$", "") + "/auth/v1/token?grant_type=refresh_token";
            rc = (HttpURLConnection) new URL(url).openConnection();
            if (!url.startsWith("https://")) return false;
            rc.setInstanceFollowRedirects(false);
            rc.setConnectTimeout(10000);
            rc.setReadTimeout(15000);
            rc.setRequestMethod("POST");
            rc.setDoOutput(true);
            rc.setRequestProperty("Content-Type", "application/json");
            rc.setRequestProperty("apikey", supabaseKey);
            JSONObject payload = new JSONObject().put("refresh_token", refreshToken);
            try (OutputStream out = rc.getOutputStream()) {
                out.write(payload.toString().getBytes("UTF-8"));
            }
            if (rc.getResponseCode() < 200 || rc.getResponseCode() >= 300) return false;
            String resp;
            try (BufferedReader br =
                    new BufferedReader(new InputStreamReader(rc.getInputStream(), "UTF-8"))) {
                resp = br.lines().reduce("", (x, y) -> x + y);
            }
            JSONObject obj = new JSONObject(resp);
            String newAccess = obj.optString("access_token", "");
            String newRefresh = obj.optString("refresh_token", "");
            if (newAccess.isEmpty() || !userId.equals(who)) return false;
            if (!originalRefresh.equals(refreshToken)) return true;
            accessToken = newAccess;
            if (!newRefresh.isEmpty()) refreshToken = newRefresh;
            getSharedPreferences("riff", MODE_PRIVATE)
                    .edit()
                    .putString("accessToken", accessToken)
                    .putString("refreshToken", refreshToken)
                    .apply();
            return true;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (rc != null) rc.disconnect();
        }
    }

    // Trust only the origin baked into the APK by Capacitor, never a web-supplied token
    // destination.
    private String origin() {
        try (InputStream in = getAssets().open("capacitor.config.json");
                Scanner scanner = new Scanner(in, "UTF-8")) {
            String value =
                    new JSONObject(scanner.useDelimiter("\\A").next())
                            .getJSONObject("server")
                            .getString("url");
            URL base = new URL(value);
            if (base.getProtocol().equals("https")
                    && base.getUserInfo() == null
                    && !base.getHost().isEmpty()) return "https://" + base.getAuthority();
        } catch (Exception ignored) {
        }
        return DEFAULT_API_BASE;
    }

    private static final class ApiProblem extends Exception {
        final int code, required;

        ApiProblem(int code, String reason, int required) {
            super(reason);
            this.code = code;
            this.required = required;
        }
    }

    private static String shorten(String s, int length) {
        return s == null ? "" : s.substring(0, Math.min(length, s.length()));
    }

    private synchronized boolean renew(String token) {
        return !accessToken.equals(token) || refreshAccessTokenSync();
    }

    // Version check carries no account data. Never discover the server by retrying a paid POST.
    private volatile int protocol;
    private volatile long nextVersionCheck;
    private final Object versionLock = new Object();

    private int detectProtocol() {
        if (SystemClock.elapsedRealtime() < nextVersionCheck) return protocol;
        synchronized (versionLock) {
            if (SystemClock.elapsedRealtime() < nextVersionCheck) return protocol;
            HttpURLConnection probe = null;
            int version = 0;
            try {
                probe = (HttpURLConnection) new URL(apiBase + "/api/reply").openConnection();
                probe.setUseCaches(false);
                probe.setInstanceFollowRedirects(false);
                probe.setConnectTimeout(2000);
                probe.setReadTimeout(2400);
                probe.setRequestProperty("Accept", "application/json");
                int code = probe.getResponseCode();
                if (code == 200
                        && String.valueOf(probe.getContentType()).contains("application/json")) {
                    JSONObject info = new JSONObject(smallResponse(probe, 3072));
                    if ("riffli".equals(info.optString("product")) && info.optInt("protocol") >= 24)
                        version = 24;
                } else if (code == 404 || code == 405 || code == 200) version = 22;
            } catch (Exception ignored) {
            } finally {
                if (probe != null) probe.disconnect();
            }
            // Version 2.3 supported balance and speech before the public GET was added.
            if (version == 22) {
                try {
                    JSONObject check = post(new JSONObject().put("action", "balance"), 3400);
                    if (check.optBoolean("verified")) version = 23;
                } catch (ApiProblem e) {
                    if (e.code == 402) version = 23;
                } catch (Exception ignored) {
                }
            }
            protocol = version;
            nextVersionCheck =
                    SystemClock.elapsedRealtime()
                            + (version == 24 ? 120000 : version == 0 ? 6000 : 30000);
            return version;
        }
    }

    private static String smallResponse(HttpURLConnection c, int max) throws Exception {
        StringBuilder out = new StringBuilder();
        try (Reader reader = new InputStreamReader(c.getInputStream(), "UTF-8")) {
            char[] buf = new char[512];
            int n;
            while ((n = reader.read(buf)) != -1) {
                if (out.length() + n > max) throw new IOException();
                out.append(buf, 0, n);
            }
        }
        return out.toString();
    }

    private void legacyBalance() throws Exception {
        // Same RLS-protected user wallet queried by the web client. No service-role credential.
        String who = userId;
        if (who == null || !who.matches("[0-9a-fA-F-]{36}") || accessToken.isEmpty())
            throw new ApiProblem(401, "Sign in to check your credits.", 1);
        if (!supabaseUrl.matches("https://[a-zA-Z0-9.-]+/?") || supabaseKey.isEmpty())
            throw new ApiProblem(503, "Open Riffli to sync your account or publish server 2.4.", 1);
        String url =
                supabaseUrl.replaceAll("/+$", "")
                        + "/rest/v1/credit_wallets?select=balance&user_id=eq."
                        + who;
        for (int attempt = 0; attempt < 2; attempt++) {
            String token = accessToken;
            if (!who.equals(userId)) throw new IOException();
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setConnectTimeout(3800);
                c.setReadTimeout(4500);
                c.setRequestProperty("apikey", supabaseKey);
                c.setRequestProperty("Authorization", "Bearer " + token);
                c.setRequestProperty("Cache-Control", "no-store");
                int code = c.getResponseCode();
                if (!who.equals(userId)) throw new IOException();
                if (code == 401 && attempt == 0 && renew(token)) continue;
                if (code != 200)
                    throw new ApiProblem(
                            code == 401 ? 401 : 503,
                            "Couldn’t check your balance. Reopen Riffli and sync.",
                            1);
                JSONArray rows = new JSONArray(smallResponse(c, 1024));
                if (rows.length() != 1 || !who.equals(userId)) throw new IOException();
                Object value = rows.getJSONObject(0).get("balance");
                if (!(value instanceof Integer) || ((Integer) value) < 0) throw new IOException();
                int count = (Integer) value;
                syncWallet(count);
                lastBalanceCheckMs = SystemClock.elapsedRealtime();
                getSharedPreferences("riff", 0).edit().putInt("cachedCredits", count).apply();
                if (count == 0) throw new ApiProblem(402, "Your balance is empty.", 1);
                return;
            } finally {
                c.disconnect();
            }
        }
        throw new IOException();
    }

    private String legacyJpeg(String src) throws ApiProblem {
        if (src.length() <= 450000) return src;
        Bitmap bmp = decodeImageFromUrlOrDataUrl(src);
        if (bmp != null)
            try {
                for (int q : new int[] {72, 55, 36}) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    if (bmp.compress(Bitmap.CompressFormat.JPEG, q, out) && out.size() < 337400)
                        return "data:image/jpeg;base64,"
                                + android.util.Base64.encodeToString(
                                        out.toByteArray(), android.util.Base64.NO_WRAP);
                }
            } finally {
                bmp.recycle();
            }
        throw new ApiProblem(413, "This screen needs Riffli server 2.4. Try a text question.", 1);
    }

    private JSONObject post(JSONObject request, int timeout) throws Exception {
        String who = userId;
        if (who.isEmpty() || accessToken.isEmpty())
            throw new ApiProblem(401, "Sign in to Riffli.", 1);
        if (request.has("mode")) {
            request.put("reference", "android-" + UUID.randomUUID());
            if (detectProtocol() < 23) {
                String command = request.optString("custom");
                if (request.has("attachment")
                        || command.matches("(?is)^/(image|edit)\\b.*")
                        || command.matches("(?is)^(remember |yaad rakho |याद रखो ).*"))
                    throw new ApiProblem(
                            409, "Update the Riffli server to 2.4 for photo tools and memory.", 1);
                if (command.length() > 1200)
                    throw new ApiProblem(413, "This server accepts up to 1,200 characters.", 1);
                request.put("goal", shorten(request.optString("goal"), 120));
                request.put("platform", shorten(request.optString("platform"), 80));
                JSONArray imgs = request.optJSONArray("images");
                if (imgs != null)
                    for (int i = 0; i < imgs.length(); i++)
                        imgs.put(i, legacyJpeg(imgs.getString(i)));
            }
        }
        if ("transcribe".equals(request.optString("action")) && detectProtocol() < 23)
            throw new ApiProblem(
                    409,
                    "Long voice commands need the 2.4 server. Try “Hey Riff, scroll” or type.",
                    1);
        byte[] payload = request.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (int attempt = 0; attempt < 2; attempt++) {
            String token = accessToken;
            if (!who.equals(userId)) throw new IOException();
            HttpURLConnection conn =
                    (HttpURLConnection) new URL(apiBase + "/api/reply").openConnection();
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(6500);
                conn.setReadTimeout(timeout);
                conn.setRequestMethod("POST");
                conn.setFixedLengthStreamingMode(payload.length);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("Authorization", "Bearer " + token);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(payload);
                }
                int code = conn.getResponseCode();
                if (!who.equals(userId)) throw new IOException();
                if (code == 401 && attempt == 0 && renew(token)) continue;
                if (code == 401) throw new ApiProblem(401, "Sign in to continue.", 1);
                InputStream stream = code == 200 ? conn.getInputStream() : conn.getErrorStream();
                if (stream == null) throw new IOException();
                StringBuilder result = new StringBuilder();
                try (Reader r =
                        new InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8)) {
                    char[] buf = new char[8192];
                    int n;
                    while ((n = r.read(buf)) != -1) {
                        if (result.length() + n > 10500000) throw new IOException();
                        result.append(buf, 0, n);
                    }
                }
                if (!result.toString().trim().startsWith("{"))
                    throw new ApiProblem(
                            503, "Riffli’s server returned a web page. Check the deployed API.", 1);
                JSONObject obj = new JSONObject(result.toString());
                if (code == 400 && obj.optString("error").matches("(?i)invalid request[.]?")) {
                    nextVersionCheck = 0;
                    throw new ApiProblem(
                            409,
                            "The server is older than the app. Publish Riffli 2.4 in Lovable.",
                            1);
                }
                if (!who.equals(userId)) throw new IOException();
                int left = obj.optInt("creditsRemaining", -1);
                if (code == 402
                        && protocol >= 24
                        && "NO_CREDITS".equals(obj.optString("errorCode"))
                        && left < 0
                        && obj.optInt("requiredCredits", 1) == 1) left = 0;
                if (left >= 0) {
                    syncWallet(left);
                    getSharedPreferences("riff", 0).edit().putInt("cachedCredits", left).apply();
                }
                if (code != 200)
                    throw new ApiProblem(
                            code,
                            shorten(obj.optString("error", "Service unavailable"), 190),
                            obj.optInt("requiredCredits", 1));
                return obj;
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException();
    }

    private void ensureCreditsForLocal() throws Exception {
        if (cachedCredits == 0) throw new ApiProblem(402, "Your balance is empty.", 1);
        if (cachedCredits > 0) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastBalanceCheckMs > 30000L && !workers.isShutdown()) {
                lastBalanceCheckMs = now;
                workers.execute(
                        () -> {
                            try {
                                verifyBalance();
                            } catch (Exception ignored) {
                            }
                        });
            }
            return;
        }
        verifyBalance();
    }

    private void verifyBalance() throws Exception {
        if (detectProtocol() < 23) {
            legacyBalance();
            return;
        }
        JSONObject result = post(new JSONObject().put("action", "balance"), 6200);
        if (!result.optBoolean("verified") || result.optInt("creditsRemaining", -1) < 1)
            throw new ApiProblem(
                    503, "Unable to verify credits. Publish the updated Riffli server first.", 1);
        lastBalanceCheckMs = SystemClock.elapsedRealtime();
    }

    private void problem(Exception error, String retry) {
        taskInProgress = false;
        localAction = false;
        gestureMode(false);
        clearSpeech();
        showLoading(false, null);
        if (panel == null) return;
        if (error instanceof ApiProblem e) {
            if (e.code == 402) {
                showTopUpCard(e.getMessage(), e.required);
                return;
            }
            if (e.code == 401) {
                showSignInCard(e.getMessage());
                return;
            }
            showDiagnosticErrorCard("Couldn’t finish", e.getMessage(), retry);
        } else
            showDiagnosticErrorCard(
                    "Connection interrupted",
                    "Check your connection and the Riffli server. Check your balance before"
                            + " retrying.",
                    retry);
    }

    private void launchRiffliApp(String openPath) {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (openPath != null && !openPath.isEmpty()) {
                i.putExtra(MainActivity.EXTRA_OPEN_PATH, openPath);
            }
            startActivity(i);
            closePanel();
        } catch (Exception ignored) {
        }
    }

    private void showTopUpCard(String message, int requiredCredits) {
        if (cachedCredits == 0) notifyCreditsFinished();
        if (panel == null || resultsBox == null) return;
        taskInProgress = false;
        showLoading(false, null);
        clearResultsCompact();
        int amount = Math.max(1, requiredCredits);
        setStatus(
                cachedCredits >= 0
                        ? "Wallet · " + cachedCredits + " credits available"
                        : "Wallet · Balance unavailable");
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFF2E8);
        bg.setCornerRadius(dp(17));
        bg.setStroke(dp(1), 0xFFF6D5C2);
        card.setBackground(bg);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        TextView title = new TextView(this);
        title.setText(
                cachedCredits == 0 ? "You’re out of credits" : "This needs " + amount + " credits");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFF291C26);
        card.addView(title);
        TextView info = new TextView(this);
        info.setText("Choose 150 or 500 credits on Google Play. One payment, no subscription.");
        info.setTextSize(12);
        info.setTextColor(0xFF624D45);
        info.setPadding(0, dp(5), 0, dp(12));
        card.addView(info);
        TextView packs = pill("View credit packs   →", true);
        packs.setGravity(Gravity.CENTER);
        packs.setOnClickListener(v -> launchRiffliApp("/pro"));
        card.addView(packs, new LinearLayout.LayoutParams(-1, dp(39)));
        TextView refresh = pill("Refresh balance", false);
        refresh.setGravity(Gravity.CENTER);
        refresh.setOnClickListener(
                v -> {
                    if (taskInProgress) return;
                    int seq = requestSeq;
                    taskInProgress = true;
                    showLoading(true, "Checking balance…");
                    workers.execute(
                            () -> {
                                try {
                                    verifyBalance();
                                    ui.post(
                                            () -> {
                                                if (requestSeq != seq) return;
                                                taskInProgress = false;
                                                showLoading(false, null);
                                                clearResultsCompact();
                                                setStatus(cachedCredits + " credits available");
                                                if (activeMode.equals("assistant"))
                                                    offerVoice(false);
                                                else triggerReplyGeneration("", "");
                                            });
                                } catch (Exception e) {
                                    ui.post(
                                            () -> {
                                                if (requestSeq == seq) problem(e, "");
                                            });
                                }
                            });
                });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(36));
        lp.topMargin = dp(6);
        card.addView(refresh, lp);
        resultsBox.addView(card);
        resultsScroll.setVisibility(View.VISIBLE);
        refreshPanelLayout();
    }

    private void showSignInCard(String message) {
        if (panel == null) openPanel();
        if (panel == null || resultsBox == null) return;
        showLoading(false, null);
        setStatus("Sign in required");
        resultsBox.removeAllViews();
        resultsScroll.setVisibility(View.VISIBLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Color.parseColor("#FFF8EC"));
        cbg.setCornerRadius(dp(16));
        cbg.setStroke(dp(1), Color.parseColor("#EADCC8"));
        card.setBackground(cbg);

        TextView title = new TextView(this);
        title.setText("Sign in to use Riffli");
        title.setTextSize(13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#24212B"));
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText(message);
        sub.setTextSize(11);
        sub.setTextColor(Color.parseColor("#5B5463"));
        sub.setPadding(0, dp(3), 0, dp(9));
        card.addView(sub);

        TextView cta = new TextView(this);
        cta.setText("Open Riffli & Sign In");
        cta.setGravity(Gravity.CENTER);
        cta.setTextSize(12);
        cta.setTypeface(Typeface.DEFAULT_BOLD);
        cta.setTextColor(Color.WHITE);
        cta.setPadding(dp(12), dp(9), dp(12), dp(9));
        GradientDrawable ctaBg = new GradientDrawable();
        ctaBg.setColor(Color.parseColor("#EE5336"));
        ctaBg.setCornerRadius(dp(12));
        cta.setBackground(ctaBg);
        cta.setOnClickListener(v -> launchRiffliApp("/"));
        card.addView(cta, new LinearLayout.LayoutParams(-1, -2));

        resultsBox.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showDiagnosticErrorCard(String titleText, String detailText, String retryCmd) {
        if (panel == null) openPanel();
        if (panel == null || resultsBox == null) return;
        showLoading(false, null);
        setStatus("");
        resultsBox.removeAllViews();
        resultsScroll.setVisibility(View.VISIBLE);
        String friendly = detailText == null ? "" : detailText.trim();
        if (friendly.isEmpty()
                || friendly.toLowerCase(Locale.ROOT).contains("verify a useful")
                || friendly.toLowerCase(Locale.ROOT).contains("server")
                || friendly.toLowerCase(Locale.ROOT).contains("provider")
                || friendly.toLowerCase(Locale.ROOT).contains("incomplete")) {
            friendly = "Need a quick refresh — tap Try again or add a short hint below.";
        }
        TextView detail = new TextView(this);
        detail.setText(friendly);
        detail.setTextSize(12);
        detail.setPadding(dp(10), dp(8), dp(10), dp(8));
        detail.setTextColor(0xFF4A352E);
        GradientDrawable backing = new GradientDrawable();
        backing.setColor(0xFFFFF4EA);
        backing.setCornerRadius(dp(14));
        detail.setBackground(backing);
        resultsBox.addView(detail, new LinearLayout.LayoutParams(-1, -2));

        TextView retryBtn = pill("↻  Try again", true);
        retryBtn.setGravity(Gravity.CENTER);
        retryBtn.setOnClickListener(
                v -> {
                    if ("reply".equals(activeMode)) {
                        triggerReplyGeneration(lastCapturedChat, retryCmd == null ? "" : retryCmd);
                    } else if (retryCmd != null && !retryCmd.isEmpty()) {
                        handlePromptSend(retryCmd);
                    } else {
                        handlePromptSend("Analyze what is on my screen");
                    }
                });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, dp(36));
        rlp.topMargin = dp(7);
        resultsBox.addView(retryBtn, rlp);
        refreshPanelLayout();
    }

    private ImageView iconActionButton(final boolean isSave) {
        ImageView iv = new ImageView(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#F3EFE9"));
        iv.setBackground(bg);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setImageDrawable(createActionIconDrawable(isSave, false));
        iv.setContentDescription(isSave ? "Save" : "Copy");
        return iv;
    }

    private android.graphics.drawable.Drawable createActionIconDrawable(
            final boolean isSave, final boolean active) {
        final int sz = dp(13);
        final int color =
                active
                        ? Color.parseColor(isSave ? "#FF6B35" : "#16A34A")
                        : Color.parseColor("#4B4453");
        return new android.graphics.drawable.Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            public void draw(Canvas c) {
                p.setColor(color);
                p.setStrokeWidth(dp(2) * 0.85f);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                Rect b = getBounds();
                float w = b.width(), h = b.height();
                if (!isSave) {
                    if (active) {
                        p.setStyle(Paint.Style.STROKE);
                        Path check = new Path();
                        check.moveTo(w * 0.2f, h * 0.52f);
                        check.lineTo(w * 0.42f, h * 0.74f);
                        check.lineTo(w * 0.82f, h * 0.28f);
                        c.drawPath(check, p);
                    } else {
                        p.setStyle(Paint.Style.STROKE);
                        c.drawRoundRect(
                                w * 0.34f, h * 0.30f, w * 0.84f, h * 0.86f, dp(2), dp(2), p);
                        Path back = new Path();
                        back.moveTo(w * 0.66f, h * 0.30f);
                        back.lineTo(w * 0.66f, h * 0.16f);
                        back.lineTo(w * 0.18f, h * 0.16f);
                        back.lineTo(w * 0.18f, h * 0.72f);
                        back.lineTo(w * 0.34f, h * 0.72f);
                        c.drawPath(back, p);
                    }
                } else {
                    p.setStyle(active ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                    Path bm = new Path();
                    bm.moveTo(w * 0.24f, h * 0.16f);
                    bm.lineTo(w * 0.76f, h * 0.16f);
                    bm.lineTo(w * 0.76f, h * 0.86f);
                    bm.lineTo(w * 0.50f, h * 0.68f);
                    bm.lineTo(w * 0.24f, h * 0.86f);
                    bm.close();
                    c.drawPath(bm, p);
                }
            }

            @Override
            public int getIntrinsicWidth() {
                return sz;
            }

            @Override
            public int getIntrinsicHeight() {
                return sz;
            }

            @Override
            public void setAlpha(int alpha) {
                p.setAlpha(alpha);
            }

            @Override
            public void setColorFilter(ColorFilter cf) {
                p.setColorFilter(cf);
            }

            @Override
            public int getOpacity() {
                return PixelFormat.TRANSLUCENT;
            }
        };
    }

    private void saveAnswerToCloud(String text, String label, ImageView saveBtn) {
        new Thread(
                        () -> {
                            String base = origin();
                            HttpURLConnection c = null;
                            try {
                                c =
                                        (HttpURLConnection)
                                                new URL(base + "/api/reply").openConnection();
                                c.setInstanceFollowRedirects(false);
                                c.setConnectTimeout(10000);
                                c.setReadTimeout(15000);
                                c.setRequestMethod("POST");
                                c.setDoOutput(true);
                                c.setRequestProperty("Content-Type", "application/json");
                                c.setRequestProperty("Authorization", "Bearer " + accessToken);
                                JSONObject payload =
                                        new JSONObject()
                                                .put("action", "save")
                                                .put("text", text)
                                                .put("label", label);
                                try (OutputStream out = c.getOutputStream()) {
                                    out.write(payload.toString().getBytes("UTF-8"));
                                }
                                int code = c.getResponseCode();
                                if (code == 401 && refreshAccessTokenSync()) {
                                    c.disconnect();
                                    c =
                                            (HttpURLConnection)
                                                    new URL(base + "/api/reply").openConnection();
                                    c.setInstanceFollowRedirects(false);
                                    c.setConnectTimeout(10000);
                                    c.setReadTimeout(15000);
                                    c.setRequestMethod("POST");
                                    c.setDoOutput(true);
                                    c.setRequestProperty("Content-Type", "application/json");
                                    c.setRequestProperty("Authorization", "Bearer " + accessToken);
                                    try (OutputStream out = c.getOutputStream()) {
                                        out.write(payload.toString().getBytes("UTF-8"));
                                    }
                                    code = c.getResponseCode();
                                }
                                final boolean ok = code >= 200 && code < 300;
                                ui.post(
                                        () -> {
                                            if (ok) {
                                                saveBtn.setImageDrawable(
                                                        createActionIconDrawable(true, true));
                                                Toast.makeText(
                                                                this,
                                                                "Saved to Riffli!",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                            } else {
                                                Toast.makeText(
                                                                this,
                                                                "Couldn't save right now",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                            }
                                        });
                            } catch (Exception ignored) {
                                ui.post(
                                        () ->
                                                Toast.makeText(
                                                                this,
                                                                "Couldn't save right now",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            } finally {
                                if (c != null) c.disconnect();
                            }
                        })
                .start();
    }

    private Bitmap decodeImageFromUrlOrDataUrl(String src) {
        if (src == null || src.isEmpty()) return null;
        try {
            if (src.startsWith("data:image/")) {
                int comma = src.indexOf(',');
                if (comma > 0) {
                    byte[] bytes =
                            android.util.Base64.decode(
                                    src.substring(comma + 1), android.util.Base64.DEFAULT);
                    return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                }
            } else if (src.startsWith("http://") || src.startsWith("https://")) {
                HttpURLConnection conn = (HttpURLConnection) new URL(src).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(15000);
                try (InputStream is = conn.getInputStream()) {
                    return BitmapFactory.decodeStream(is);
                } finally {
                    conn.disconnect();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private boolean saveBitmapToGallery(Bitmap bmp) {
        if (bmp == null) return false;
        try {
            String filename = "Riffli_" + System.currentTimeMillis() + ".png";
            ContentValues values = new ContentValues();
            values.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, filename);
            values.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png");
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(
                        android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES + "/Riffli");
                values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 1);
            }
            android.net.Uri uri =
                    getContentResolver()
                            .insert(
                                    android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                    values);
            if (uri == null) return false;
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) return false;
                bmp.compress(Bitmap.CompressFormat.PNG, 95, out);
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Mode 2: Renders ONE rich, adaptive best answer card (with optional generated image preview +
     * Save to Gallery).
     */
    private void showAssistantAnswer(JSONArray s, int creditsLeft, int seq) {
        showAssistantAnswer(s, creditsLeft, seq, "");
    }

    private void showAssistantAnswer(
            JSONArray s, int creditsLeft, int seq, String generatedImageUrl) {
        taskInProgress = false;
        if (panel == null
                || resultsBox == null
                || seq != requestSeq
                || !"assistant".equals(activeMode)) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        JSONObject o = s.length() > 0 ? s.optJSONObject(0) : null;
        if (o == null) {
            setStatus("Couldn't generate an answer. Try again.");
            return;
        }

        final String label = o.optString("label", "Riff Answer");
        final String answerText = o.optString("text", "");
        setStatus(creditsLeft >= 0 ? label + " · " + creditsLeft + " credits left" : "");

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xEBFFFFFF);
        g.setCornerRadius(dp(20));
        g.setStroke(dp(1), 0xF5FFFFFF);
        card.setBackground(g);
        card.setElevation(dp(8));

        if (generatedImageUrl != null && !generatedImageUrl.isEmpty()) {
            final ImageView imgView = new ImageView(this);
            imgView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            imgView.setAdjustViewBounds(true);
            imgView.setMaxHeight(dp(200));
            LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(-1, dp(180));
            imgLp.bottomMargin = dp(8);
            card.addView(imgView, imgLp);

            final TextView saveImgBtn = new TextView(this);
            saveImgBtn.setText("⬇  Save Image to Gallery");
            saveImgBtn.setGravity(Gravity.CENTER);
            saveImgBtn.setTextSize(12);
            saveImgBtn.setTypeface(Typeface.DEFAULT_BOLD);
            saveImgBtn.setTextColor(Color.WHITE);
            saveImgBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
            GradientDrawable sibg = new GradientDrawable();
            sibg.setColor(Color.parseColor("#EE5336"));
            sibg.setCornerRadius(dp(12));
            saveImgBtn.setBackground(sibg);
            LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(-1, -2);
            sblp.bottomMargin = dp(8);
            card.addView(saveImgBtn, sblp);

            new Thread(
                            () -> {
                                final Bitmap bmp = decodeImageFromUrlOrDataUrl(generatedImageUrl);
                                if (bmp != null) {
                                    ui.post(
                                            () -> {
                                                imgView.setImageBitmap(bmp);
                                                saveImgBtn.setOnClickListener(
                                                        v -> {
                                                            vibrateShort(18);
                                                            new Thread(
                                                                            () -> {
                                                                                boolean saved =
                                                                                        saveBitmapToGallery(
                                                                                                bmp);
                                                                                ui.post(
                                                                                        () ->
                                                                                                Toast
                                                                                                        .makeText(
                                                                                                                RiffBubbleService
                                                                                                                        .this,
                                                                                                                saved
                                                                                                                        ? "Saved"
                                                                                                                              + " to Pictures/Riffli"
                                                                                                                              + " ✓"
                                                                                                                        : "Couldn't"
                                                                                                                              + " save"
                                                                                                                              + " image",
                                                                                                                Toast
                                                                                                                        .LENGTH_SHORT)
                                                                                                        .show());
                                                                            })
                                                                    .start();
                                                        });
                                                refreshPanelLayout();
                                            });
                                }
                            })
                    .start();
        }

        TextView body = new TextView(this);
        body.setText(answerText);
        body.setTextSize(13);
        body.setLineSpacing(dp(2), 1.05f);
        body.setTextColor(Color.parseColor("#24212B"));
        card.addView(body);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);

        final ImageView copyBtn = iconActionButton(false);
        copyBtn.setOnClickListener(
                v -> {
                    ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                            .setPrimaryClip(ClipData.newPlainText("Riff", answerText));
                    copyBtn.setImageDrawable(createActionIconDrawable(false, true));
                    vibrateShort(15);
                    Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show();
                    ui.postDelayed(
                            () -> copyBtn.setImageDrawable(createActionIconDrawable(false, false)),
                            1400);
                });

        final ImageView saveBtn = iconActionButton(true);
        saveBtn.setOnClickListener(
                v -> {
                    vibrateShort(15);
                    saveAnswerToCloud(answerText, label, saveBtn);
                });

        LinearLayout.LayoutParams iconLp1 = new LinearLayout.LayoutParams(dp(24), dp(24));
        LinearLayout.LayoutParams iconLp2 = new LinearLayout.LayoutParams(dp(24), dp(24));
        iconLp2.leftMargin = dp(6);
        actionRow.addView(copyBtn, iconLp1);
        actionRow.addView(saveBtn, iconLp2);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(2);
        if (!compactVoice) card.addView(actionRow, rowLp);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.topMargin = dp(6);
        resultsBox.addView(card, cardLp);

        if (resultsScroll != null) {
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            resultsScroll.setVisibility(View.VISIBLE);
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.36f);
            resultsScroll.post(
                    () -> {
                        if (resultsScroll != null && resultsScroll.getHeight() > maxH) {
                            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, maxH));
                        }
                        refreshPanelLayout();
                    });
        }
        refreshPanelLayout();
    }

    /** Mode 1: Renders 3 tailored chat/email reply cards to tap & insert. */
    private void showReplySuggestions(JSONArray s, int creditsLeft, int seq) {
        taskInProgress = false;
        if (panel == null || resultsBox == null || seq != requestSeq || !"reply".equals(activeMode))
            return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        setStatus(
                ("chat".equals(lastContext)
                                ? "Tap to insert"
                                : "post".equals(lastContext)
                                        ? "Comments · Tap to copy"
                                        : "Drafts · Tap to copy")
                        + (creditsLeft >= 0 ? " · " + creditsLeft + " credits left" : ""));
        HorizontalScrollView deck = new HorizontalScrollView(this);
        deck.setHorizontalScrollBarEnabled(false);
        LinearLayout deckRow = new LinearLayout(this);
        deckRow.setOrientation(LinearLayout.HORIZONTAL);
        deckRow.setPadding(dp(2), dp(4), dp(2), dp(4));
        int cardW = dp(208);
        int count = Math.min(3, s.length());
        for (int i = 0; i < count; i++) {
            JSONObject o = s.optJSONObject(i);
            if (o == null) continue;
            final String text = o.optString("text", "").trim();
            if (text.isEmpty()) continue;
            final String rawLabel = o.optString("label", "Reply").trim();
            String lbl = rawLabel.toUpperCase(Locale.ROOT);

            LinearLayout cardWrap = new LinearLayout(this);
            cardWrap.setOrientation(LinearLayout.VERTICAL);
            cardWrap.setPadding(dp(10), dp(7), dp(10), dp(7));
            GradientDrawable g =
                    new GradientDrawable(
                            GradientDrawable.Orientation.TL_BR,
                            new int[] {0xD8FFFFFF, 0xC2F3F7FF, 0xCCFFF8F2});
            g.setCornerRadius(dp(20));
            g.setStroke(dp(1), 0xEEFFFFFF);
            cardWrap.setBackground(g);
            cardWrap.setElevation(dp(4));

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView badge = new TextView(this);
            badge.setText(lbl + "  ·  " + (i + 1) + "/" + count);
            badge.setTextSize(10);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setTextColor(Color.parseColor("#6B5B53"));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(0, -2, 1f);
            topRow.addView(badge, badgeLp);

            final ImageView copyBtn = iconActionButton(false);
            copyBtn.setOnClickListener(
                    v -> {
                        vibrateShort(15);
                        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                                .setPrimaryClip(ClipData.newPlainText("Riff", text));
                        Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show();
                    });
            final ImageView saveBtn = iconActionButton(true);
            saveBtn.setOnClickListener(
                    v -> {
                        vibrateShort(15);
                        saveAnswerToCloud(text, rawLabel.isEmpty() ? "Reply" : rawLabel, saveBtn);
                    });
            LinearLayout.LayoutParams iconLp1 = new LinearLayout.LayoutParams(dp(26), dp(26));
            LinearLayout.LayoutParams iconLp2 = new LinearLayout.LayoutParams(dp(26), dp(26));
            iconLp2.leftMargin = dp(5);
            topRow.addView(copyBtn, iconLp1);
            topRow.addView(saveBtn, iconLp2);
            cardWrap.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

            TextView body = new TextView(this);
            body.setText(text);
            body.setLineSpacing(dp(2), 1f);
            body.setTextColor(Color.parseColor("#1D1B22"));
            body.setTextSize(12.5f);
            body.setPadding(0, dp(5), 0, dp(2));
            cardWrap.addView(body, new LinearLayout.LayoutParams(-1, -2));

            cardWrap.setOnClickListener(v -> pick(text));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cardW, -2);
            lp.rightMargin = dp(8);
            deckRow.addView(cardWrap, lp);
        }
        deck.addView(deckRow);
        LinearLayout.LayoutParams deckLp = new LinearLayout.LayoutParams(-1, -2);
        deckLp.topMargin = dp(6);
        resultsBox.addView(deck, deckLp);
        TextView again = pill("↻  Regenerate · 1 credit", false);
        again.setTextSize(12);
        again.setPadding(dp(10), dp(4), dp(10), dp(4));
        again.setOnClickListener(v -> triggerReplyGeneration(lastCapturedChat, lastPrompt));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, dp(32));
        al.topMargin = dp(7);
        resultsBox.addView(again, al);

        if (resultsScroll != null) {
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            resultsScroll.setVisibility(View.VISIBLE);
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.25f);
            resultsScroll.post(
                    () -> {
                        if (resultsScroll != null && resultsScroll.getHeight() > maxH) {
                            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, maxH));
                        }
                        refreshPanelLayout();
                    });
        }
        refreshPanelLayout();
    }

    private void pick(String text) {
        int seq = requestSeq;
        String pkg = capturedPackage;
        if (taskInProgress) return;
        taskInProgress = true;
        hideKeyboardAndUnfocus();
        workers.execute(
                () -> {
                    RiffAccessibilityService a = RiffAccessibilityService.instance;
                    boolean inserted =
                            a != null
                                    && seq == requestSeq
                                    && a.matches(pkg)
                                    && a.insertIntoMessageBox(text);
                    ui.post(
                            () -> {
                                if (requestSeq != seq) return;
                                taskInProgress = false;
                                if (inserted) {
                                    Toast.makeText(
                                                    this,
                                                    "Inserted into chat · Review before sending",
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                    closePanel();
                                    return;
                                }
                                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                                        .setPrimaryClip(ClipData.newPlainText("Riff", text));
                                Toast.makeText(
                                                this,
                                                "Copied · Tap your message box to paste",
                                                Toast.LENGTH_SHORT)
                                        .show();
                                closePanel();
                            });
                });
    }

    @Override
    public void onDestroy() {
        running = false;
        activeInstance = null;
        ui.removeCallbacks(pendingHide);
        stopService(new Intent(this, HandsFreeService.class));
        stopCounter();
        workers.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        stopAutoScroll(false);
        hideDismissZone();
        if (breatheAnim != null) {
            breatheAnim.cancel();
            breatheAnim = null;
        }
        removeSetupGuide();
        closePanel();
        if (bubble != null) {
            try {
                wm.removeView(bubble);
            } catch (Exception ignored) {
            }
            bubble = null;
        }
        super.onDestroy();
    }
}
