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

import java.util.*;

/**
 * Floating Riff bubble with free placement, drag-to-cancel, Reply mode (3 replies), and a separate
 * screen assistant.
 */
public class RiffBubbleService extends Service {
    public static volatile boolean running = false;
    private static volatile RiffBubbleService activeInstance = null;
    private String tone = "Auto", language = "Auto", length = "Short";
    private final PanelState<JSONObject> state = new PanelState<>();
    private final java.util.concurrent.ExecutorService workers =
            java.util.concurrent.Executors.newFixedThreadPool(3);
    private int choice;
    private int lastBalance = -1;

    private WindowManager wm;
    private ImageView bubble;
    private ImageView panelMascot;
    private LinearLayout panel;
    private LinearLayout resultsBox;
    private ScrollView resultsScroll;
    private LinearLayout loadingRow;
    private LinearLayout setupGuideView;
    private TextView dismissZone;
    private TextView autoScrollPill;
    private boolean dismissHover = false;
    private volatile boolean autoScrolling = false;
    private int autoScrollIntervalMs = 6000;
    private volatile Runnable autoScrollTask;
    private EditText customInput;
    private TextView sendBtn;
    private TextView tabReply;
    private TextView tabAssistant;
    private HorizontalScrollView toneBar;
    private HorizontalScrollView quickBar;
    private boolean bubbleAssistantTheme = false;
    private TextView status;
    private WindowManager.LayoutParams bp;
    private WindowManager.LayoutParams panelLp;
    private String capturedPackage = "";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final BubbleVisibility visibility = new BubbleVisibility();
    private final Runnable pendingHide =
            () -> {
                if (panel != null || autoScrolling) {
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

    public static void setAssistantBubbleMode(boolean assistant) {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        svc.ui.post(() -> svc.applyBubbleTheme(assistant));
    }

    public static void showSetupGuideOverlay(Context ctx, String title, String body) {
        if (!Settings.canDrawOverlays(ctx)) return;
        Intent i = new Intent(ctx, RiffBubbleService.class);
        i.setAction("SHOW_SETUP_GUIDE");
        i.putExtra("guideTitle", title);
        i.putExtra("guideBody", body);
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
            else ctx.startService(i);
        } catch (Exception ignored) {
        }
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
                        if (MainActivity.foreground
                                || RiffAccessibilityService.lastPackage.equals(
                                        RiffAccessibilityService.dismissedPackage)) return;
                        svc.ui.removeCallbacks(svc.pendingHide);
                        svc.visibility.show();
                        svc.applyBubbleVisibility(true);
                    } else {
                        if (svc.panel != null || svc.autoScrolling) return;
                        if (svc.visibility.shouldScheduleHide()) {
                            svc.ui.postDelayed(svc.pendingHide, 1800);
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
        if (bubble != null && bubble.getDrawable() != null && bubbleAssistantTheme == assistant)
            return;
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
        if (visible) {
            if (bubble.getVisibility() != View.VISIBLE) {
                bubble.animate().cancel();
                bubble.setVisibility(View.VISIBLE);
                bubble.setAlpha(1f);
                bubble.setScaleX(1f);
                bubble.setScaleY(1f);
            }
        } else {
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
        if (!pref.getBoolean("bubbleEnabled", false)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        pref.edit().remove("customApiKey").apply();
        boolean startVisible = intent != null && intent.getBooleanExtra("visible", false);
        boolean assistantTheme = intent != null && intent.getBooleanExtra("assistantTheme", false);
        if (!startVisible && !MainActivity.foreground && RiffAccessibilityService.instance != null)
            RiffAccessibilityService.instance.refreshWindow();
        if (bubble == null && Settings.canDrawOverlays(this)) showBubble(startVisible);
        else if (startVisible) applyBubbleVisibility(true);
        applyBubbleTheme(assistantTheme);
        running = bubble != null;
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
            wm.addView(dismissZone, lp);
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

    private void startAutoScroll(int intervalSec) {
        stopAutoScroll(false);
        autoScrollIntervalMs = Math.max(2500, Math.min(20000, intervalSec * 1000));
        autoScrolling = true;
        final String pkg = capturedPackage;
        closePanel();
        showAutoScrollPill();
        Toast.makeText(this, "Endless scroll ON · Tap Stop anytime", Toast.LENGTH_SHORT).show();
        autoScrollTask =
                new Runnable() {
                    @Override
                    public void run() {
                        if (!autoScrolling) return;
                        final Runnable current = this;
                        workers.execute(
                                () -> {
                                    RiffAccessibilityService reader =
                                            RiffAccessibilityService.instance;
                                    boolean ok = false;
                                    try {
                                        ok =
                                                reader != null
                                                        && autoScrolling
                                                        && current == autoScrollTask
                                                        && reader.scroll(pkg, "down");
                                    } catch (RuntimeException ignored) {
                                    }
                                    final boolean done = ok;
                                    ui.post(
                                            () -> {
                                                if (!autoScrolling || current != autoScrollTask)
                                                    return;
                                                if (done)
                                                    ui.postDelayed(current, autoScrollIntervalMs);
                                                else stopAutoScroll(true);
                                            });
                                });
                    }
                };
        ui.postDelayed(autoScrollTask, 600);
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
                nb.setSmallIcon(R.drawable.riff_bubble)
                        .setLargeIcon(largeIcon)
                        .setColor(Color.parseColor("#FF6B35"))
                        .setOngoing(true)
                        .setContentTitle("Riffli is active")
                        .setContentText("Tap the floating bubble for replies or AI phone control")
                        .setContentIntent(openPi)
                        .addAction(
                                new Notification.Action.Builder(null, "Open App", openPi).build())
                        .addAction(
                                new Notification.Action.Builder(null, "Turn Off", stopPi).build())
                        .build();
        if (Build.VERSION.SDK_INT >= 34)
            startForeground(
                    7, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(7, n);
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

        bubble.setContentDescription("Open Riff");
        final int size = dp(48);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int margin = dp(8);
        int defaultX = Math.max(margin, screenW - size - margin);
        int defaultY = Math.max(dp(96), Math.round(screenH * 0.34f));

        SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
        int savedX = pref.getInt("bubbleX", defaultX);
        int savedY = pref.getInt("bubbleY", defaultY);
        int clampedX = Math.max(margin, Math.min(screenW - size - margin, savedX));
        int clampedY = Math.max(dp(48), Math.min(screenH - size - dp(56), savedY));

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

        final int touchSlop = dp(14);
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
                                    onBubbleTap();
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
        } catch (RuntimeException e) {
            bubble = null;
            stopSelf();
        }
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

    static void onSourceChanged(String pkg) {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        svc.ui.post(
                () -> {
                    if (!pkg.equals(svc.capturedPackage)) {
                        svc.stopAutoScroll(false);
                        svc.closePanel();
                    }
                });
    }

    // On Android 11–13 the display capture includes our views. Redact their rectangles.
    static Rect[] overlayRegions() {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return null;
        java.util.concurrent.FutureTask<Rect[]> job =
                new java.util.concurrent.FutureTask<>(
                        () -> {
                            List<Rect> masks = new ArrayList<>();
                            for (View view :
                                    new View[] {
                                        svc.bubble,
                                        svc.panel,
                                        svc.autoScrollPill,
                                        svc.dismissZone,
                                        svc.setupGuideView
                                    }) {
                                if (view == null || !view.isShown()) continue;
                                int[] pos = new int[2];
                                view.getLocationOnScreen(pos);
                                int pad = svc.dp(4);
                                masks.add(
                                        new Rect(
                                                pos[0] - pad,
                                                pos[1] - pad,
                                                pos[0] + view.getWidth() + pad,
                                                pos[1] + view.getHeight() + pad));
                            }
                            return masks.toArray(new Rect[0]);
                        });
        svc.ui.post(job);
        try {
            return job.get(350, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void onBubbleTap() {
        if (autoScrolling) {
            stopAutoScroll(true);
            return;
        }
        if (panel != null) {
            closePanel();
            return;
        }
        ui.removeCallbacks(pendingHide);
        visibility.show();
        final RiffAccessibilityService reader = RiffAccessibilityService.instance;
        final String pkg = RiffAccessibilityService.lastPackage;
        capturedPackage = pkg;
        SharedPreferences prefs = getSharedPreferences("riff", 0);
        JSONObject profiles;
        try {
            profiles = new JSONObject(prefs.getString("profiles", "{}"));
        } catch (Exception e) {
            profiles = new JSONObject();
        }
        String key =
                reader != null && reader.groupedDating(pkg) && !profiles.has(pkg) ? "@dating" : pkg;
        JSONObject pref = profiles.optJSONObject(key);
        if (pref == null) pref = new JSONObject();
        tone = pref.optString("tone", prefs.getString("tone", "Auto"));
        language = pref.optString("language", prefs.getString("language", "Auto"));
        length = pref.optString("length", "Short");
        boolean probe =
                reader != null
                        && reader.chatCandidate(pkg)
                        && !profiles.optBoolean("assistant:" + key);
        // First paint is independent of accessibility IPC and screen capture.
        state.mode = probe ? "reply" : "assistant";
        applyBubbleTheme(!probe);
        openPanel();
        if (panel == null) return;
        if (probe) {
            final int check = ++choice;
            setStatus("Checking for a conversation…");
            workers.execute(
                    () -> {
                        boolean chat = false;
                        try {
                            chat = reader.matching(pkg) && reader.isChatContext();
                        } catch (RuntimeException ignored) {
                        }
                        final boolean found = chat;
                        ui.post(
                                () -> {
                                    if (check != choice
                                            || panel == null
                                            || !pkg.equals(capturedPackage)) return;
                                    if (found) triggerReplyGeneration("");
                                    else switchMode("assistant");
                                });
                    });
        } else renderLane();
    }

    private void switchMode(String next) {
        ++choice;
        if (next.equals(state.mode)) {
            if ("reply".equals(next) && !state.reply.busy && state.reply.result == null)
                triggerReplyGeneration("");
            return;
        }
        state.current().draft = customInput.getText().toString();
        state.mode = next;
        boolean assistant = "assistant".equals(next);
        applyBubbleTheme(assistant);
        styleModeTabs();
        toneBar.setVisibility(assistant ? View.GONE : View.VISIBLE);
        quickBar.setVisibility(assistant ? View.VISIBLE : View.GONE);
        customInput.setText(state.current().draft);
        customInput.setSelection(customInput.length());
        customInput.setHint(assistant ? "Ask or command Riff…" : "Describe the reply you want…");
        renderLane();
        if (!assistant && state.reply.result == null && !state.reply.busy)
            triggerReplyGeneration("");
    }

    private void renderLane() {
        if (panel == null) return;
        PanelState.Lane<JSONObject> lane = state.current();
        clearResultsCompact();
        showLoading(lane.busy, lane.progress);
        boolean assistant = "assistant".equals(state.mode);
        setStatus(
                !lane.status.isEmpty()
                        ? lane.status
                        : lane.busy
                                ? ""
                                : assistant
                                        ? "Ask about this screen or type a question"
                                        : "Choose a tone or type a request");
        if (lane.result == null || lane.busy) return;
        JSONArray cards = lane.result.optJSONArray("suggestions");
        if (cards == null) return;
        int credits = lastBalance;
        if (assistant) showAssistantAnswer(cards, credits, lane.ticket);
        else showReplySuggestions(cards, credits, lane.ticket);
    }

    private void clearResultsCompact() {
        if (resultsBox != null) resultsBox.removeAllViews();
        if (resultsScroll != null) {
            resultsScroll.setVisibility(View.GONE);
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        }
        refreshPanelLayout();
    }

    private void refreshPanelLayout() {
        if (panel != null && panelLp != null && wm != null) {
            panel.requestLayout();
        }
    }

    private void styleModeTabs() {
        if (tabReply == null || tabAssistant == null) return;
        boolean isReply = "reply".equals(state.mode);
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

    private void handlePromptSend(String raw) {
        String cmd = raw == null ? "" : raw.trim();
        if (cmd.isEmpty()) return;
        ++choice;
        hideKeyboardAndUnfocus();
        String album = Tasks.album(cmd, AppRules.gallery(capturedPackage));
        if (!album.isEmpty()) {
            openAlbum(album);
            return;
        }
        if ("reply".equals(state.mode) && !RiffIntent.assistantTask(cmd)) {
            triggerReplyGeneration(cmd);
            return;
        }
        if (!"assistant".equals(state.mode)) switchMode("assistant");
        RiffIntent local = RiffIntent.parse(cmd);
        if (local != null) runLocal(local);
        else triggerAssistantCommand(cmd, false);
    }

    private void openAlbum(String mode) {
        hideKeyboardAndUnfocus();
        try {
            startActivity(
                    new Intent(this, AlbumActivity.class)
                            .putExtra("mode", mode)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            closePanel();
        } catch (RuntimeException e) {
            setStatus("Open Riffli → Apps → Choose an album.");
        }
    }

    private void runLocal(RiffIntent intent) {
        runLocal(intent, false, "");
    }

    private void runLocal(RiffIntent intent, boolean reviewed, String snapshot) {
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        String pkg = capturedPackage;
        if (reader == null) {
            setStatus("Enable Accessibility in Riffli first.");
            return;
        }
        hideKeyboardAndUnfocus();
        if ("stop".equals(intent.action)) {
            stopAutoScroll(false);
            setStatus("Stopped");
            return;
        }
        if ("auto_scroll".equals(intent.action)) {
            startAutoScroll(Integer.parseInt(intent.value));
            return;
        }
        final boolean dating = reader.isDating(pkg);
        final boolean swipe =
                dating && (Tasks.isHorizontal(intent) || intent.action.equals("like"));
        final boolean confirm = swipe || intent.action.equals("cart");
        int seq = state.begin("Working…");
        renderLane();
        workers.execute(
                () -> {
                    String message;
                    try {
                        if (!state.visible("assistant", seq) || !reader.matching(pkg)) {
                            finish(
                                    "assistant",
                                    seq,
                                    null,
                                    "Command cancelled. Check the current app.");
                            return;
                        }
                        if (!reader.screenSafe(pkg)) {
                            finish("assistant", seq, null, "Leave the protected screen first.");
                            return;
                        }
                        if (confirm) {
                            String visible = reader.readVisibleChat();
                            String screenKey = reader.viewKey(pkg);
                            if (screenKey.isEmpty()) {
                                finish(
                                        "assistant",
                                        seq,
                                        null,
                                        "Could not verify the current screen.");
                                return;
                            }
                            if (swipe && (reader.isChatContext() || visible.length() < 68)) {
                                finish(
                                        "assistant",
                                        seq,
                                        null,
                                        "Open a readable profile card. Swipe manually if this app"
                                            + " hides its contents.");
                                return;
                            }
                            if (!reviewed) {
                                String direction =
                                        intent.action.equals("like") ? "right" : intent.value;
                                String title =
                                        swipe
                                                ? "Swipe " + direction + " on this profile?"
                                                : "Add this item to your cart?";
                                String description =
                                        swipe
                                                ? "Check the current card. This may like or pass on"
                                                      + " the visible profile."
                                                : "Review the visible product and variant first.";
                                try {
                                    JSONObject result =
                                            new JSONObject()
                                                    .put("reviewKind", swipe ? "scroll" : "cart")
                                                    .put("direction", direction)
                                                    .put("snapshot", screenKey)
                                                    .put(
                                                            "suggestions",
                                                            new JSONArray()
                                                                    .put(
                                                                            new JSONObject()
                                                                                    .put(
                                                                                            "label",
                                                                                            "Review")
                                                                                    .put(
                                                                                            "text",
                                                                                            title
                                                                                                    + " "
                                                                                                    + description)));
                                    finish("assistant", seq, result, "");
                                } catch (JSONException invalid) {
                                    finish(
                                            "assistant",
                                            seq,
                                            null,
                                            "Could not prepare this action.");
                                }
                                return;
                            }
                            if (visible.isEmpty()
                                    || !snapshot.equals(screenKey)
                                    || !state.visible("assistant", seq)
                                    || !reader.matching(pkg)) {
                                finish(
                                        "assistant",
                                        seq,
                                        null,
                                        "The screen changed. Review the current card again.");
                                return;
                            }
                        }
                        if (!state.visible("assistant", seq) || !reader.matching(pkg)) {
                            finish("assistant", seq, null, "Command cancelled.");
                            return;
                        }
                        switch (intent.action) {
                            case "batch":
                                int n =
                                        reader.stepThrough(
                                                pkg,
                                                intent.value,
                                                () -> state.visible("assistant", seq),
                                                done ->
                                                        progress(
                                                                "assistant",
                                                                seq,
                                                                "Scrolled "
                                                                        + done
                                                                        + " times · close to"
                                                                        + " stop"));
                                message =
                                        n == 0
                                                ? "No more scrollable content found."
                                                : "Completed "
                                                        + n
                                                        + " scroll"
                                                        + (n == 1 ? "" : "s");
                                break;
                            case "gallery":
                                message =
                                        reader.openGallery()
                                                ? "Opening photos"
                                                : "Gallery unavailable. Choose an album from Apps.";
                                break;
                            case "dial":
                                message =
                                        reader.openDialer(intent.value)
                                                ? "Review the number in Phone."
                                                : "Could not open Phone.";
                                break;
                            case "share_media":
                                if (reader.clickNodeByQuery("Share")
                                        || reader.clickNodeByQuery("Share post")
                                        || reader.clickNodeByQuery("Share reel")) {
                                    ui.post(
                                            () -> {
                                                if (state.visible("assistant", seq)) closePanel();
                                                Toast.makeText(
                                                                this,
                                                                "Choose WhatsApp and review the"
                                                                    + " recipient.",
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            });
                                    return;
                                }
                                message =
                                        "Tap Share on this post and choose WhatsApp. No public link"
                                            + " was provided.";
                                break;
                            case "comment":
                                message =
                                        reader.fillComment(pkg, intent.value)
                                                ? "Comment added as a draft. Review before posting."
                                                : "Open an empty comment box first.";
                                break;
                            case "whatsapp":
                                message =
                                        reader.draftWhatsApp(intent.value)
                                                ? "Choose a recipient and review in WhatsApp."
                                                : "WhatsApp unavailable. Copy the draft instead.";
                                break;
                            case "search_youtube":
                                message =
                                        reader.searchYouTube(intent.value, false)
                                                ? "Opened YouTube results"
                                                : "YouTube search unavailable.";
                                break;
                            case "cart":
                                message =
                                        reader.clickNodeByQuery("Add to cart")
                                                        || reader.clickNodeByQuery("Add to bag")
                                                ? "Cart button pressed."
                                                : "Add to cart is unavailable here.";
                                break;
                            case "profile":
                                message =
                                        reader.profile(pkg)
                                                ? "Opening profile"
                                                : "Open the profile tab manually.";
                                break;
                            case "scroll":
                                message =
                                        reader.scroll(pkg, intent.value)
                                                ? "Scroll requested"
                                                : "Could not scroll here.";
                                break;
                            case "back":
                                message = reader.performBack() ? "Back" : "Can't go back here.";
                                break;
                            case "home":
                                message = reader.performHome() ? "Home" : "Can't open Home.";
                                break;
                            case "type":
                                message =
                                        reader.typeText(intent.value, false)
                                                ? "Draft inserted. Review before sending."
                                                : "Focus an empty message field first.";
                                break;
                            case "like":
                                message =
                                        reader.likeCurrentMedia()
                                                ? "Like requested"
                                                : "Couldn't find Like.";
                                break;
                            case "button":
                                message =
                                        reader.clickNodeByQuery(intent.value)
                                                ? "Selected " + intent.value
                                                : "Button not found.";
                                break;
                            case "open_app":
                                message =
                                        reader.openAppByName(intent.value)
                                                ? "Opening " + intent.value
                                                : "App not found.";
                                break;
                            case "play_youtube":
                                message =
                                        reader.playOnYouTube(intent.value)
                                                ? "Video selected"
                                                : "Choose a video in YouTube.";
                                break;
                            default:
                                message = "This action needs your help.";
                        }
                    } catch (RuntimeException e) {
                        message = "This action isn't available here.";
                    }
                    finish("assistant", seq, null, message);
                });
    }

    private void triggerReplyGeneration(String custom) {
        ++choice;
        if (!"reply".equals(state.mode) || panel == null) return;
        trigger("reply", custom, false);
    }

    private void triggerAssistantCommand(String command, boolean quick) {
        ++choice;
        if (!"assistant".equals(state.mode) || panel == null) return;
        if (quick && command.startsWith("@album/")) {
            openAlbum(command.substring(7));
            return;
        }
        trigger("assistant", command, quick);
    }

    private void finish(String mode, int seq, JSONObject result, String info) {
        ui.post(
                () -> {
                    if (panel == null || !state.owns(mode, seq)) return;
                    if (result != null && result.has("creditsRemaining"))
                        lastBalance = result.optInt("creditsRemaining", -1);
                    if (result != null && "reply".equals(mode))
                        state.reply.context = result.optString("chat", "");
                    if (state.complete(mode, seq, result, info)) renderLane();
                });
    }

    private void progress(String mode, int seq, String label) {
        ui.post(
                () -> {
                    if (!state.owns(mode, seq) || !state.lane(mode).busy) return;
                    state.lane(mode).progress = label;
                    if (state.visible(mode, seq)) showLoading(true, label);
                });
    }

    private void trigger(String mode, String cmd, boolean quick) {
        if (cmd.length() > 2400) {
            setStatus("Use up to 2,400 characters per request.");
            return;
        }
        hideKeyboardAndUnfocus();
        boolean assistant = "assistant".equals(mode);
        final String pkg = capturedPackage, style = tone, lang = language, size = length;
        if (state.lane(mode).busy) {
            setStatus("A request is already running. Close to cancel this view.");
            if (!quick && !cmd.isEmpty()) customInput.setText(cmd);
            return;
        }
        final boolean web = assistant && !quick && Tasks.research(cmd);
        final boolean imagePrompt = assistant && !web && Tasks.promptFromImage(cmd);
        final boolean deep =
                assistant
                        && !web
                        && !imagePrompt
                        && !cmd.contains("only the photos on this screen")
                        && RiffIntent.deep(cmd)
                        && !Tasks.matchRequest(cmd);
        final boolean visual =
                assistant
                        && !web
                        && (RiffIntent.needsVision(cmd)
                                || (quick && pkg.contains("instagram") && !cmd.contains("email")));
        final String localInterests =
                assistant && !web && Tasks.datingTask(cmd) && !imagePrompt
                        ? LocalControls.interests(this)
                        : "";
        final String previous = assistant && !web && !quick ? state.assistant.context : "";
        final int seq =
                state.begin(
                        web
                                ? "Researching your question…"
                                : assistant
                                        ? deep ? "Checking up to 4 views…" : "Reading screen…"
                                        : "Reading conversation…");
        final RiffApi api = new RiffApi(this);
        renderLane();
        workers.execute(
                () -> {
                    RiffAccessibilityService reader = RiffAccessibilityService.instance;
                    try {
                        if (!api.valid()) {
                            finish(mode, seq, null, "Open Riffli and sign in first.");
                            return;
                        }
                        if (reader == null || !reader.matching(pkg)) {
                            finish(mode, seq, null, "Open an enabled app and tap Riff again.");
                            return;
                        }
                        if (!state.visible(mode, seq)) {
                            finish(mode, seq, null, "Tap again to read the screen.");
                            return;
                        }
                        String text;
                        List<String> frames = new ArrayList<>();
                        if (!web && !reader.screenSafe(pkg)) {
                            finish(
                                    mode,
                                    seq,
                                    null,
                                    "Protected fields are visible. Leave this screen first.");
                            return;
                        }
                        if (!web && assistant && Tasks.ownReview(cmd) && reader.isDating(pkg)) {
                            progress(mode, seq, "Looking for your profile…");
                            if (!reader.showOwnProfile(pkg, () -> state.visible(mode, seq))) {
                                finish(
                                        mode,
                                        seq,
                                        null,
                                        "Open your own profile, then ask ‘Review this profile’ so I"
                                            + " can check the right screen.");
                                return;
                            }
                        }
                        boolean guard =
                                !assistant
                                        || !web
                                                && !deep
                                                && reader.isDating(pkg)
                                                && Tasks.matchRequest(cmd);
                        String sourceKey = guard ? reader.viewKey(pkg) : "";
                        if (web) {
                            text = "";
                        } else if (assistant) {
                            RiffAccessibilityService.ScreenScanResult scan =
                                    reader.scan(pkg, deep, visual, () -> state.visible(mode, seq));
                            text = scan.text;
                            frames.addAll(scan.images);
                        } else {
                            text = reader.readVisibleChat();
                            if (text.trim().isEmpty() && state.visible(mode, seq)) {
                                String shot = reader.captureScreenshotDataUrl(pkg);
                                if (shot != null) frames.add(shot);
                            }
                        }
                        if (!state.visible(mode, seq)
                                || !reader.matching(pkg)
                                || (guard && !sourceKey.equals(reader.viewKey(pkg)))) {
                            finish(mode, seq, null, "Screen changed. Tap again to try.");
                            return;
                        }
                        if (text.trim().isEmpty()
                                && frames.isEmpty()
                                && (cmd.isEmpty() || quick || visual)) {
                            finish(
                                    mode,
                                    seq,
                                    null,
                                    "Screen unavailable. Paste text or a screenshot in Riffli.");
                            return;
                        }
                        if (visual && frames.isEmpty() && (imagePrompt || deep && text.isEmpty())) {
                            finish(
                                    mode,
                                    seq,
                                    null,
                                    "No images available. Share a screenshot in Riffli.");
                            restoreInput(mode, seq, cmd, quick);
                            return;
                        }
                        JSONObject body =
                                new JSONObject()
                                        .put("text", RiffIntent.cut(text, 9000))
                                        .put("mode", mode)
                                        .put("tone", style)
                                        .put("language", lang)
                                        .put("length", size)
                                        .put("locale", Locale.getDefault().toLanguageTag())
                                        .put("platform", RiffIntent.cut(pkg, 120))
                                        .put("custom", cmd)
                                        .put("quick", quick)
                                        .put("previous", previous)
                                        .put("research", web)
                                        .put("interests", localInterests)
                                        .put("imagePrompt", imagePrompt)
                                        .put(
                                                "goal",
                                                assistant
                                                        ? "Answer the user"
                                                        : "Reply to a message")
                                        .put("reference", api.reference());
                        if (!frames.isEmpty()) body.put("images", new JSONArray(frames));
                        progress(
                                mode,
                                seq,
                                web
                                        ? "Checking web sources…"
                                        : assistant ? "Preparing answer…" : "Crafting 3 replies…");
                        if (!state.visible(mode, seq) || !reader.matching(pkg)) {
                            finish(mode, seq, null, "Request stopped before upload.");
                            return;
                        }
                        JSONObject r;
                        try {
                            r = api.call(body);
                        } catch (java.net.UnknownHostException
                                | java.net.ConnectException offline) {
                            r =
                                    new JSONObject()
                                            .put("errorCode", "OFFLINE")
                                            .put(
                                                    "error",
                                                    "Could not reach Riffli. Check the connection"
                                                        + " and try again.");
                        }
                        if (!state.owns(mode, seq)) return;
                        if (r.has("error") || r.optInt("status", 200) >= 400) {
                            String code = r.optString("errorCode", "");
                            JSONObject local = null;
                            if (!imagePrompt
                                    && !web
                                    && (code.equals("GENERATION_FAILED") || code.equals("OFFLINE")))
                                local = QuickHelp.instant(body);
                            if (local == null) {
                                if ("NO_CREDITS".equals(code)) ui.post(this::notifyCreditEmpty);
                                finish(
                                        mode,
                                        seq,
                                        null,
                                        r.optString("error", "Service unavailable. Try again."));
                                restoreInput(mode, seq, cmd, quick);
                                return;
                            }
                            r = local;
                        }
                        JSONArray cards = r.optJSONArray("suggestions");
                        if (cards == null || cards.length() != (assistant ? 1 : 3)) {
                            finish(mode, seq, null, "Incomplete answer. Try again.");
                            return;
                        }
                        if (!assistant) r.put("chat", text).put("sourceKey", sourceKey);
                        else {
                            String answer = cards.getJSONObject(0).getString("text");
                            String turns =
                                    previous
                                            + "\nUser · "
                                            + RiffIntent.cut(cmd, 480)
                                            + "\nRiff · "
                                            + RiffIntent.cut(answer, 1300);
                            String memory = turns.substring(Math.max(0, turns.length() - 3600));
                            if (Tasks.shareDraft(cmd)) r.put("whatsapp", true);
                            if (cmd.toLowerCase(Locale.ROOT)
                                    .matches(".*(email|e-mail|ईमेल|ઇમેઇલ).*")) r.put("email", true);
                            if (guard
                                    && !sourceKey.isEmpty()
                                    && text.length() >= 68
                                    && !reader.isChatContext()
                                    && sourceKey.equals(reader.viewKey(pkg))) {
                                r.put("compare", true).put("snapshot", sourceKey);
                            }
                            ui.post(
                                    () -> {
                                        if (state.owns(mode, seq)) state.assistant.context = memory;
                                    });
                        }
                        finish(mode, seq, r, "");
                    } catch (java.net.SocketTimeoutException timeout) {
                        finish(
                                mode,
                                seq,
                                null,
                                "Request timed out. Check your wallet before retrying.");
                        restoreInput(mode, seq, cmd, quick);
                    } catch (RiffApi.HttpFailure bad) {
                        finish(mode, seq, null, bad.getMessage());
                        restoreInput(mode, seq, cmd, quick);
                    } catch (Exception | LinkageError e) {
                        finish(
                                mode,
                                seq,
                                null,
                                "Response interrupted. Check your wallet before retrying.");
                        restoreInput(mode, seq, cmd, quick);
                    }
                });
    }

    private void restoreInput(String mode, int seq, String cmd, boolean quick) {
        if (quick || cmd.isEmpty()) return;
        ui.post(
                () -> {
                    if (!state.owns(mode, seq)) return;
                    if (state.visible(mode, seq)
                            && customInput != null
                            && customInput.length() == 0) {
                        customInput.setText(cmd);
                        customInput.setSelection(cmd.length());
                    } else if (!state.visible(mode, seq) && state.lane(mode).draft.isEmpty())
                        state.lane(mode).draft = cmd;
                });
    }

    private void setPanelFocusable(boolean focusable) {
        if (panel == null || panelLp == null || wm == null) return;
        int nextFlags =
                focusable
                        ? (WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
                        : (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        if (panelLp.flags != nextFlags) {
            panelLp.flags = nextFlags;
            try {
                wm.updateViewLayout(panel, panelLp);
            } catch (Exception ignored) {
            }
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
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        String[] prompt = {
            "✦ Image prompt",
            "Turn this visible image or post into a detailed, ready-to-use image generation prompt"
        };
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        if (AppRules.gallery(pkg) || p.contains("files")) {
            return new String[][] {
                {"Best photos", "@album/top4"},
                {"Duplicates", "@album/duplicates"},
                prompt,
                {
                    "Visible grid",
                    "Review only the photos on this screen. Compare what is visible and identify"
                        + " the clearest shot by row and column."
                }
            };
        }
        if (reader != null && reader.isDating(pkg)) {
            return new String[][] {
                {
                    "Compare interests",
                    "Compare this dating profile with my interests. What is a real match, what is"
                        + " unknown, and what could I ask?"
                },
                {
                    "Opening line",
                    "Give me one specific natural opening line based on this dating profile"
                },
                {
                    "My profile",
                    "Review my dating profile. Rank the visible photos, improve my prompts and"
                        + " rewrite my bio without inventing details."
                }
            };
        }
        if (p.contains("pinterest"))
            return new String[][] {
                prompt,
                {"Pin copy", "Write a Pinterest title and description for this pin image."},
                {"Visual breakdown", "Analyze this image and its layout."}
            };
        if (p.contains("youtube")) {
            return new String[][] {
                {"Image prompt", prompt[1]},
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
                {
                    "📝 Summarize",
                    "Briefly explain the visible part of this post/reel and the key takeaway"
                },
                prompt,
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
            prompt,
            {
                "✉️ Draft message",
                "Write a clean, ready-to-send email or message based on this screen"
            }
        };
    }

    // ==================== FLOATING PANEL UI ====================

    private void openPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#FFFDF9"));
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), Color.parseColor("#ECE6DD"));
        panel.setBackground(bg);
        panel.setElevation(dp(14));

        // Top row: Mascot + Mode Switcher (Reply | Assistant) + Close
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        panelMascot = new ImageView(this);
        panelMascot.setImageResource(
                "assistant".equals(state.mode)
                        ? R.drawable.riff_devil_bubble
                        : R.drawable.riff_thinking);
        top.addView(panelMascot, new LinearLayout.LayoutParams(dp(26), dp(26)));

        LinearLayout modeWrap = new LinearLayout(this);
        modeWrap.setOrientation(LinearLayout.HORIZONTAL);
        modeWrap.setPadding(dp(2), dp(2), dp(2), dp(2));
        GradientDrawable mwBg = new GradientDrawable();
        mwBg.setColor(Color.parseColor("#F1EEE7"));
        mwBg.setCornerRadius(dp(18));
        modeWrap.setBackground(mwBg);

        tabReply = new TextView(this);
        tabReply.setText("Reply");
        tabReply.setTextSize(12);
        tabReply.setTypeface(Typeface.DEFAULT_BOLD);
        tabReply.setPadding(dp(12), dp(5), dp(12), dp(5));
        tabReply.setOnClickListener(v -> switchMode("reply"));
        modeWrap.addView(tabReply);

        tabAssistant = new TextView(this);
        tabAssistant.setText("Assistant");
        tabAssistant.setTextSize(12);
        tabAssistant.setTypeface(Typeface.DEFAULT_BOLD);
        tabAssistant.setPadding(dp(12), dp(5), dp(12), dp(5));
        tabAssistant.setOnClickListener(v -> switchMode("assistant"));
        modeWrap.addView(tabAssistant);

        LinearLayout.LayoutParams mwLp = new LinearLayout.LayoutParams(-2, -2);
        mwLp.leftMargin = dp(8);
        top.addView(modeWrap, mwLp);

        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView close = new TextView(this);
        close.setText("✕");
        close.setTextSize(16);
        close.setTextColor(Color.parseColor("#6B6472"));
        close.setPadding(dp(8), dp(2), dp(4), dp(2));
        close.setOnClickListener(v -> closePanel());
        top.addView(close);
        panel.addView(top);

        // Mode 1 Bar: Tone pills
        toneBar = new HorizontalScrollView(this);
        toneBar.setHorizontalScrollBarEnabled(false);
        LinearLayout toneRow = new LinearLayout(this);
        String[] tones = {
            "Auto", "Natural", "Funny", "Confident", "Polite", "Flirty", "Professional"
        };
        List<TextView> toneViews = new ArrayList<>();
        for (String t : tones) {
            TextView b = pill(t, t.equals(tone));
            b.setTextSize(12);
            b.setPadding(dp(11), dp(5), dp(11), dp(5));
            toneViews.add(b);
            b.setOnClickListener(
                    v -> {
                        tone = t;
                        for (TextView tv : toneViews)
                            styleTonePill(tv, tv.getText().toString().equals(tone));
                        triggerReplyGeneration("");
                    });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(6);
            toneRow.addView(b, lp);
        }
        toneBar.addView(toneRow);
        LinearLayout.LayoutParams tbl = new LinearLayout.LayoutParams(-1, -2);
        tbl.topMargin = dp(7);
        toneBar.setVisibility("reply".equals(state.mode) ? View.VISIBLE : View.GONE);
        panel.addView(toneBar, tbl);

        // Mode 2 Bar: Context-aware Assistant quick action chips
        quickBar = new HorizontalScrollView(this);
        quickBar.setHorizontalScrollBarEnabled(false);
        LinearLayout quickRow = new LinearLayout(this);
        String[][] qActions = quickActionsForPackage(capturedPackage);
        for (String[] qa : qActions) {
            TextView b = pill(qa[0], false);
            b.setTextSize(12);
            b.setPadding(dp(11), dp(5), dp(11), dp(5));
            final String promptToRun = qa[1];
            b.setOnClickListener(v -> triggerAssistantCommand(promptToRun, true));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(6);
            quickRow.addView(b, lp);
        }
        quickBar.addView(quickRow);
        LinearLayout.LayoutParams qbl = new LinearLayout.LayoutParams(-1, -2);
        qbl.topMargin = dp(7);
        quickBar.setVisibility("assistant".equals(state.mode) ? View.VISIBLE : View.GONE);
        panel.addView(quickBar, qbl);

        // Loading bar
        loadingRow = new LinearLayout(this);
        loadingRow.setOrientation(LinearLayout.HORIZONTAL);
        loadingRow.setGravity(Gravity.CENTER_VERTICAL);
        loadingRow.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(Color.parseColor("#FFF4E6"));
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
        status.setTextColor(Color.parseColor("#77717D"));
        status.setPadding(0, dp(5), 0, dp(2));
        status.setMaxLines(3);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        panel.addView(status);

        // Results ScrollView starts GONE so empty/loading panel stays super compact!
        resultsScroll = new ScrollView(this);
        resultsScroll.setVerticalScrollBarEnabled(true);
        resultsScroll.setVisibility(View.GONE);
        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        resultsScroll.addView(resultsBox, new ScrollView.LayoutParams(-1, -2));
        panel.addView(resultsScroll, new LinearLayout.LayoutParams(-1, -2));

        // Bottom prompt row: EditText + Send button
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        customInput = new EditText(this);
        customInput.setHint(
                "reply".equals(state.mode)
                        ? "Describe the reply you want…"
                        : "Ask or command Riff…");
        customInput.setFilters(
                new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(2400)});
        customInput.setTextSize(12);
        customInput.setSingleLine(true);
        customInput.setTextColor(Color.parseColor("#24212B"));
        customInput.setHintTextColor(Color.parseColor("#9A93A1"));
        customInput.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable inputBg = new GradientDrawable();
        inputBg.setColor(Color.WHITE);
        inputBg.setCornerRadius(dp(14));
        inputBg.setStroke(dp(1), Color.parseColor("#E3DDD5"));
        customInput.setBackground(inputBg);
        customInput.setOnTouchListener(
                (v, e) -> {
                    if (e.getAction() == MotionEvent.ACTION_DOWN) setPanelFocusable(true);
                    return false;
                });
        customInput.setOnEditorActionListener(
                (v, actionId, event) -> {
                    String cmd = customInput.getText().toString().trim();
                    if (!cmd.isEmpty()) {
                        customInput.setText("");
                        handlePromptSend(cmd);
                    }
                    return true;
                });

        sendBtn = new TextView(this);
        sendBtn.setText("➤");
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setTextSize(15);
        sendBtn.setTextColor(Color.WHITE);
        sendBtn.setOnClickListener(
                v -> {
                    String cmd = customInput == null ? "" : customInput.getText().toString().trim();
                    if (!cmd.isEmpty()) {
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
        int panelW = Math.min(dp(322), screenW - dp(20));
        panelLp =
                new WindowManager.LayoutParams(
                        panelW,
                        -2,
                        overlayType(),
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                        PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        computePanelPosition(panelW);
        panel.addOnLayoutChangeListener(
                (view, l, t, r, b, ol, ot, or, ob) -> {
                    if (view != panel || b - t == ob - ot || panelLp == null || bp == null) return;
                    int h = getResources().getDisplayMetrics().heightPixels;
                    int below = bp.y + dp(56);
                    int above = bp.y - dp(8) - (b - t);
                    int target = below + (b - t) <= h - dp(28) ? below : Math.max(dp(28), above);
                    if (target != panelLp.y) {
                        panelLp.y = target;
                        view.post(
                                () -> {
                                    if (view == panel && panelLp != null)
                                        try {
                                            wm.updateViewLayout(panel, panelLp);
                                        } catch (RuntimeException ignored) {
                                        }
                                });
                    }
                });
        try {
            wm.addView(panel, panelLp);
        } catch (RuntimeException e) {
            closePanel();
            return;
        }
        panel.setTranslationY(-dp(4));
        panel.animate().translationY(0f).setDuration(90).start();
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
        int y = by + dp(56);
        if (y > screenH - dp(280)) {
            y = Math.max(dp(48), by - dp(240));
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

    private void showLoading(boolean show, String label) {
        if (loadingRow == null) return;
        if (show) {
            TextView tv = loadingRow.findViewWithTag("loadText");
            if (tv != null) tv.setText("  " + label);
        }
        loadingRow.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void setStatus(String s) {
        if (status != null) {
            status.setText(s);
            status.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private void closePanel() {
        ++choice;
        state.close();
        lastBalance = -1;
        if (panel != null) {
            try {
                wm.removeView(panel);
            } catch (Exception ignored) {
            }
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
            toneBar = null;
            quickBar = null;
        }
    }

    private ImageButton icon(String name, int drawable) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(drawable);
        button.setContentDescription(name);
        button.setTooltipText(name);
        button.setPadding(dp(10), dp(10), dp(10), dp(10));
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#F5F2EC"));
        button.setBackground(bg);
        return button;
    }

    private LinearLayout tools(JSONObject card, String body, String label) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        ImageButton copy = icon("Copy", R.drawable.riff_copy);
        copy.setOnClickListener(
                v -> {
                    ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                            .setPrimaryClip(ClipData.newPlainText("Riff", body));
                    if (Build.VERSION.SDK_INT < 33)
                        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
                });
        row.addView(copy, new LinearLayout.LayoutParams(dp(40), dp(40)));
        boolean saved = card.optBoolean("saved");
        ImageButton save =
                icon(
                        saved ? "Saved" : "Save",
                        saved ? R.drawable.riff_saved : R.drawable.riff_save);
        save.setEnabled(!saved && !card.optBoolean("saving"));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
        lp.leftMargin = dp(5);
        row.addView(save, lp);
        save.setOnClickListener(
                v -> {
                    if (card.optBoolean("saving") || card.optBoolean("saved")) return;
                    try {
                        card.put("saving", true);
                    } catch (JSONException ignored) {
                    }
                    save.setEnabled(false);
                    RiffApi api = new RiffApi(this);
                    workers.execute(
                            () -> {
                                boolean success = false;
                                try {
                                    success =
                                            api.call(
                                                            new JSONObject()
                                                                    .put("operation", "save")
                                                                    .put("text", body)
                                                                    .put(
                                                                            "label",
                                                                            RiffIntent.cut(
                                                                                    label, 60)))
                                                    .optBoolean("saved");
                                } catch (Exception ignored) {
                                }
                                final boolean ok = success;
                                ui.post(
                                        () -> {
                                            try {
                                                card.put("saving", false).put("saved", ok);
                                            } catch (JSONException ignored) {
                                            }
                                            if (panel != null && state.current().result != null) {
                                                JSONArray list =
                                                        state.current()
                                                                .result
                                                                .optJSONArray("suggestions");
                                                for (int i = 0;
                                                        list != null && i < list.length();
                                                        i++)
                                                    if (list.optJSONObject(i) == card) {
                                                        if (save.isAttachedToWindow()) {
                                                            save.setEnabled(!ok);
                                                            if (ok) {
                                                                save.setImageResource(
                                                                        R.drawable.riff_saved);
                                                                save.setContentDescription("Saved");
                                                                save.setTooltipText("Saved");
                                                            }
                                                        } else renderLane();
                                                    }
                                            }
                                            if (api.valid())
                                                Toast.makeText(
                                                                this,
                                                                ok
                                                                        ? "Added to Saved"
                                                                        : "Couldn't save. Try"
                                                                              + " again.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                        });
                            });
                });
        return row;
    }

    private void addReviewActions(LinearLayout card, int seq, String answer) {
        JSONObject result = state.assistant.result;
        String review = result.optString("reviewKind", "");
        if (result.optBoolean("compare") || !review.isEmpty()) {
            String snapshot = result.optString("snapshot", "");
            LinearLayout buttons = new LinearLayout(this);
            String[] directions =
                    result.optBoolean("compare")
                            ? new String[] {"left", "right"}
                            : new String[] {result.optString("direction", "")};
            for (String dir : directions) {
                boolean cart = "cart".equals(review);
                TextView verify =
                        pill(
                                cart
                                        ? "Confirm add to cart"
                                        : dir.equals("left") ? "← Swipe left" : "Swipe right →",
                                false);
                verify.setTextSize(12);
                verify.setOnClickListener(
                        v -> {
                            if (state.visible("assistant", seq))
                                runLocal(
                                        new RiffIntent(cart ? "cart" : "scroll", dir),
                                        true,
                                        snapshot);
                        });
                buttons.addView(verify, new LinearLayout.LayoutParams(0, dp(42), 1f));
            }
            card.addView(buttons);
        }
        if (result.optBoolean("email")) {
            TextView compose = pill("Open email draft", false);
            compose.setOnClickListener(
                    v -> {
                        if (!state.visible("assistant", seq)) return;
                        String[] lines = answer.split("\\n", 2);
                        boolean subject =
                                lines.length > 1
                                        && lines[0].matches("(?i)^(subject|विषय|વિષય)[:：].*");
                        String title =
                                subject ? lines[0].replaceFirst("^[^:：]+[:：]", "").trim() : "";
                        String text = subject ? lines[1].trim() : answer;
                        android.net.Uri uri =
                                android.net.Uri.parse(
                                        "mailto:?subject="
                                                + android.net.Uri.encode(title)
                                                + "&body="
                                                + android.net.Uri.encode(text));
                        try {
                            startActivity(
                                    new Intent(Intent.ACTION_SENDTO, uri)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (RuntimeException missing) {
                            setStatus("No email app found. Copy the draft instead.");
                        }
                    });
            card.addView(compose);
        }
        if (result.optBoolean("whatsapp")) {
            TextView share = pill("Choose recipient in WhatsApp", false);
            share.setOnClickListener(
                    v -> {
                        if (!state.visible("assistant", seq)) return;
                        RiffAccessibilityService reader = RiffAccessibilityService.instance;
                        if (reader == null || !reader.draftWhatsApp(answer))
                            setStatus("Could not open WhatsApp. Copy the draft instead.");
                    });
            card.addView(share);
        }
    }

    private void showProposal(LinearLayout card, int seq) {
        if (state.assistant.result.optBoolean("whatsapp")
                || state.assistant.result.optBoolean("compare")
                || state.assistant.result.optBoolean("email")) return;
        JSONArray actions = state.assistant.result.optJSONArray("actions");
        if (actions == null || actions.length() != 1) return;
        JSONObject action = actions.optJSONObject(0);
        if (action == null || action.optBoolean("submit")) return;
        String kind = action.optString("type");
        if (!Arrays.asList("scroll", "open_app", "type", "back", "home", "play_youtube")
                .contains(kind)) return;
        String payload = action.optString(kind.equals("scroll") ? "direction" : "text").trim();
        if (kind.equals("scroll")
                && !Arrays.asList("left", "right", "up", "down").contains(payload)) return;
        String actionName = kind.equals("type") ? "Insert draft" : kind.replace('_', ' ');
        TextView confirm = pill("Confirm · " + actionName + " " + payload, false);
        confirm.setTextSize(12);
        confirm.setOnClickListener(
                v -> {
                    if (state.visible("assistant", seq)) runLocal(new RiffIntent(kind, payload));
                });
        card.addView(confirm);
    }

    private void notifyCreditEmpty() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(
                    new NotificationChannel(
                            "riff_account",
                            "Riffli account",
                            NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open =
                PendingIntent.getActivity(
                        this,
                        22,
                        new Intent(this, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder =
                Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(this, "riff_account")
                        : new Notification.Builder(this);
        nm.notify(
                22,
                builder.setSmallIcon(R.drawable.riff_bubble)
                        .setContentTitle("Riff needs a top-up")
                        .setContentText(
                                "Your credits are finished. Tap to add more—no subscription.")
                        .setAutoCancel(true)
                        .setContentIntent(open)
                        .build());
    }

    /**
     * Mode 2: Renders ONE rich, adaptive best answer card (compact when short, scrollable when
     * detailed).
     */
    private void showAssistantAnswer(JSONArray s, int creditsLeft, int seq) {
        if (panel == null || resultsBox == null || !state.visible("assistant", seq)) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        JSONObject o = s.length() > 0 ? s.optJSONObject(0) : null;
        if (o == null) {
            setStatus("Couldn't generate an answer. Try again.");
            return;
        }

        String label = o.optString("label", "Riff Answer");
        final String answerText = o.optString("text", "");
        setStatus(creditsLeft >= 0 ? label + " · " + creditsLeft + " credits left" : label);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(2), Color.parseColor("#F5B7B1"));
        card.setBackground(g);

        TextView body = new TextView(this);
        body.setText(answerText);
        body.setTextIsSelectable(true);
        body.setTextSize(13);
        body.setLineSpacing(dp(2), 1.05f);
        body.setTextColor(Color.parseColor("#24212B"));
        card.addView(body);

        addReviewActions(card, seq, answerText);
        showProposal(card, seq);
        card.addView(tools(o, answerText, label), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.topMargin = dp(6);
        resultsBox.addView(card, cardLp);

        if (resultsScroll != null) {
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            resultsScroll.setVisibility(View.VISIBLE);
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.36f);
            final ScrollView visibleResults = resultsScroll;
            resultsScroll.scrollTo(0, 0);
            resultsScroll.post(
                    () -> {
                        if (visibleResults != resultsScroll || state.current().ticket != seq)
                            return;
                        if (resultsScroll.getHeight() > maxH) {
                            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, maxH));
                        }
                        refreshPanelLayout();
                    });
        }
        refreshPanelLayout();
    }

    /** Mode 1: Renders 3 tailored chat/email reply cards to tap & insert. */
    private void showReplySuggestions(JSONArray s, int creditsLeft, int seq) {
        if (panel == null || resultsBox == null || !state.visible("reply", seq)) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        String origin = state.reply.result.optBoolean("instant") ? "Quick drafts" : "Tap to insert";
        setStatus(creditsLeft >= 0 ? origin + " · " + creditsLeft + " credits left" : origin);
        String[] colors = {"#FFF0B8", "#E4DAFF", "#C3EEDC"};
        int count = Math.min(3, s.length());
        for (int i = 0; i < count; i++) {
            JSONObject o = s.optJSONObject(i);
            if (o == null) continue;
            final String text = o.optString("text", "").trim();
            if (text.isEmpty()) continue;
            String lbl = o.optString("label", "Reply").toUpperCase(Locale.ROOT);
            TextView card = new TextView(this);
            android.text.SpannableString sp = new android.text.SpannableString(lbl + "\n" + text);
            int ll = lbl.length();
            sp.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, ll, 0);
            sp.setSpan(new android.text.style.RelativeSizeSpan(.72f), 0, ll, 0);
            sp.setSpan(
                    new android.text.style.ForegroundColorSpan(Color.parseColor("#77717D")),
                    0,
                    ll,
                    0);
            card.setText(sp);
            card.setLineSpacing(dp(1), 1f);
            card.setTextColor(Color.parseColor("#24212B"));
            card.setTextSize(13);
            card.setPadding(dp(10), dp(7), dp(10), dp(7));
            GradientDrawable g = new GradientDrawable();
            g.setColor(Color.WHITE);
            g.setCornerRadius(dp(14));
            g.setStroke(dp(2), Color.parseColor(colors[i % 3]));
            LinearLayout line = new LinearLayout(this);
            line.setBackground(g);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(0, 0, dp(5), 0);
            line.addView(card, new LinearLayout.LayoutParams(0, -2, 1f));
            line.addView(tools(o, text, o.optString("label", "Reply")));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            card.setOnClickListener(v -> pick(text));
            resultsBox.addView(line, lp);
        }
        TextView again = pill("↻  Regenerate · 1 credit", false);
        again.setTextSize(12);
        again.setPadding(dp(10), dp(4), dp(10), dp(4));
        again.setOnClickListener(v -> triggerReplyGeneration(""));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, dp(32));
        al.topMargin = dp(7);
        resultsBox.addView(again, al);

        if (resultsScroll != null) {
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            resultsScroll.setVisibility(View.VISIBLE);
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.34f);
            final ScrollView visibleResults = resultsScroll;
            resultsScroll.scrollTo(0, 0);
            resultsScroll.post(
                    () -> {
                        if (visibleResults != resultsScroll || state.current().ticket != seq)
                            return;
                        if (resultsScroll.getHeight() > maxH) {
                            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, maxH));
                        }
                        refreshPanelLayout();
                    });
        }
        refreshPanelLayout();
    }

    private void pick(String text) {
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        final String context = state.reply.context, pkg = capturedPackage;
        final String key =
                state.reply.result != null ? state.reply.result.optString("sourceKey", "") : "";
        int ticket = state.reply.ticket;
        hideKeyboardAndUnfocus();
        if (a == null || !state.visible("reply", ticket)) return;
        workers.execute(
                () -> {
                    boolean ok = false;
                    try {
                        if (!key.isEmpty()
                                && ChatSnapshot.safeToInsert(context)
                                && a.matching(pkg)
                                && key.equals(a.viewKey(pkg))
                                && context.equals(a.readVisibleChat())
                                && state.visible("reply", ticket)
                                && a.matching(pkg)) ok = a.insertIntoMessageBox(text);
                    } catch (RuntimeException ignored) {
                    }
                    final boolean inserted = ok;
                    ui.post(
                            () -> {
                                if (!state.visible("reply", ticket)) return;
                                if (!inserted) {
                                    setStatus(
                                            "Chat changed or draft present. Copy to paste"
                                                + " manually.");
                                    return;
                                }
                                Toast.makeText(
                                                this,
                                                "Draft added. Review and tap Send.",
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
        workers.shutdownNow();
        ui.removeCallbacks(pendingHide);
        stopAutoScroll(false);
        hideDismissZone();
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
