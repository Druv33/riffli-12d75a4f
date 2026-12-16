package app.riffli;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Floating Riff bubble with free placement, drag-to-cancel, Reply mode (3 replies), and Red Devil Autonomous Assistant Agent. */
public class RiffBubbleService extends Service {
    public static volatile boolean running = false;
    private static volatile RiffBubbleService activeInstance = null;
    private static final String DEFAULT_API_BASE = "https://riffli.lovable.app";
    public static String apiBase = DEFAULT_API_BASE, tone = "Auto", language = "Auto", accessToken = "", refreshToken = "", supabaseUrl = "", supabaseKey = "", customApiKey = "", userId = "";
    public static boolean autoMemory = true;
    public static volatile int cachedCredits = -1;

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
    private boolean dismissHover = false;
    private volatile boolean autoScrolling = false;
    private volatile boolean taskInProgress = false;
    private volatile boolean voiceListening = false;
    private volatile boolean continuousVoiceActive = false;
    private volatile boolean activeVoiceRun = false;
    private final Runnable continuousVoiceRestartRunnable = this::startContinuousVoiceInternal;
    private String activeVoiceGoal = "";
    private int activeLoopStep = 1;
    private String activeLoopHistory = "";
    private SpeechRecognizer speechRecognizer;
    private android.media.AudioManager.OnAudioFocusChangeListener voiceFocusListener;
    private long lastAssistantTapAt = 0L;
    private Runnable singleTapVoiceRunnable = null;
    private int autoScrollIntervalMs = 6000;
    private Runnable autoScrollTask;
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
    private int requestSeq = 0;
    private String lastCapturedChat = "";
    private String capturedPackage = "";
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final BubbleVisibility visibility = new BubbleVisibility();
    private final Runnable pendingHide = () -> {
        if (panel != null || autoScrolling || taskInProgress) {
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
        svc.ui.post(() -> {
            if (visible) {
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
        svc.ui.post(() -> {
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
            bubble.setImageResource(assistant ? R.drawable.riff_devil_bubble : R.drawable.riff_bubble_img);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.parseColor("#FAF3E3"));
            bubble.setBackground(ring);
        }
        if (panelMascot != null) {
            panelMascot.setImageResource(assistant ? R.drawable.riff_devil_bubble : R.drawable.riff_thinking);
        }
    }

    private void applyBubbleVisibility(boolean visible) {
        if (bubble == null) return;
        if (visible) {
            if (bubble.getVisibility() != View.VISIBLE) {
                bubble.animate().cancel();
                bubble.setVisibility(View.VISIBLE);
                bubble.setScaleX(0.75f);
                bubble.setScaleY(0.75f);
                bubble.setAlpha(0f);
                bubble.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(200)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.05f)).start();
            } else if (bubble.getAlpha() < 0.99f) {
                bubble.animate().cancel();
                bubble.setAlpha(1f);
                bubble.setScaleX(1f);
                bubble.setScaleY(1f);
            }
            startContinuousVoiceLoop();
        } else {
            stopContinuousVoiceLoop();
            closePanel();
            if (bubble.getVisibility() != View.GONE) {
                bubble.animate().cancel();
                bubble.setVisibility(View.GONE);
            }
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            getSharedPreferences("riff", MODE_PRIVATE).edit().putBoolean("bubbleEnabled", false).apply();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && "ENABLE_MIC_FGS".equals(intent.getAction())) {
            activeInstance = this;
            startForegroundNote();
            if (running) {
                startContinuousVoiceLoop();
            }
            return START_STICKY;
        }
        activeInstance = this;
        startForegroundNote();
        if (intent != null && "SHOW_SETUP_GUIDE".equals(intent.getAction())) {
            if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
            String title = intent.getStringExtra("guideTitle");
            String body = intent.getStringExtra("guideBody");
            ui.post(() -> showSetupGuide(title != null ? title : "Riffli Setup Guide", body != null ? body : "Turn on the switch, then return to Riffli."));
            return START_NOT_STICKY;
        }
        SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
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
        if (refreshToken != null && !refreshToken.isEmpty()) ed.putString("refreshToken", refreshToken);
        else refreshToken = pref.getString("refreshToken", "");
        if (supabaseUrl != null && !supabaseUrl.isEmpty()) ed.putString("supabaseUrl", supabaseUrl);
        else supabaseUrl = pref.getString("supabaseUrl", "");
        if (supabaseKey != null && !supabaseKey.isEmpty()) ed.putString("supabaseKey", supabaseKey);
        else supabaseKey = pref.getString("supabaseKey", "");
        if (customApiKey != null && !customApiKey.isEmpty()) ed.putString("customApiKey", customApiKey);
        else customApiKey = pref.getString("customApiKey", "");
        if (userId != null && !userId.isEmpty()) ed.putString("userId", userId);
        else userId = pref.getString("userId", "");
        autoMemory = pref.getBoolean("autoMemory", autoMemory);
        if (cachedCredits < 0) cachedCredits = pref.getInt("cachedCredits", -1);
        ed.putBoolean("autoMemory", autoMemory);
        ed.apply();
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        boolean bgOk = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        boolean authOk = accessToken != null && !accessToken.isEmpty() && userId != null && !userId.isEmpty();
        if (!authOk || !Settings.canDrawOverlays(this) || !bgOk) {
            pref.edit().putBoolean("bubbleEnabled", false).apply();
            running = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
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
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            screenW - dp(24), -2, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(24);
        try { wm.addView(setupGuideView, lp); } catch (Exception ignored) { setupGuideView = null; }
    }

    private void removeSetupGuide() {
        if (setupGuideView != null && wm != null) {
            try { wm.removeView(setupGuideView); } catch (Exception ignored) {}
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
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            sz, sz, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(42);
        dismissZone.setAlpha(0f);
        dismissZone.setScaleX(0.6f);
        dismissZone.setScaleY(0.6f);
        try {
            try { wm.addView(dismissZone, lp); } catch (Exception ignored) { dismissZone = null; }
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
            dismissZone.animate().scaleX(near ? 1.2f : 1f).scaleY(near ? 1.2f : 1f).setDuration(120).start();
            if (near) vibrateShort(18);
        }
    }

    private void hideDismissZone() {
        dismissHover = false;
        if (dismissZone != null && wm != null) {
            try { wm.removeView(dismissZone); } catch (Exception ignored) {}
            dismissZone = null;
        }
    }

    // ==================== ENDLESS AUTO-SCROLL ENGINE ====================

    private void startAutoScroll(int intervalSec) {
        stopVoiceListening(false);
        stopAutoScroll(false);
        autoScrollIntervalMs = Math.max(2500, Math.min(20000, intervalSec * 1000));
        autoScrolling = true;
        closePanel();
        showAutoScrollPill();
        Toast.makeText(this, "Endless scroll ON · Tap Stop anytime", Toast.LENGTH_SHORT).show();
        autoScrollTask = new Runnable() {
            @Override public void run() {
                if (!autoScrolling) return;
                new Thread(() -> {
                    RiffAccessibilityService reader = RiffAccessibilityService.instance;
                    if (reader != null && autoScrolling) {
                        reader.performVerticalSwipe(true);
                    }
                    if (autoScrolling) {
                        ui.postDelayed(autoScrollTask, autoScrollIntervalMs);
                    }
                }).start();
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

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            -2, -2, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(76);
        try { wm.addView(autoScrollPill, lp); } catch (Exception ignored) { autoScrollPill = null; }
    }

    private void removeAutoScrollPill() {
        if (autoScrollPill != null && wm != null) {
            try { wm.removeView(autoScrollPill); } catch (Exception ignored) {}
            autoScrollPill = null;
        }
    }

    // ==================== FOREGROUND NOTIFICATION ====================

    private void startForegroundNote() {
        String ch = "riff_v2";
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(ch, "Riffli Floating Assistant", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Keeps the Riffli floating bubble ready over your apps");
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 10, openIntent, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stopPi = PendingIntent.getService(this, 1, new Intent(this, RiffBubbleService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE);

        Bitmap largeIcon = BitmapFactory.decodeResource(getResources(), R.drawable.riff_bubble_img);
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, ch) : new Notification.Builder(this);
        Notification n = nb
            .setSmallIcon(R.drawable.ic_stat_riff).setColor(0xFFFF5A36)
            .setLargeIcon(largeIcon)
            .setColor(Color.parseColor("#FF6B35"))
            .setOngoing(true)
            .setContentTitle("Riffli is ready")
            .setContentText("Hands-free voice & replies ready over your apps")
            .setContentIntent(openPi)
            .addAction(new Notification.Action.Builder(null, "Open App", openPi).build())
            .addAction(new Notification.Action.Builder(null, "Turn Off", stopPi).build())
            .build();
        if (Build.VERSION.SDK_INT >= 34) {
            boolean hasMic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            int fgsType = hasMic
                ? (android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE | android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                : android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            try {
                startForeground(7, n, fgsType);
            } catch (Exception e) {
                startForeground(7, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            }
        }
        else startForeground(7, n);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int overlayType() { return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE; }

    private void vibrateShort(long ms) {
        try {
            if (Build.VERSION.SDK_INT >= 26) ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(VibrationEffect.createOneShot(ms, 120));
        } catch (Exception ignored) {}
    }

    private void saveBubblePosition(int x, int y) {
        getSharedPreferences("riff", MODE_PRIVATE).edit()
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

        // Continuous 60fps overlay animation disabled for instant 0-lag touch response.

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

        bp = new WindowManager.LayoutParams(
            size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        bp.gravity = Gravity.TOP | Gravity.START;
        bp.x = clampedX;
        bp.y = clampedY;
        bubble.setVisibility(startVisible ? View.VISIBLE : View.GONE);

        final int touchSlop = dp(20);
        bubble.setOnTouchListener(new View.OnTouchListener() {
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
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - sx;
                        float dy = e.getRawY() - sy;
                        if (!moved && Math.hypot(dx, dy) > touchSlop) {
                            moved = true;
                            showDismissZone();
                        }
                        if (moved) {
                            int sw = getResources().getDisplayMetrics().widthPixels;
                            int sh = getResources().getDisplayMetrics().heightPixels;
                            bp.x = Math.max(dp(4), Math.min(sw - size - dp(4), ox + (int) dx));
                            bp.y = Math.max(dp(36), Math.min(sh - size - dp(24), oy + (int) dy));
                            try { wm.updateViewLayout(bubble, bp); } catch (Exception ignored) {}
                            repositionPanelUnderBubble();
                            updateDismissHover(bp.x + size / 2, bp.y + size / 2);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140)
                            .setInterpolator(new android.view.animation.OvershootInterpolator()).start();
                        boolean shouldDismiss = moved && dismissHover;
                        hideDismissZone();
                        if (shouldDismiss) {
                            vibrateShort(25);
                            stopAutoScroll(false);
                            closePanel();
                            RiffAccessibilityService.dismissedPackage = RiffAccessibilityService.lastPackage;
                            visibility.hidden();
                            applyBubbleVisibility(false);
                            Toast.makeText(RiffBubbleService.this, "Riff hidden for this app · Ready in your next app", Toast.LENGTH_SHORT).show();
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
        try { wm.addView(bubble, bp); } catch (Exception ignored) { bubble = null; return; }
        if (startVisible) startContinuousVoiceLoop();
    }

    private TextView pill(String text, boolean primary) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextSize(14);
        b.setTextColor(Color.parseColor(primary ? "#3A2410" : "#24212B"));
        b.setPadding(dp(14), dp(7), dp(14), dp(7));
        GradientDrawable g = primary
            ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#FFF0B8"), Color.parseColor("#FFC184")})
            : new GradientDrawable();
        if (!primary) g.setColor(Color.parseColor("#F1EEE7"));
        g.setCornerRadius(dp(40));
        b.setBackground(g);
        b.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80);
            else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) v.animate().scaleX(1f).scaleY(1f).setDuration(160);
            return false;
        });
        return b;
    }

    private void onBubbleTap() {
        long now = SystemClock.uptimeMillis();
        if (now - lastTapHandledAt < 260L) return;
        lastTapHandledAt = now;
        if (autoScrolling) {
            stopAutoScroll(true);
            return;
        }
        if (taskInProgress && panel == null) {
            // Instant mid-task cancel on bubble tap
            requestSeq++;
            taskInProgress = false;
            activeVoiceRun = false;
            stopVoiceListening(false);
            vibrateShort(25);
            Toast.makeText(this, "Riff paused", Toast.LENGTH_SHORT).show();
            return;
        }
        if (panel != null) { closePanel(); return; }
        ui.removeCallbacks(pendingHide);
        visibility.show();
        boolean isChat = RiffAccessibilityService.lastDetectedChatMode;
        activeMode = isChat ? "reply" : "assistant";
        capturedPackage = RiffAccessibilityService.lastPackage;
        lastCapturedChat = "";
        applyBubbleTheme(!isChat);

        // First-time Assistant tap: ask Microphone permission ONCE so hands-free background voice runs automatically!
        if (!isChat && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
            if (!pref.getBoolean("micPromptedOnce", false)) {
                pref.edit().putBoolean("micPromptedOnce", true).apply();
                try {
                    Intent i = new Intent(this, MainActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    i.putExtra(MainActivity.EXTRA_REQUEST_MIC, true);
                    startActivity(i);
                    Toast.makeText(this, "Allow Microphone once — Riff will listen hands-free in background", Toast.LENGTH_SHORT).show();
                    return;
                } catch (Exception ignored) {}
            }
        }

        // Pause background voice while panel is open so user can type or pick replies cleanly
        stopVoiceListening(false);
        openPanel();
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showSignInCard("Sign in with Google inside Riffli to use Reply & Assistant.");
            return;
        }
        if (cachedCredits == 0) {
            showTopUpCard("You're out of credits. Top up a pack to keep using Reply & Assistant.", 1);
            return;
        }
        if ("reply".equals(activeMode)) {
            triggerReplyGeneration("", "");
        } else {
            showLoading(false, null);
            boolean hasMic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            setStatus(hasMic ? "Hands-free voice ON · Speak anytime or type below" : "Type a command below");
        }
    }

    private void openAssistantPanelClean() {
        openPanel();
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showSignInCard("Sign in with Google inside Riffli to use Reply & Assistant.");
            return;
        }
        showLoading(false, null);
        setStatus("Tap bubble to speak, or type below");
    }

    public static void setVoiceListeningVisual(boolean listening) {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        svc.voiceListening = listening;
        svc.ui.post(() -> {
            if (listening) svc.vibrateShort(22);
            if (svc.bubble != null) {
                float s = listening ? 1.12f : 1.0f;
                svc.bubble.animate().scaleX(s).scaleY(s).setDuration(160).start();
            }
        });
    }

    public static void onVoiceCommandCaptured(String spoken) {
        RiffBubbleService svc = activeInstance;
        if (svc == null || spoken == null || spoken.trim().isEmpty()) return;
        final String clean = spoken.trim();
        svc.ui.post(() -> {
            String lower = clean.toLowerCase(Locale.ROOT);
            if (lower.equals("stop") || lower.equals("ruko") || lower.equals("cancel") || lower.equals("band karo")) {
                svc.requestSeq++;
                svc.taskInProgress = false;
                svc.activeVoiceRun = false;
                Toast.makeText(svc, "Stopped ✓", Toast.LENGTH_SHORT).show();
                return;
            }
            if (lower.equals("open chat") || lower.equals("chat kholo") || lower.equals("type") || lower.equals("keyboard")) {
                svc.openAssistantPanelClean();
                return;
            }
            if (svc.tryExecuteLocalCommand(clean)) return;
            svc.triggerAssistantCommandInternal(clean, true, 1, "");
        });
    }

    private void startBubbleVoiceSession() {
        if (accessToken.isEmpty() || userId.isEmpty()) {
            openAssistantPanelClean();
            return;
        }
        // On-device 18+ & sensitive screen check before even starting voice
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        if (reader != null) {
            String quickText = reader.readVisibleChat();
            String restricted = reader.checkRestrictedScreen(quickText, RiffAccessibilityService.lastPackage);
            if (restricted != null) {
                Toast.makeText(this, "Riff Assistant stays paused on 18+ or sensitive screens.", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        // Launch invisible 1px foreground VoiceCaptureActivity so Android 11-16 ALWAYS grants mic access cleanly!
        try {
            Intent vi = new Intent(this, VoiceCaptureActivity.class);
            vi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            vi.putExtra(VoiceCaptureActivity.EXTRA_LOCALE, resolveVoiceLocale());
            startActivity(vi);
            return;
        } catch (Exception ignored) {
            // Fallback below if activity launch fails
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            try {
                Intent i = new Intent(this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                i.putExtra(MainActivity.EXTRA_REQUEST_MIC, true);
                startActivity(i);
                Toast.makeText(this, "Allow Microphone once to talk to Riff", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {
                openAssistantPanelClean();
            }
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            openAssistantPanelClean();
            return;
        }
        ui.post(() -> {
            try {
                stopVoiceListening(false);
                if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
                speechRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            } else {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            }
                // Temporarily request transient audio focus so playing Reels/Videos pause while you speak
                try {
                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) {
                        voiceFocusListener = focusChange -> {};
                        am.requestAudioFocus(voiceFocusListener, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE);
                    }
                } catch (Exception ignored) {}

                speechRecognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) {
                        voiceListening = true;
                        vibrateShort(22);
                        Toast.makeText(RiffBubbleService.this, "Listening…", Toast.LENGTH_SHORT).show();
                        if (bubble != null) {
                            bubble.animate().scaleX(1.10f).scaleY(1.10f).setDuration(180).start();
                        }
                    }
                    @Override public void onBeginningOfSpeech() {}
                    @Override public void onRmsChanged(float rmsdB) {}
                    @Override public void onBufferReceived(byte[] buffer) {}
                    @Override public void onEndOfSpeech() {
                        if (bubble != null) bubble.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                    }
                    @Override public void onError(int error) {
                        stopVoiceListening(false);
                        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            Toast.makeText(RiffBubbleService.this, "Didn't catch that — tap bubble & speak again", Toast.LENGTH_SHORT).show();
                        } else if (error == SpeechRecognizer.ERROR_AUDIO || error == SpeechRecognizer.ERROR_CLIENT || error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                            Toast.makeText(RiffBubbleService.this, "Mic unavailable on this app — type below", Toast.LENGTH_SHORT).show();
                            openAssistantPanelClean();
                        }
                    }
                    @Override public void onResults(Bundle results) {
                        stopVoiceListening(false);
                        ArrayList<String> matches = results != null
                            ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            : null;
                        String spoken = (matches != null && !matches.isEmpty() && matches.get(0) != null)
                            ? matches.get(0).trim()
                            : "";
                        if (spoken.isEmpty()) return;
                        String lower = spoken.toLowerCase(Locale.ROOT);
                        if (lower.equals("stop") || lower.equals("ruko") || lower.equals("cancel") || lower.equals("band karo")) {
                            requestSeq++;
                            taskInProgress = false;
                            activeVoiceRun = false;
                            Toast.makeText(RiffBubbleService.this, "Stopped ✓", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        // Instant 0-credit local device commands first
                        if (tryExecuteLocalCommand(spoken)) return;
                        // Execute hands-free on screen with zero floating text clutter!
                        triggerAssistantCommandInternal(spoken, true, 1, "");
                    }
                    @Override public void onPartialResults(Bundle partialResults) {}
                    @Override public void onEvent(int eventType, Bundle params) {}
                });
                Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                String voiceLang = resolveVoiceLocale();
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLang);
                intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceLang);
                intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
                intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L);
                intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L);
                speechRecognizer.startListening(intent);
            } catch (Exception e) {
                stopVoiceListening(false);
                openAssistantPanelClean();
            }
        });
    }

    private String resolveVoiceLocale() {
        String lang = language == null ? "Auto" : language.trim().toLowerCase(Locale.ROOT);
        if (lang.contains("hindi") && !lang.contains("hinglish")) return "hi-IN";
        if (lang.contains("gujarati")) return "gu-IN";
        if (lang.contains("marathi")) return "mr-IN";
        if (lang.contains("tamil")) return "ta-IN";
        if (lang.contains("telugu")) return "te-IN";
        if (lang.contains("bengali")) return "bn-IN";
        if (lang.contains("spanish")) return "es-ES";
        if (lang.contains("french")) return "fr-FR";
        if (lang.contains("hinglish") || lang.equals("auto") || lang.isEmpty()) return "en-IN";
        return Locale.getDefault().toLanguageTag();
    }

    private void startContinuousVoiceLoop() {
        if (!running || bubble == null || bubble.getVisibility() != View.VISIBLE) return;
        if (accessToken.isEmpty() || userId.isEmpty()) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
        continuousVoiceActive = true;
        ui.removeCallbacks(continuousVoiceRestartRunnable);
        ui.postDelayed(continuousVoiceRestartRunnable, 450L);
    }

    private void stopContinuousVoiceLoop() {
        continuousVoiceActive = false;
        ui.removeCallbacks(continuousVoiceRestartRunnable);
        stopVoiceListening(false);
    }

    private void scheduleContinuousVoiceRestart(long delayMs) {
        ui.removeCallbacks(continuousVoiceRestartRunnable);
        if (!continuousVoiceActive || !running || bubble == null || bubble.getVisibility() != View.VISIBLE) return;
        ui.postDelayed(continuousVoiceRestartRunnable, delayMs);
    }

    private void startContinuousVoiceInternal() {
        if (!continuousVoiceActive || !running || bubble == null || bubble.getVisibility() != View.VISIBLE) return;
        if (panel != null || taskInProgress || autoScrolling || voiceListening) {
            scheduleContinuousVoiceRestart(1400L);
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            continuousVoiceActive = false;
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
        try {
            stopVoiceListening(false);
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    voiceListening = true;
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {
                    voiceListening = false;
                }
                @Override public void onError(int error) {
                    stopVoiceListening(false);
                    if (!continuousVoiceActive) return;
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        continuousVoiceActive = false;
                        return;
                    }
                    long delay = (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) ? 700L : 3500L;
                    scheduleContinuousVoiceRestart(delay);
                }
                @Override public void onResults(Bundle results) {
                    stopVoiceListening(false);
                    ArrayList<String> matches = results != null
                        ? results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        : null;
                    String spoken = (matches != null && !matches.isEmpty() && matches.get(0) != null)
                        ? matches.get(0).trim()
                        : "";
                    if (spoken.length() >= 2 && panel == null && !taskInProgress) {
                        onVoiceCommandCaptured(spoken);
                        scheduleContinuousVoiceRestart(1800L);
                    } else {
                        scheduleContinuousVoiceRestart(700L);
                    }
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            String voiceLang = resolveVoiceLocale();
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLang);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, voiceLang);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L);
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            stopVoiceListening(false);
            scheduleContinuousVoiceRestart(4000L);
        }
    }

    private void stopVoiceListening(boolean vibrate) {
        voiceListening = false;
        try {
            if (voiceFocusListener != null) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.abandonAudioFocus(voiceFocusListener);
                voiceFocusListener = null;
            }
        } catch (Exception ignored) {}
        ui.post(() -> {
            if (bubble != null) bubble.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
            if (speechRecognizer != null) {
                try { speechRecognizer.stopListening(); } catch (Exception ignored) {}
                try { speechRecognizer.destroy(); } catch (Exception ignored) {}
                speechRecognizer = null;
            }
        });
        if (vibrate) vibrateShort(14);
    }

    private void switchMode(String nextMode) {
        if (nextMode.equals(activeMode)) return;
        requestSeq++;
        taskInProgress = false;
        activeMode = nextMode;
        boolean isAssistant = "assistant".equals(activeMode);
        applyBubbleTheme(isAssistant);
        styleModeTabs();
        clearResultsCompact();
        showLoading(false, null);
        if (!isAssistant) {
            if (toneBar != null) toneBar.setVisibility(View.VISIBLE);
            if (quickBar != null) quickBar.setVisibility(View.GONE);
            triggerReplyGeneration("", "");
        } else {
            if (toneBar != null) toneBar.setVisibility(View.GONE);
            if (quickBar != null) quickBar.setVisibility(View.VISIBLE);
            setStatus("Ask anything or pick a quick action");
        }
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
            try { wm.updateViewLayout(panel, panelLp); } catch (Exception ignored) {}
        }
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

    private String extractUrlFromText(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        Matcher m = Pattern.compile("(https?://[^\\s<>\"')]+|(?:www\\.)[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}[^\\s<>\"')]*)").matcher(raw);
        if (m.find()) {
            String u = m.group(1);
            while (u.endsWith(".") || u.endsWith(",") || u.endsWith(")") || u.endsWith("]")) {
                u = u.substring(0, u.length() - 1);
            }
            return u;
        }
        return "";
    }

    private boolean tryExecuteLocalCommand(String rawCmd) {
        if (accessToken.isEmpty() || userId.isEmpty()) return false;
        if (cachedCredits == 0) {
            ui.post(() -> showTopUpCard("You're out of credits. Top up a pack to keep using Reply & Assistant.", 1));
            return true;
        }
        final String cmd = rawCmd.trim();
        final String p = cmd.toLowerCase(Locale.ROOT);
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        if (reader == null) return false;

        // 0. Open screen link / URL in Chrome Incognito (or normal Chrome)
        boolean wantsIncognito = p.contains("incognito") || p.contains("private tab") || p.contains("private mode");
        boolean wantsLinkOpen = p.contains("link") || p.contains("url") || p.contains("portal") || p.contains("http://") || p.contains("https://") || p.contains("www.");
        if (wantsIncognito || (wantsLinkOpen && (p.contains("open") || p.contains("khol") || p.contains("tab")))) {
            String directUrl = extractUrlFromText(cmd);
            if (directUrl.isEmpty()) {
                directUrl = extractUrlFromText(reader.readVisibleChat());
            }
            if (!directUrl.isEmpty()) {
                final String finalUrl = directUrl;
                final boolean incognito = wantsIncognito;
                hideKeyboardAndUnfocus();
                closePanel();
                Toast.makeText(this, incognito ? "Opening link in Chrome Incognito…" : "Opening link…", Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    try { Thread.sleep(160); } catch (InterruptedException ignored) {}
                    boolean ok = incognito ? reader.openUrlInChromeIncognito(finalUrl) : reader.openUrlInBrowser(finalUrl);
                    if (!ok) {
                        ui.post(() -> Toast.makeText(this, "Couldn't open link in Incognito", Toast.LENGTH_SHORT).show());
                    }
                }).start();
                return true;
            } else if (wantsIncognito) {
                hideKeyboardAndUnfocus();
                closePanel();
                Toast.makeText(this, "No link found on this screen to open in Incognito", Toast.LENGTH_SHORT).show();
                return true;
            }
        }

        // 1. Stop auto-scroll
        if (p.equals("stop") || p.contains("stop scroll") || p.contains("stop auto") || p.contains("ruk ja") || p.contains("band kar")) {
            stopAutoScroll(true);
            closePanel();
            return true;
        }

        // 2. Endless / Auto Scroll
        if (p.contains("endless") || p.contains("auto scroll") || p.contains("autoscroll")
            || p.contains("keep scroll") || p.contains("continuous scroll")
            || p.contains("scroll karte raho") || p.contains("chalate raho")) {
            int sec = 6;
            Matcher m = Pattern.compile("(\\d+)\\s*(s|sec|second)").matcher(p);
            if (m.find()) {
                try { sec = Integer.parseInt(m.group(1)); } catch (Exception ignored) {}
            }
            hideKeyboardAndUnfocus();
            startAutoScroll(sec);
            return true;
        }

        // 3. Open Phone Dialer / Call Number ("es number ko open kar call app mai", "call 9876543210", "dial this number")
        if (p.contains("call app") || p.contains("dialer") || p.contains("dial ") || p.startsWith("call ")
            || ((p.contains("number") || p.contains("no.")) && (p.contains("call") || p.contains("dial") || p.contains("open")))) {
            Matcher numM = Pattern.compile("(?:\\+?\\d[\\d\\s\\-()]{7,16}\\d)").matcher(cmd);
            final String extractedNum = numM.find() ? numM.group() : "";
            hideKeyboardAndUnfocus();
            closePanel();
            new Thread(() -> {
                try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                boolean ok = reader.openDialer(extractedNum);
                ui.post(() -> Toast.makeText(this, ok ? "Opened Dialer ✓" : "Couldn't open Dialer", Toast.LENGTH_SHORT).show());
            }).start();
            return true;
        }

        // 4. Add to Cart / Bag ("e item ko add to card add kar", "add to cart", "bag me add karo")
        if (p.contains("add to cart") || p.contains("add to card") || p.contains("add to bag")
            || p.contains("cart me add") || p.contains("cart mai add") || p.contains("bag me add") || p.contains("bag mai add")) {
            hideKeyboardAndUnfocus();
            closePanel();
            Toast.makeText(this, "Adding to cart…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try { Thread.sleep(160); } catch (InterruptedException ignored) {}
                boolean ok = reader.addToCartOnScreen();
                ui.post(() -> Toast.makeText(this, ok ? "Added to cart ✓" : "Add to Cart button not found", Toast.LENGTH_SHORT).show());
            }).start();
            return true;
        }

        // 4b. Instant In-App Search on currently open app ("search bts", "bts search karo", "find shoes")
        boolean isWebOrYtSearch = p.contains("yt") || p.contains("youtube") || p.contains("google") || p.contains("chrome") || p.contains("internet") || p.contains("web") || p.contains("competitor") || p.contains("research") || p.contains("idea");
        if (!isWebOrYtSearch && (p.startsWith("search ") || p.endsWith(" search") || p.endsWith(" search kar") || p.endsWith(" search karo") || p.endsWith(" search kardo") || p.endsWith(" dhundho") || p.endsWith(" dhund"))) {
            String query = cmd
                .replaceAll("(?i)^(?:please\\s+|plz\\s+)?(?:search|find|dhundho|dhund)\\s+", "")
                .replaceAll("(?i)\\s+(?:search|kar|karo|kardo|dhundho|dhund|please|plz|here|yaha|yahan)$", "")
                .replaceAll("(?i)\\b(?:search\\s+karo|search\\s+kar|search\\s+kardo)\\b", "")
                .replaceAll("\\s+", " ").trim();
            if (!query.isEmpty() && query.length() <= 80) {
                final String finalQ = query;
                hideKeyboardAndUnfocus();
                closePanel();
                Toast.makeText(this, "Searching: " + finalQ, Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    try { Thread.sleep(160); } catch (InterruptedException ignored) {}
                    boolean ok = reader.searchInCurrentApp(finalQ);
                    if (ok) {
                        ui.post(() -> showCompletedTaskToastOrCard("Searched \"" + finalQ + "\" on screen ✓"));
                    } else {
                        // Seamless AI Vision + Interactive Elements fallback instead of dead-end error!
                        ui.post(() -> triggerAssistantCommandInternal(cmd, false, 1, ""));
                    }
                }).start();
                return true;
            }
        }

        // 5. YouTube Search ("yt pe Arijit Singh search kar", "search X on youtube")
        if ((p.contains("yt") || p.contains("youtube")) && (p.contains("search") || p.contains("dhund") || p.contains("dhoond"))) {
            String query = cmd
                .replaceAll("(?i)\\b(yt|youtube|pe|par|me|mai|mein|on|in|search|kar|karo|kardo|please|plz|dhund|dhoond|video|videos|song|songs)\\b", " ")
                .replaceAll("\\s+", " ").trim();
            if (!query.isEmpty()) {
                final String finalQ = query;
                hideKeyboardAndUnfocus();
                closePanel();
                Toast.makeText(this, "Searching YouTube: " + finalQ, Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                    reader.searchYouTube(finalQ, false);
                }).start();
                return true;
            }
        }

        // 6. Play Song / Video on YouTube (ONLY for music/video — NEVER hijack games like Chess, Ludo, 2048, or on-screen play!)
        String curPkgLow = RiffAccessibilityService.lastPackage == null ? "" : RiffAccessibilityService.lastPackage.toLowerCase(Locale.ROOT);
        boolean isGameContext = p.contains("chess") || p.contains("game") || p.contains("ludo") || p.contains("puzzle")
            || p.contains("2048") || p.contains("sudoku") || p.contains("wordle") || p.contains("candy")
            || p.contains("for me") || p.contains("move") || p.contains("win") || p.contains("this")
            || curPkgLow.contains("chess") || curPkgLow.contains("lichess") || curPkgLow.contains("game");
        boolean wantsMediaPlay = p.equals("play song") || p.contains("play song") || p.contains("play music")
            || p.contains("gaana chalao") || p.contains("song chalao")
            || ((p.contains("yt") || p.contains("youtube")) && (p.contains("play") || p.contains("chalao")))
            || (p.startsWith("play ") && (p.contains("song") || p.contains("music") || p.contains("video") || p.contains("gaana") || p.contains("lofi") || p.contains("podcast") || p.contains("on youtube") || p.contains("on yt")));
        if (!isGameContext && wantsMediaPlay) {
            String query = cmd.replaceAll("(?i)^(?:please\\s+)?play\\s*", "")
                .replaceAll("(?i)\\b(on|in|pe|par|youtube|yt|gaana|song|chalao|chala|do|karo|kar)\\b", " ")
                .replaceAll("\\s+", " ").trim();
            if (query.isEmpty() || query.equalsIgnoreCase("a") || query.equalsIgnoreCase("music") || query.equalsIgnoreCase("video")) {
                query = "trending hit songs";
            }
            final String finalQuery = query;
            hideKeyboardAndUnfocus();
            closePanel();
            Toast.makeText(this, "Playing \"" + finalQuery + "\" on YouTube…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                reader.playOnYouTube(finalQuery);
            }).start();
            return true;
        }

        // 7. Explicit Comment on Reel/Video (when user provides exact text, NOT "best comment karo" which uses AI!)
        boolean wantsAiBestComment = p.contains("best comment") || p.contains("good comment") || p.contains("accha comment") || p.contains("acha comment") || p.contains("suggest comment") || p.contains("caption") || p.contains("read ") || p.contains("what ") || p.contains("kya ") || p.contains("summar") || p.contains("analy");
        if ((p.startsWith("comment ") || p.endsWith(" comment karo") || p.endsWith(" comment kar")) && !wantsAiBestComment) {
            String commentText = cmd
                .replaceAll("(?i)\\b(es|is|iss|this|ye|yeh|reel|video|post|short|shorts|pe|par|per|me|mai|mein|on|in|yai|ye|yeh|comment|kar|karo|kardo|likh|likho|post|do|please|plz)\\b", " ")
                .replaceAll("\\s+", " ").trim();
            if ((commentText.startsWith("\"") && commentText.endsWith("\"")) || (commentText.startsWith("'") && commentText.endsWith("'"))) {
                commentText = commentText.substring(1, commentText.length() - 1).trim();
            }
            if (!commentText.isEmpty() && commentText.length() >= 2) {
                final String finalComment = commentText;
                hideKeyboardAndUnfocus();
                closePanel();
                Toast.makeText(this, "Drafting comment: " + finalComment, Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    try { Thread.sleep(160); } catch (InterruptedException ignored) {}
                    boolean ok = reader.commentOnCurrentMedia(finalComment);
                    ui.post(() -> Toast.makeText(this, ok ? "Comment drafted — tap Post to send ✓" : "Couldn't find comment box", Toast.LENGTH_SHORT).show());
                }).start();
                return true;
            }
        }

        // 8. Like Reel / Video / Post
        if (p.equals("like") || p.equals("like this") || p.contains("like reel") || p.contains("like video")
            || p.contains("like post") || p.contains("like this") || p.contains("like karo") || p.contains("like kar") || p.contains("heart this")) {
            hideKeyboardAndUnfocus();
            closePanel();
            new Thread(() -> {
                try { Thread.sleep(160); } catch (InterruptedException ignored) {}
                boolean ok = reader.likeCurrentMedia();
                ui.post(() -> Toast.makeText(this, ok ? "Liked ✓" : "Couldn't find Like button", Toast.LENGTH_SHORT).show());
            }).start();
            return true;
        }

        // 9. Explicit DM / Type / Send text directly into active chat or DM
        Matcher typeMatcher = Pattern.compile("^(?:please\\s+)?(type|write|send|dm)\\s+(.+)$", Pattern.CASE_INSENSITIVE).matcher(cmd);
        if (typeMatcher.matches()) {
            String verb = typeMatcher.group(1).toLowerCase(Locale.ROOT);
            String payload = typeMatcher.group(2).trim();
            payload = payload.replaceAll("(?i)\\s+(?:on|in|pe|par)\\s+(?:this\\s+)?(?:whatsapp|instagram|insta|telegram|chat|message|box|screen|dm).*$", "").trim();
            payload = payload.replaceAll("(?i)\\s+(?:here|kar|karo|kardo|send)$", "").trim();
            if ((payload.startsWith("\"") && payload.endsWith("\"")) || (payload.startsWith("'") && payload.endsWith("'"))) {
                payload = payload.substring(1, payload.length() - 1).trim();
            }
            boolean isCreativeWrite = verb.equals("write") && (payload.toLowerCase(Locale.ROOT).startsWith("a ") || payload.toLowerCase(Locale.ROOT).startsWith("an ") || payload.toLowerCase(Locale.ROOT).contains("email") || payload.toLowerCase(Locale.ROOT).contains("caption") || payload.toLowerCase(Locale.ROOT).contains("bio") || payload.toLowerCase(Locale.ROOT).contains("essay") || payload.toLowerCase(Locale.ROOT).contains("comment"));
            if (!isCreativeWrite && !payload.isEmpty() && !payload.equalsIgnoreCase("kar") && !payload.equalsIgnoreCase("karo")) {
                final String finalMsg = payload;
                final boolean doSend = verb.equals("send") || verb.equals("dm");
                hideKeyboardAndUnfocus();
                closePanel();
                new Thread(() -> {
                    try { Thread.sleep(180); } catch (InterruptedException ignored) {}
                    boolean ok = verb.equals("dm") ? reader.sendDmOnScreen(finalMsg) : reader.typeText(finalMsg, doSend);
                    ui.post(() -> Toast.makeText(this, ok ? (doSend ? "Sent: " + finalMsg : "Typed: " + finalMsg) : "Open a chat box first", Toast.LENGTH_SHORT).show());
                }).start();
                return true;
            }
        }

        // 10. Open App (English + Hinglish: "open whatsapp", "spotify ko mare phone mai open kar", "camera khol")
        boolean asksOpenApp = p.startsWith("open ") || p.endsWith(" open kar") || p.endsWith(" open karo")
            || p.endsWith(" khol") || p.endsWith(" kholo") || p.endsWith(" chalu kar")
            || (p.contains("open") && (p.contains("app") || p.contains("phone")));
        boolean notGenericOpen = !p.contains("comment") && !p.contains("profile") && !p.contains("number") && !p.contains("summary") && !p.contains("analy") && !p.contains("incognito") && !p.contains("link") && !p.contains("tab") && !p.contains("dm") && !p.contains("screen");
        if (asksOpenApp && notGenericOpen) {
            final String target = cmd
                .replaceAll("(?i)\\b(mere|mare|mera|my|phone|mobile|device|mai|mein|me|se|pe|ko|app|application|open|khol|kholo|kar|karo|kardo|chalu|launch|start|please|plz|es|esa|ye|yeh|the|in|on)\\b", " ")
                .replaceAll("\\s+", " ").trim();
            if (!target.isEmpty() && target.split("\\s+").length <= 3) {
                hideKeyboardAndUnfocus();
                closePanel();
                new Thread(() -> {
                    boolean ok = reader.openAppByName(target);
                    ui.post(() -> Toast.makeText(this, ok ? "Opening " + target + "…" : "App not found: " + target, Toast.LENGTH_SHORT).show());
                }).start();
                return true;
            }
        }
        if (p.contains("open comment") || p.equals("comments")) {
            hideKeyboardAndUnfocus();
            closePanel();
            new Thread(() -> {
                try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                boolean ok = reader.clickNodeByQuery("comment");
                ui.post(() -> Toast.makeText(this, ok ? "Opened comments ✓" : "Comments button not found", Toast.LENGTH_SHORT).show());
            }).start();
            return true;
        }

        // Media playback controls (Spotify / YouTube Music / active player)
        if ((p.contains("stop") || p.contains("pause") || p.contains("band")) && (p.contains("song") || p.contains("music") || p.contains("gaana") || p.contains("spotify"))) {
            final boolean isStop = p.contains("stop") || p.contains("band");
            setStatus(isStop ? "Stopping music…" : "Pausing music…");
            new Thread(() -> {
                reader.dispatchMediaKey(isStop ? android.view.KeyEvent.KEYCODE_MEDIA_PAUSE : android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                ui.post(() -> {
                    Toast.makeText(this, isStop ? "Music paused" : "Toggled playback", Toast.LENGTH_SHORT).show();
                    closePanel();
                });
            }).start();
            return true;
        }
        if ((p.contains("next") || p.contains("agla")) && (p.contains("song") || p.contains("track") || p.contains("gaana"))) {
            new Thread(() -> {
                reader.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
                ui.post(() -> { Toast.makeText(this, "Next track", Toast.LENGTH_SHORT).show(); closePanel(); });
            }).start();
            return true;
        }
        if ((p.contains("previous") || p.contains("pichla") || p.contains("prev")) && (p.contains("song") || p.contains("track") || p.contains("gaana"))) {
            new Thread(() -> {
                reader.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                ui.post(() -> { Toast.makeText(this, "Previous track", Toast.LENGTH_SHORT).show(); closePanel(); });
            }).start();
            return true;
        }
        // 11. Pure Scroll / Swipe (English + Hinglish voice commands)
        boolean asksScroll = p.contains("scroll") || p.contains("swipe") || p.equals("next") || p.equals("agla") || p.equals("niche") || p.equals("neeche") || p.equals("upar") || p.contains("next reel") || p.contains("next video") || p.contains("previous reel") || p.contains("prev reel");
        boolean asksAnalysis = p.contains("analy") || p.contains("summar") || p.contains("delete") || p.contains("clean") || p.contains("review") || p.contains("explain") || p.contains("tell") || p.contains("bata") || p.contains("konsi") || p.contains("which") || p.contains("best") || p.contains("caption");
        if (asksScroll && !asksAnalysis) {
            hideKeyboardAndUnfocus();
            boolean swipeLeft = p.contains("swipe left") || p.contains("scroll left");
            boolean swipeRight = p.contains("swipe right") || p.contains("scroll right");
            boolean scrollUp = p.contains("scroll up") || p.contains("upar") || p.contains("previous") || p.contains("prev ") || p.contains("back up");
            setStatus("Scrolling…");
            new Thread(() -> {
                setOverlayVisibleSync(false);
                try { Thread.sleep(130); } catch (InterruptedException ignored) {}
                boolean ok = swipeLeft ? reader.performHorizontalSwipe(true)
                    : swipeRight ? reader.performHorizontalSwipe(false)
                    : reader.performVerticalSwipe(!scrollUp);
                try { Thread.sleep(220); } catch (InterruptedException ignored) {}
                setOverlayVisibleSync(true);
                ui.post(() -> {
                    if (panel != null) setStatus(ok ? "Done ✓" : "Could not scroll this screen.");
                });
            }).start();
            return true;
        }

        // 12. Quick Navigation & UI Buttons (back, home, follow, subscribe, share)
        if (p.equals("back") || p.equals("go back") || p.equals("piche ja")) {
            closePanel();
            reader.performBack();
            return true;
        }
        if (p.equals("home") || p.equals("go home")) {
            closePanel();
            reader.performHome();
            return true;
        }
        if (p.equals("follow") || p.equals("subscribe") || p.equals("share")) {
            final String q = p;
            closePanel();
            new Thread(() -> {
                try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                boolean ok = reader.clickNodeByQuery(q);
                ui.post(() -> Toast.makeText(this, ok ? "Tapped " + q + " ✓" : "Button not found: " + q, Toast.LENGTH_SHORT).show());
            }).start();
            return true;
        }

        return false;
    }

    private boolean isAssistantActionCommand(String cmd) {
        String p = cmd.toLowerCase(Locale.ROOT);
        return p.contains("scroll") || p.contains("swipe") || p.contains("delete") || p.contains("clean")
            || p.contains("scan") || p.contains("analy") || p.contains("summar") || p.contains("profile")
            || p.contains("gallery") || p.contains("photo") || p.contains("reel") || p.contains("like")
            || p.contains("play ") || p.startsWith("open ") || p.startsWith("type ") || p.startsWith("send ");
    }

    private boolean shouldDeepScroll(String prompt, String pkg) {
        String p = (prompt == null ? "" : prompt).toLowerCase(Locale.ROOT);
        String pk = (pkg == null ? "" : pkg).toLowerCase(Locale.ROOT);
        return p.contains("delete") || p.contains("clean") || p.contains("konsi") || p.contains("kaunsi")
            || p.contains("hata") || p.contains("saaf") || p.contains("niche") || p.contains("pura") || p.contains("poora")
            || p.contains("duplicate") || p.contains("gallery") || p.contains("photo")
            || p.contains("image") || p.contains("profile") || p.contains("dating")
            || p.contains("scan") || p.contains("review") || p.contains("audit")
            || pk.contains("gallery") || pk.contains("photos") || pk.contains("tinder")
            || pk.contains("bumble") || pk.contains("hinge");
    }

    private void handlePromptSend(String rawCmd) {
        String cmd = rawCmd == null ? "" : rawCmd.trim();
        if (cmd.isEmpty()) {
            Toast.makeText(this, "Type a question or command first", Toast.LENGTH_SHORT).show();
            return;
        }
        // Instant 0-credit local execution for device control commands!
        if (tryExecuteLocalCommand(cmd)) {
            return;
        }
        // If user is in Reply mode and types a reply instruction (e.g. "give reply", "make it funny"), stay in Reply mode!
        if ("reply".equals(activeMode) && !isAssistantActionCommand(cmd)) {
            hideKeyboardAndUnfocus();
            triggerReplyGeneration(lastCapturedChat, cmd);
            return;
        }
        triggerAssistantCommand(cmd);
    }

    private void triggerReplyGeneration(String chat, String customInstruction) {
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showSignInCard("Sign in with Google inside Riffli to use Reply & Assistant.");
            return;
        }
        if (cachedCredits == 0) {
            showTopUpCard("You're out of credits. Top up a pack to keep using Reply & Assistant.", 1);
            return;
        }
        final int seq = ++requestSeq;
        taskInProgress = true;
        clearResultsCompact();
        final String selectedTone = tone;
        final String selectedPackage = RiffAccessibilityService.lastPackage.isEmpty() ? capturedPackage : RiffAccessibilityService.lastPackage;
        final String initialChat = chat == null ? "" : chat;
        setStatus(customInstruction.isEmpty() ? "Reading conversation…" : "\"" + (customInstruction.length() > 36 ? customInstruction.substring(0, 36) + "…" : customInstruction) + "\"");
        showLoading(true, "Crafting 3 replies…");

        new Thread(() -> {
            RiffAccessibilityService reader = RiffAccessibilityService.instance;
            String current = reader == null ? "" : reader.readVisibleChat();
            String finalChat = !current.isEmpty() ? current : initialChat;
            lastCapturedChat = finalChat;
            List<String> imgs = null;
            if (finalChat.trim().length() < 25 && reader != null) {
                setOverlayVisibleSync(false);
                try { Thread.sleep(120); } catch (InterruptedException ignored) {}
                String shot = reader.captureScreenshotDataUrl();
                setOverlayVisibleSync(true);
                if (shot != null) {
                    imgs = new ArrayList<>();
                    imgs.add(shot);
                }
            }
            fetchFromApi("reply", finalChat, imgs, "", selectedTone, selectedPackage, "Reply to a message", customInstruction, seq);
        }).start();
    }

    private void triggerAssistantCommand(String command) {
        triggerAssistantCommandInternal(command, false, 1, "");
    }

    private void triggerAssistantCommandInternal(String command, boolean voiceMode, int stepNum, String prevSteps) {
        final String cmd = command == null ? "" : command.trim();
        if (cmd.isEmpty()) return;
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showSignInCard("Sign in with Google inside Riffli to use Reply & Assistant.");
            return;
        }
        if (cachedCredits == 0 && stepNum == 1) {
            ui.post(() -> showTopUpCard("You're out of credits. Top up a pack to keep using Reply & Assistant.", 1));
            return;
        }
        activeVoiceRun = voiceMode;
        activeVoiceGoal = cmd;
        activeLoopStep = stepNum;
        activeLoopHistory = prevSteps == null ? "" : prevSteps;
        if (!"assistant".equals(activeMode)) {
            activeMode = "assistant";
            applyBubbleTheme(true);
            if (panel != null) {
                styleModeTabs();
                if (toneBar != null) toneBar.setVisibility(View.GONE);
                if (quickBar != null) quickBar.setVisibility(View.VISIBLE);
            }
        }
        if (panel != null) {
            hideKeyboardAndUnfocus();
            clearResultsCompact();
        }
        final int seq = (stepNum == 1) ? ++requestSeq : requestSeq;
        taskInProgress = true;
        final String selectedPackage = RiffAccessibilityService.lastPackage.isEmpty() ? capturedPackage : RiffAccessibilityService.lastPackage;
        final boolean doScroll = (stepNum == 1) && shouldDeepScroll(cmd, selectedPackage);
        if (panel != null) {
            setStatus("\"" + (cmd.length() > 38 ? cmd.substring(0, 38) + "…" : cmd) + "\"");
            showLoading(true, doScroll ? "Scanning & scrolling screen…" : "Reading screen & planning…");
        }

        final String lowerCmd = cmd.toLowerCase(Locale.ROOT);
        final boolean asksOwnProfile = (lowerCmd.contains("meri profile") || lowerCmd.contains("my profile") || lowerCmd.contains("apni profile") || lowerCmd.contains("profile analy") || lowerCmd.contains("profile review"));
        final boolean asksYtSummary = (lowerCmd.contains("summary") || lowerCmd.contains("summar") || lowerCmd.contains("samjha")) && (lowerCmd.contains("yt") || lowerCmd.contains("youtube") || lowerCmd.contains("video") || selectedPackage.toLowerCase(Locale.ROOT).contains("youtube"));
        final boolean asksBestComment = lowerCmd.contains("comment") && (lowerCmd.contains("best") || lowerCmd.contains("good") || lowerCmd.contains("accha") || lowerCmd.contains("acha") || lowerCmd.contains("karo") || lowerCmd.contains("kar"));
        final boolean asksDmSend = (lowerCmd.contains("dm") || lowerCmd.contains("message")) && (lowerCmd.contains("send") || lowerCmd.contains("kar") || lowerCmd.contains("bhej"));
        final boolean asksGallerySelect = (lowerCmd.contains("delete") || lowerCmd.contains("select")) && (lowerCmd.contains("gallery") || lowerCmd.contains("photo") || lowerCmd.contains("image") || selectedPackage.toLowerCase(Locale.ROOT).contains("gallery") || selectedPackage.toLowerCase(Locale.ROOT).contains("photos"));

        new Thread(() -> {
            setOverlayVisibleSync(false);
            try { Thread.sleep(140); } catch (InterruptedException ignored) {}
            RiffAccessibilityService reader = RiffAccessibilityService.instance;
            if (reader != null) {
                if (asksOwnProfile) {
                    reader.navigateToOwnProfileIfNeeded();
                } else if (asksYtSummary) {
                    reader.expandYouTubeDescriptionIfVisible();
                }
            }
            if (reader != null) {
                String quickTxt = reader.readVisibleChat();
                String blockedKind = reader.checkRestrictedScreen(quickTxt, selectedPackage);
                if (blockedKind != null) {
                    setOverlayVisibleSync(true);
                    taskInProgress = false;
                    activeVoiceRun = false;
                    ui.post(() -> {
                        if (panel != null) {
                            showLoading(false, null);
                            setStatus("Paused on 18+ or sensitive screen.");
                        }
                        Toast.makeText(RiffBubbleService.this, "Riff Assistant stays paused on 18+ or sensitive screens.", Toast.LENGTH_SHORT).show();
                    });
                    return;
                }
            }
            RiffAccessibilityService.ScreenScanResult scan = reader != null
                ? reader.deepScanScreen(doScroll, doScroll ? 4 : 1)
                : new RiffAccessibilityService.ScreenScanResult("", new ArrayList<>(), "");
            if (reader != null && reader.checkRestrictedScreen(scan.text, selectedPackage) != null) {
                setOverlayVisibleSync(true);
                taskInProgress = false;
                activeVoiceRun = false;
                ui.post(() -> {
                    if (panel != null) {
                        showLoading(false, null);
                        setStatus("Paused on 18+ or sensitive screen.");
                    }
                    Toast.makeText(RiffBubbleService.this, "Riff Assistant stays paused on 18+ or sensitive screens.", Toast.LENGTH_SHORT).show();
                });
                return;
            }
            setOverlayVisibleSync(true);
            ui.post(() -> {
                if (seq == requestSeq && panel != null) {
                    showLoading(true, "Thinking…");
                }
            });
            String enrichedCmd = cmd;
            if (asksBestComment) {
                enrichedCmd = cmd + " [AGENT_HINT: Write the single best natural engaging comment for this reel/video matching its language AND include action {type:'comment', text:'<your exact comment>'} so Riff drafts it into the comment box for the user to review and tap Post (NEVER auto-send).]";
            } else if (asksDmSend) {
                enrichedCmd = cmd + " [AGENT_HINT: Write a natural short DM message for this person/screen AND include action {type:'send_dm', text:'<your exact dm>'} so Riff drafts it into the chat box for the user to review and tap Send (NEVER auto-send).]";
            } else if (asksGallerySelect) {
                enrichedCmd = cmd + " [AGENT_HINT: Inspect all frames and interactive [photo] @(x,y) coordinates. Explain clearly which blurry/duplicate/clutter photos to delete AND include actions: first {type:'long_press', x:..., y:...} then {type:'tap', x:..., y:...} on the recommended photo coordinates to select them (do NOT click Delete!).]";
            }
            String installedList = reader != null ? reader.getInstalledAppsSummary() : "";
            String fullScanText = (installedList != null && !installedList.isEmpty())
                ? (scan.text + "\n\nINSTALLED_APPS: " + installedList)
                : scan.text;
            fetchFromApi("assistant", fullScanText, scan.images, scan.interactiveElements, "Auto", selectedPackage, cmd, enrichedCmd, seq);
        }).start();
    }

    private void setOverlayVisibleSync(boolean show) {
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        ui.post(() -> {
            if (panel != null) panel.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
            latch.countDown();
        });
        try { latch.await(300, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) {}
    }

    private void setPanelFocusable(boolean focusable) {
        if (panel == null || panelLp == null || wm == null) return;
        int nextFlags = focusable
            ? (WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
            : (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH);
        panelLp.softInputMode = focusable
            ? (WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
            : WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN;
        if (focusable) {
            // Keep floating bubble panel cleanly above the Android soft keyboard while typing
            panelLp.y = Math.min(panelLp.y, dp(52));
        } else {
            computePanelPosition(panelLp.width);
        }
        panelLp.flags = nextFlags;
        try { wm.updateViewLayout(panel, panelLp); } catch (Exception ignored) {}
    }

    private void hideKeyboardAndUnfocus() {
        if (customInput != null) {
            customInput.clearFocus();
            try {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(customInput.getWindowToken(), 0);
            } catch (Exception ignored) {}
        }
        setPanelFocusable(false);
    }

    private String[][] quickActionsForPackage(String pkg) {
        String p = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        if (p.contains("gallery") || p.contains("photos") || p.contains("files")) {
            return new String[][] {
                {"🧹 What to delete?", "Look at these photos and tell me which duplicates, screenshots, or blurry photos I should delete (give exact row/column)"},
                {"✨ Best photo", "Which photo here looks the sharpest and best to keep or post?"},
                {"🔍 Scan & organize", "Scan these photos and suggest how to clean up and organize them"}
            };
        }
        if (p.contains("tinder") || p.contains("bumble") || p.contains("hinge")) {
            return new String[][] {
                {"🔥 Roast & fix profile", "Analyze this dating profile thoroughly: tell me which photos to keep/cut, and rewrite the bio/prompts to get more matches"},
                {"💬 Opening line", "Give me 1 standout, natural opening message based on this dating profile"},
                {"⭐ Rate 1–10", "Rate this dating profile honestly out of 10 with the top 3 improvements"}
            };
        }
        if (p.contains("youtube")) {
            return new String[][] {
                {"📝 Short summary", "Summarize this YouTube video/screen in 3–4 crisp bullet points"},
                {"💡 Comment idea", "Suggest 1 smart, natural comment for this video"},
                {"🔍 Key takeaways", "List the main actionable takeaways from this screen"}
            };
        }
        if (p.contains("instagram") || p.contains("musically")) {
            return new String[][] {
                {"📝 Summarize", "Briefly explain what this post/reel is about and the key takeaway"},
                {"💡 Caption / Comment", "Suggest a sharp, natural comment or caption for this"},
                {"🔥 Profile audit", "Analyze this profile/feed and suggest top improvements"}
            };
        }
        if (p.contains("gm") || p.contains("mail") || p.contains("outlook")) {
            return new String[][] {
                {"✉️ Write email", "Write a clear, polished, ready-to-send email reply for what's on screen"},
                {"📝 Summarize", "Summarize this email thread and list action items"},
                {"✨ Polish tone", "Rewrite this email so it sounds confident, polite, and concise"}
            };
        }
        return new String[][] {
            {"📝 Short summary", "Summarize what's on this screen clearly in short bullet points"},
            {"🔍 Analyze screen", "Analyze this screen and tell me the smartest next step"},
            {"✉️ Draft message", "Write a clean, ready-to-send email or message based on this screen"}
        };
    }

    // ==================== FLOATING PANEL UI ====================

    private void openPanel() {
        if (panel != null) closePanel();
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
        panelMascot.setImageResource("assistant".equals(activeMode) ? R.drawable.riff_devil_bubble : R.drawable.riff_thinking);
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
        String[] tones = {"Auto", "Natural", "Funny", "Confident", "Polite", "Flirty", "Professional"};
        List<TextView> toneViews = new ArrayList<>();
        for (String t : tones) {
            TextView b = pill(t, t.equals(tone));
            b.setTextSize(12);
            b.setPadding(dp(11), dp(5), dp(11), dp(5));
            toneViews.add(b);
            b.setOnClickListener(v -> {
                tone = t;
                for (TextView tv : toneViews) styleTonePill(tv, tv.getText().toString().equals(tone));
                triggerReplyGeneration(lastCapturedChat, "");
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(6);
            toneRow.addView(b, lp);
        }
        toneBar.addView(toneRow);
        LinearLayout.LayoutParams tbl = new LinearLayout.LayoutParams(-1, -2);
        tbl.topMargin = dp(7);
        toneBar.setVisibility("reply".equals(activeMode) ? View.VISIBLE : View.GONE);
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
            b.setOnClickListener(v -> handlePromptSend(promptToRun));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(6);
            quickRow.addView(b, lp);
        }
        quickBar.addView(quickRow);
        LinearLayout.LayoutParams qbl = new LinearLayout.LayoutParams(-1, -2);
        qbl.topMargin = dp(7);
        quickBar.setVisibility("assistant".equals(activeMode) ? View.VISIBLE : View.GONE);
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
        status.setMaxLines(2);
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
        customInput.setHint("Ask or command Riff…");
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
        customInput.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) setPanelFocusable(true);
            return false;
        });
        customInput.setOnEditorActionListener((v, actionId, event) -> {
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
        sendBtn.setOnClickListener(v -> {
            String cmd = customInput == null ? "" : customInput.getText().toString().trim();
            if (!cmd.isEmpty()) {
                customInput.setText("");
                handlePromptSend(cmd);
            } else {
                Toast.makeText(this, "Type a question or command first", Toast.LENGTH_SHORT).show();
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
        panelLp = new WindowManager.LayoutParams(
            panelW, -2, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        );
        panelLp.gravity = Gravity.TOP | Gravity.START;
        computePanelPosition(panelW);
        panel.setAlpha(0f);
        panel.setScaleY(0.92f);
        try { wm.addView(panel, panelLp); attachedPanels.add(panel); } catch (Exception ignored) { panel = null; panelLp = null; return; }
        panel.animate().alpha(1f).scaleY(1f).setDuration(110).start();
    }

    private void styleTonePill(TextView b, boolean primary) {
        b.setTextColor(Color.parseColor(primary ? "#3A2410" : "#24212B"));
        GradientDrawable g = primary
            ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#FFF0B8"), Color.parseColor("#FFC184")})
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
        try { wm.updateViewLayout(panel, panelLp); } catch (Exception ignored) {}
    }

    private void showLoading(boolean show, String label) {
        ui.post(() -> {
            if (loadingRow == null) return;
            if (show) {
                TextView lt = loadingRow.findViewWithTag("loadText");
                if (lt != null && label != null) lt.setText("  " + label);
                loadingRow.setVisibility(View.VISIBLE);
                if (pulseAnim != null) pulseAnim.cancel();
                pulseAnim = android.animation.ObjectAnimator.ofFloat(loadingRow, "alpha", 0.55f, 1f);
                pulseAnim.setDuration(550);
                pulseAnim.setRepeatCount(-1);
                pulseAnim.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                pulseAnim.start();
            } else {
                if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
                loadingRow.setVisibility(View.GONE);
            }
            refreshPanelLayout();
        });
    }

    private void setStatus(String s) { ui.post(() -> { if (status != null) status.setText(s); }); }

    private void closePanel() {
        requestSeq++;
        taskInProgress = false;
        if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
        if (wm != null && !attachedPanels.isEmpty()) {
            for (View pView : new ArrayList<>(attachedPanels)) {
                try { wm.removeViewImmediate(pView); } catch (Exception e) {
                    try { wm.removeView(pView); } catch (Exception ignored) {}
                }
            }
            attachedPanels.clear();
        }
        if (panel != null) {
            try { wm.removeViewImmediate(panel); } catch (Exception ignored) {}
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
        if (running && bubble != null && bubble.getVisibility() == View.VISIBLE && !autoScrolling) {
            startContinuousVoiceLoop();
        }
    }

    // ==================== API CALL & AI ACTION EXECUTOR ====================

    private boolean refreshAccessTokenSync() {
        if (refreshToken == null || refreshToken.isEmpty() || supabaseUrl == null || supabaseUrl.isEmpty() || supabaseKey == null || supabaseKey.isEmpty()) {
            return false;
        }
        HttpURLConnection rc = null;
        try {
            String url = supabaseUrl.replaceAll("/+$", "") + "/auth/v1/token?grant_type=refresh_token";
            rc = (HttpURLConnection) new URL(url).openConnection();
            rc.setConnectTimeout(10000);
            rc.setReadTimeout(15000);
            rc.setRequestMethod("POST");
            rc.setDoOutput(true);
            rc.setRequestProperty("Content-Type", "application/json");
            rc.setRequestProperty("apikey", supabaseKey);
            JSONObject payload = new JSONObject().put("refresh_token", refreshToken);
            try (OutputStream out = rc.getOutputStream()) { out.write(payload.toString().getBytes("UTF-8")); }
            if (rc.getResponseCode() < 200 || rc.getResponseCode() >= 300) return false;
            String resp;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(rc.getInputStream(), "UTF-8"))) {
                resp = br.lines().reduce("", (x, y) -> x + y);
            }
            JSONObject obj = new JSONObject(resp);
            String newAccess = obj.optString("access_token", "");
            String newRefresh = obj.optString("refresh_token", "");
            if (newAccess.isEmpty()) return false;
            accessToken = newAccess;
            if (!newRefresh.isEmpty()) refreshToken = newRefresh;
            getSharedPreferences("riff", MODE_PRIVATE).edit()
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

    private void fetchFromApi(String mode, String text, List<String> images, String interactiveElements, String selectedTone, String selectedPackage, String selectedGoal, String custom, int seq) {
        fetchFromApiInternal(mode, text, images, interactiveElements, selectedTone, selectedPackage, selectedGoal, custom, seq, false);
    }

    private void fetchFromApiInternal(String mode, String text, List<String> images, String interactiveElements, String selectedTone, String selectedPackage, String selectedGoal, String custom, int seq, boolean retriedAuth) {
        String base = (apiBase != null && apiBase.startsWith("https://")) ? apiBase : DEFAULT_API_BASE;
        HttpURLConnection c = null;
        try {
            JSONObject body = new JSONObject()
                .put("mode", mode)
                .put("text", text == null ? "" : text)
                .put("tone", selectedTone)
                .put("language", language)
                .put("platform", selectedPackage == null ? "" : selectedPackage)
                .put("goal", selectedGoal)
                .put("custom", custom == null ? "" : custom)
                .put("autoMemory", autoMemory)
                .put("reference", userId + ":" + java.util.UUID.randomUUID().toString());
            if ("assistant".equals(mode)) {
                body.put("stepNumber", activeLoopStep);
                body.put("isContinuation", activeLoopStep > 1);
                if (activeLoopHistory != null && !activeLoopHistory.isEmpty()) {
                    body.put("previousSteps", activeLoopHistory);
                }
            }
            if (interactiveElements != null && !interactiveElements.isEmpty()) {
                body.put("interactiveElements", interactiveElements);
            }
            if (customApiKey != null && !customApiKey.isEmpty()) {
                body.put("customApiKey", customApiKey);
            }
            if (images != null && !images.isEmpty()) {
                JSONArray imgArr = new JSONArray();
                for (String img : images) imgArr.put(img);
                body.put("images", imgArr);
            }
            c = (HttpURLConnection) new URL(base + "/api/reply").openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(35000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + accessToken);
            try (OutputStream output = c.getOutputStream()) { output.write(body.toString().getBytes("UTF-8")); }
            int code = c.getResponseCode();
            InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
            String res = "";
            if (in != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                    res = reader.lines().reduce("", (a, b) -> a + b);
                }
            }
            JSONObject j = res.trim().startsWith("{") ? new JSONObject(res) : new JSONObject();
            String errCode = j.optString("errorCode", "");
            String errMsg = j.isNull("error") ? "" : j.optString("error", "").trim();
            JSONArray s = j.optJSONArray("suggestions");
            JSONArray actions = j.optJSONArray("actions");
            boolean hasActions = actions != null && actions.length() > 0;
            boolean hasSuggestions = s != null && s.length() > 0;

            if ((code == 401 || "AUTH".equals(errCode)) && !retriedAuth && refreshAccessTokenSync()) {
                fetchFromApiInternal(mode, text, images, interactiveElements, selectedTone, selectedPackage, selectedGoal, custom, seq, true);
                return;
            }
            if ("NO_CREDITS".equals(errCode) || code == 402) {
                cachedCredits = 0;
                getSharedPreferences("riff", MODE_PRIVATE).edit().putInt("cachedCredits", 0).apply();
                final int reqCredits = j.optInt("requiredCredits", 0);
                final String finalErr = !errMsg.isEmpty() ? errMsg : "You're out of credits. Top up a pack to continue.";
                ui.post(() -> {
                    if (seq == requestSeq) {
                        taskInProgress = false;
                        activeVoiceRun = false;
                        showTopUpCard(finalErr, reqCredits);
                        notifyCreditEmpty();
                    }
                });
                return;
            }
            if ("AUTH".equals(errCode) || code == 401) {
                final String finalErr = !errMsg.isEmpty() ? errMsg : "Sign in with Google inside Riffli to continue.";
                ui.post(() -> {
                    if (seq == requestSeq) {
                        taskInProgress = false;
                        activeVoiceRun = false;
                        showSignInCard(finalErr);
                    }
                });
                return;
            }

            boolean blockedBySafety = j.optBoolean("blocked", false);
            if (blockedBySafety) {
                taskInProgress = false;
                activeVoiceRun = false;
                ui.post(() -> {
                    if (panel != null) {
                        showLoading(false, null);
                        setStatus("Paused on 18+ or sensitive screen.");
                    }
                    Toast.makeText(RiffBubbleService.this, "Riff Assistant stays paused on 18+ or sensitive screens.", Toast.LENGTH_SHORT).show();
                });
                return;
            }

            boolean shouldContinue = j.optBoolean("continueLoop", false);
            // If server succeeded, deliver result directly!
            if (errMsg.isEmpty() && (hasSuggestions || hasActions)) {
                int rem = j.optInt("creditsRemaining", -1);
                if (rem >= 0) {
                    cachedCredits = rem;
                    getSharedPreferences("riff", MODE_PRIVATE).edit().putInt("cachedCredits", rem).apply();
                }
                String genImgUrl = j.optString("generatedImageUrl", "");
                deliverApiResult(mode, s, actions, rem, seq, shouldContinue, genImgUrl);
                return;
            }

            // NEVER bypass credit verification or 0-credit state with free fallback!
            boolean isCreditError = code == 503 || errMsg.toLowerCase(Locale.ROOT).contains("credit") || cachedCredits == 0;
            JSONObject directRes = isCreditError ? null : callDirectFreeAiFallback(mode, text, images, interactiveElements, selectedTone, selectedPackage, custom);
            if (directRes != null) {
                deliverApiResult(mode, directRes.optJSONArray("suggestions"), directRes.optJSONArray("actions"), -1, seq, false, "");
                return;
            }

            final String finalErr = !errMsg.isEmpty() ? errMsg : ("AI server returned HTTP " + code + ". No credit was used.");
            final String retryPrompt = custom;
            ui.post(() -> {
                if (seq == requestSeq) {
                    taskInProgress = false;
                    activeVoiceRun = false;
                    showDiagnosticErrorCard("Couldn't complete this step", finalErr + " (0 credits used)", retryPrompt);
                }
            });
        } catch (Exception e) {
            // Network/timeout to primary server -> only use direct fallback if user has verified credits (> 0)
            JSONObject directRes = (cachedCredits == 0) ? null : callDirectFreeAiFallback(mode, text, images, interactiveElements, selectedTone, selectedPackage, custom);
            if (directRes != null) {
                deliverApiResult(mode, directRes.optJSONArray("suggestions"), directRes.optJSONArray("actions"), -1, seq, false, "");
                return;
            }
            final String reason = e.getMessage() != null && e.getMessage().toLowerCase(Locale.ROOT).contains("timeout")
                ? "The AI request timed out on a slow connection."
                : "Could not reach Riffli server — check your internet connection.";
            final String retryPrompt = custom;
            ui.post(() -> {
                if (seq == requestSeq) {
                    taskInProgress = false;
                    activeVoiceRun = false;
                    showDiagnosticErrorCard("Connection issue", reason + " (0 credits used)", retryPrompt);
                }
            });
        } finally {
            if (c != null) c.disconnect();
        }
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
        } catch (Exception ignored) {}
    }

    private void showTopUpCard(String message, int requiredCredits) {
        if (panel == null) openPanel();
        if (panel == null || resultsBox == null) return;
        showLoading(false, null);
        setStatus(requiredCredits > 1 ? ("Needs " + requiredCredits + " credits · Top up to continue") : "Out of credits · Top up to continue");
        resultsBox.removeAllViews();
        resultsScroll.setVisibility(View.VISIBLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Color.parseColor("#FFF4EE"));
        cbg.setCornerRadius(dp(16));
        cbg.setStroke(dp(1), Color.parseColor("#F5C2AE"));
        card.setBackground(cbg);

        TextView title = new TextView(this);
        title.setText(requiredCredits > 1 ? ("This task needs " + requiredCredits + " credits") : "You're out of credits");
        title.setTextSize(13);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#24212B"));
        card.addView(title);

        TextView sub = new TextView(this);
        sub.setText(message);
        sub.setTextSize(11);
        sub.setTextColor(Color.parseColor("#5B5463"));
        sub.setPadding(0, dp(3), 0, dp(8));
        card.addView(sub);

        TextView plan1 = new TextView(this);
        plan1.setText("Starter · 150 credits  —  ₹99 / $1.49");
        plan1.setTextSize(11);
        plan1.setTypeface(Typeface.DEFAULT_BOLD);
        plan1.setTextColor(Color.parseColor("#24212B"));
        plan1.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable p1bg = new GradientDrawable();
        p1bg.setColor(Color.WHITE);
        p1bg.setCornerRadius(dp(10));
        p1bg.setStroke(dp(1), Color.parseColor("#E6DDD3"));
        plan1.setBackground(p1bg);
        plan1.setOnClickListener(v -> launchRiffliApp("/pro"));
        card.addView(plan1, new LinearLayout.LayoutParams(-1, -2));

        TextView plan2 = new TextView(this);
        plan2.setText("Pro · 500 credits (Best Value)  —  ₹299 / $3.99");
        plan2.setTextSize(11);
        plan2.setTypeface(Typeface.DEFAULT_BOLD);
        plan2.setTextColor(Color.parseColor("#C2410C"));
        plan2.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable p2bg = new GradientDrawable();
        p2bg.setColor(Color.parseColor("#FFE985"));
        p2bg.setCornerRadius(dp(10));
        plan2.setBackground(p2bg);
        plan2.setOnClickListener(v -> launchRiffliApp("/pro"));
        LinearLayout.LayoutParams p2lp = new LinearLayout.LayoutParams(-1, -2);
        p2lp.topMargin = dp(6);
        card.addView(plan2, p2lp);

        TextView cta = new TextView(this);
        cta.setText("Top Up Credits");
        cta.setGravity(Gravity.CENTER);
        cta.setTextSize(12);
        cta.setTypeface(Typeface.DEFAULT_BOLD);
        cta.setTextColor(Color.WHITE);
        cta.setPadding(dp(12), dp(9), dp(12), dp(9));
        GradientDrawable ctaBg = new GradientDrawable();
        ctaBg.setColor(Color.parseColor("#EE5336"));
        ctaBg.setCornerRadius(dp(12));
        cta.setBackground(ctaBg);
        cta.setOnClickListener(v -> launchRiffliApp("/pro"));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = dp(9);
        card.addView(cta, clp);

        resultsBox.addView(card, new LinearLayout.LayoutParams(-1, -2));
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
        setStatus(titleText);
        resultsBox.removeAllViews();
        resultsScroll.setVisibility(View.VISIBLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(11), dp(12), dp(11));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(Color.parseColor("#FFF5F2"));
        cbg.setCornerRadius(dp(15));
        cbg.setStroke(dp(1), Color.parseColor("#F5C4B4"));
        card.setBackground(cbg);

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextSize(12);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#B42318"));
        card.addView(title);

        TextView body = new TextView(this);
        body.setText(detailText);
        body.setTextSize(11);
        body.setTextColor(Color.parseColor("#4B4552"));
        body.setPadding(0, dp(4), 0, dp(8));
        card.addView(body);

        if (retryCmd != null && !retryCmd.trim().isEmpty()) {
            TextView retry = new TextView(this);
            retry.setText("Try again");
            retry.setGravity(Gravity.CENTER);
            retry.setTextSize(12);
            retry.setTypeface(Typeface.DEFAULT_BOLD);
            retry.setTextColor(Color.WHITE);
            retry.setPadding(dp(12), dp(8), dp(12), dp(8));
            GradientDrawable rbg = new GradientDrawable();
            rbg.setColor(Color.parseColor("#EE5336"));
            rbg.setCornerRadius(dp(11));
            retry.setBackground(rbg);
            retry.setOnClickListener(v -> triggerAssistantCommand(retryCmd));
            card.addView(retry, new LinearLayout.LayoutParams(-1, -2));
        }

        resultsBox.addView(card, new LinearLayout.LayoutParams(-1, -2));
    }

    private void showCompletedTaskToastOrCard(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        if (panel != null && resultsBox != null && "assistant".equals(activeMode)) {
            try {
                JSONArray arr = new JSONArray();
                JSONObject o = new JSONObject();
                o.put("label", "Done");
                o.put("text", message);
                arr.put(o);
                showAssistantAnswer(arr, cachedCredits, requestSeq, "");
            } catch (Exception ignored) {}
        }
    }

    private void deliverApiResult(String mode, JSONArray s, JSONArray actions, int creditsLeft, int seq, boolean continueLoop, String generatedImageUrl) {
        boolean hasActions = actions != null && actions.length() > 0;
        boolean hasSuggestions = s != null && s.length() > 0;
        if ("assistant".equals(mode) && hasActions) {
            String summary = hasSuggestions && s.optJSONObject(0) != null ? s.optJSONObject(0).optString("text", "Done!") : "Done!";
            executeAiActions(actions, summary, hasSuggestions ? s : null, creditsLeft, seq, continueLoop);
            return;
        }
        if ("assistant".equals(mode)) {
            if ((activeVoiceRun || (generatedImageUrl != null && !generatedImageUrl.isEmpty())) && panel == null && hasSuggestions) {
                taskInProgress = false;
                activeVoiceRun = false;
                ui.post(() -> {
                    openPanel();
                    showAssistantAnswer(s, creditsLeft, seq, generatedImageUrl);
                });
            } else {
                ui.post(() -> showAssistantAnswer(s, creditsLeft, seq, generatedImageUrl));
            }
        } else {
            ui.post(() -> showReplySuggestions(s, creditsLeft, seq));
        }
    }

    /**
     * Direct Phone-IP Zero-Key AI Fallback!
     * Uses the user's own mobile IP (never blocked by shared server IP limits) with automatic
     * vision -> text-only -> mistral model fallback so Riffli ALWAYS delivers smart answers & actions.
     */
    private JSONObject callDirectUserGeminiKey(String apiKey, String mode, String text, List<String> images, String interactiveElements, String selectedTone, String selectedPackage, String custom) {
        boolean isAssistant = "assistant".equals(mode);
        String sys = isAssistant
            ? "You are Riff, an Android real-time screen assistant. Reply ONLY with valid JSON: {\"suggestions\":[{\"label\":\"Done\",\"text\":\"...\"}],\"actions\":[{\"type\":\"tap|drag|click_text|type|search_in_app|fill_field|scroll|open_app|play_youtube|play_spotify|web_search|back|home\",\"x\":0,\"y\":0,\"x2\":0,\"y2\":0,\"text\":\"\",\"direction\":\"down\",\"intervalSec\":0,\"submit\":false}]}. Match the user's language (English/Hinglish/Hindi). Never auto-send messages."
            : "You are Riff, a natural multilingual reply assistant. Reply ONLY with valid JSON: {\"suggestions\":[{\"label\":\"Natural\",\"text\":\"...\"},{\"label\":\"Smart\",\"text\":\"...\"},{\"label\":\"Custom\",\"text\":\"...\"}],\"actions\":[]}. Match the conversation's exact language and script.";
        String prompt = "App: " + selectedPackage + "\nTone: " + selectedTone + "\nCommand: " + (custom == null ? "" : custom)
            + "\nInteractive UI:\n" + (interactiveElements == null ? "" : interactiveElements.substring(0, Math.min(interactiveElements.length(), 2200)))
            + "\nScreen Text:\n" + (text == null ? "" : text.substring(0, Math.min(text.length(), 2800)));

        String[] models = new String[]{"gemini-2.5-flash", "gemini-2.0-flash", "gemini-2.5-flash-lite"};
        for (String model : models) {
            HttpURLConnection c = null;
            try {
                JSONObject req = new JSONObject();
                JSONObject sysObj = new JSONObject();
                sysObj.put("parts", new JSONArray().put(new JSONObject().put("text", sys)));
                req.put("system_instruction", sysObj);
                JSONArray parts = new JSONArray().put(new JSONObject().put("text", prompt));
                req.put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", parts)));
                req.put("generationConfig", new JSONObject().put("responseMimeType", "application/json").put("temperature", 0.5));

                c = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + java.net.URLEncoder.encode(apiKey, "UTF-8")).openConnection();
                c.setConnectTimeout(9000);
                c.setReadTimeout(16000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = c.getOutputStream()) { out.write(req.toString().getBytes("UTF-8")); }
                if (c.getResponseCode() >= 200 && c.getResponseCode() < 300) {
                    String raw;
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                        raw = br.lines().reduce("", (a, b) -> a + b);
                    }
                    JSONObject root = new JSONObject(raw);
                    JSONArray cands = root.optJSONArray("candidates");
                    if (cands != null && cands.length() > 0) {
                        JSONObject content = cands.optJSONObject(0).optJSONObject("content");
                        JSONArray rParts = content != null ? content.optJSONArray("parts") : null;
                        String outTxt = rParts != null && rParts.length() > 0 ? rParts.optJSONObject(0).optString("text", "").trim() : "";
                        int fb = outTxt.indexOf('{');
                        int lb = outTxt.lastIndexOf('}');
                        if (fb >= 0 && lb > fb) {
                            JSONObject parsed = new JSONObject(outTxt.substring(fb, lb + 1));
                            JSONArray sug = parsed.optJSONArray("suggestions");
                            JSONArray act = parsed.optJSONArray("actions");
                            if ((sug != null && sug.length() > 0) || (act != null && act.length() > 0)) {
                                return parsed;
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
        }
        return null;
    }

    private JSONObject callDirectFreeAiFallback(String mode, String text, List<String> images, String interactiveElements, String selectedTone, String selectedPackage, String custom) {
        if (customApiKey != null && !customApiKey.trim().isEmpty()) {
            JSONObject userRes = callDirectUserGeminiKey(customApiKey.trim(), mode, text, images, interactiveElements, selectedTone, selectedPackage, custom);
            if (userRes != null) return userRes;
        }
        boolean isAssistant = "assistant".equals(mode);
        String sysPrompt = isAssistant
            ? "You are Riff, an ultra-capable autonomous Android AI Agent. Analyze the user's screen, interactive elements @(x,y), and command. "
              + "Match the user's language (English, Hindi, Hinglish, Gujarati, or any world language). "
              + "Return ONLY valid JSON: {\"suggestions\":[{\"label\":\"Short Title\",\"text\":\"Clear, helpful, adaptive answer\"}],\"actions\":[]}. "
              + "Supported action objects inside actions array (up to 6): "
              + "{type:'tap',x:int,y:int}, {type:'long_press',x:int,y:int}, {type:'double_tap',x:int,y:int}, "
              + "{type:'click_text',text:'button'}, {type:'type',text:'msg',submit:true/false}, {type:'comment',text:'comment text'}, "
              + "{type:'send_dm',text:'dm text'}, {type:'add_to_cart'}, {type:'like'}, {type:'scroll',direction:'down'|'up'|'left'|'right'}, "
              + "{type:'auto_scroll',intervalSec:6}, {type:'open_app',text:'AppName'}, {type:'open_dialer',text:'phone number'}, "
              + "{type:'youtube_search',text:'query'}, {type:'play_youtube',text:'query'}, {type:'play_spotify',text:'song/artist'}, {type:'open_url',text:'url or site'}, {type:'web_search',text:'query'}, {type:'swipe_left'}, {type:'swipe_right'}, {type:'back'}, {type:'home'}, {type:'wait',intervalSec:1}. "
              + "For pure analysis/summary/Q&A return actions:[]. For commands that act on the phone (comment, dm, select gallery photos, add to cart, open app, search yt, call), include exact actions!"
            : "You are Riff, a natural chat reply assistant. Write 3 distinct, natural, ready-to-send replies to the latest incoming message matching the exact language & script of the chat (English, Hinglish, Hindi, Gujarati, etc.). "
              + "Return ONLY valid JSON: {\"suggestions\":[{\"label\":\"Natural\",\"text\":\"...\"},{\"label\":\"Smart\",\"text\":\"...\"},{\"label\":\"Warm\",\"text\":\"...\"}],\"actions\":[]}.";

        StringBuilder brief = new StringBuilder();
        brief.append("App: ").append(selectedPackage == null ? "" : selectedPackage).append('\n');
        if (isAssistant) {
            brief.append("User command: ").append(custom == null ? "" : custom).append('\n');
            if (interactiveElements != null && !interactiveElements.isEmpty()) {
                String elem = interactiveElements.length() > 2600 ? interactiveElements.substring(0, 2600) : interactiveElements;
                brief.append("Interactive UI elements:\n").append(elem).append('\n');
            }
        } else {
            brief.append("Tone: ").append(selectedTone).append(" | Language: ").append(language).append('\n');
            if (custom != null && !custom.isEmpty()) brief.append("Instruction: ").append(custom).append('\n');
        }
        String screenTxt = text == null ? "" : text;
        if (screenTxt.length() > 3500) screenTxt = screenTxt.substring(0, 3500);
        brief.append("Screen text:\n").append(screenTxt.isEmpty() ? "(use attached screenshot)" : screenTxt);

        String firstImg = (images != null && !images.isEmpty()) ? images.get(0) : null;
        // Attempt 1: Pollinations openai with vision (if screenshot available)
        if (firstImg != null && firstImg.startsWith("data:image/")) {
            JSONObject r = callPollinationsOnce("openai", sysPrompt, brief.toString(), firstImg, true, isAssistant);
            if (r != null) return r;
        }
        // Attempt 2: Pollinations openai text-only JSON
        JSONObject r2 = callPollinationsOnce("openai", sysPrompt, brief.toString(), null, true, isAssistant);
        if (r2 != null) return r2;
        // Attempt 3: Pollinations mistral text-only
        return callPollinationsOnce("mistral", sysPrompt, brief.toString(), null, false, isAssistant);
    }

    private JSONObject callPollinationsOnce(String model, String sysPrompt, String brief, String imageDataUrl, boolean jsonMode, boolean isAssistant) {
        HttpURLConnection c = null;
        try {
            JSONObject payload = new JSONObject();
            payload.put("model", model);
            if (jsonMode) {
                payload.put("response_format", new JSONObject().put("type", "json_object"));
            }
            JSONArray msgs = new JSONArray();
            msgs.put(new JSONObject().put("role", "system").put("content", sysPrompt));
            if (imageDataUrl != null) {
                JSONArray parts = new JSONArray();
                parts.put(new JSONObject().put("type", "text").put("text", brief));
                parts.put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", imageDataUrl)));
                msgs.put(new JSONObject().put("role", "user").put("content", parts));
            } else {
                msgs.put(new JSONObject().put("role", "user").put("content", brief));
            }
            payload.put("messages", msgs);

            c = (HttpURLConnection) new URL("https://text.pollinations.ai/openai").openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(30000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = c.getOutputStream()) { out.write(payload.toString().getBytes("UTF-8")); }
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) return null;
            String res;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                res = br.lines().reduce("", (a, b) -> a + b);
            }
            JSONObject outer = new JSONObject(res);
            JSONArray choices = outer.optJSONArray("choices");
            if (choices == null || choices.length() == 0) return null;
            String content = choices.getJSONObject(0).getJSONObject("message").optString("content", "").trim();
            if (content.isEmpty()) return null;

            // Parse JSON cleanly even if wrapped in markdown fences
            String cleaned = content.replaceAll("(?s)^```(?:json)?\\s*", "").replaceAll("(?s)```\\s*$", "").trim();
            int firstBrace = cleaned.indexOf('{');
            int lastBrace = cleaned.lastIndexOf('}');
            if (firstBrace >= 0 && lastBrace > firstBrace) {
                try {
                    JSONObject parsed = new JSONObject(cleaned.substring(firstBrace, lastBrace + 1));
                    JSONArray sugs = parsed.optJSONArray("suggestions");
                    JSONArray acts = parsed.optJSONArray("actions");
                    if ((sugs != null && sugs.length() > 0) || (acts != null && acts.length() > 0)) {
                        return parsed;
                    }
                } catch (Exception ignored) {}
            }
            // Plain-text fallback wrapper so we NEVER drop a good answer!
            JSONObject wrapped = new JSONObject();
            JSONArray sugs = new JSONArray();
            if (isAssistant) {
                sugs.put(new JSONObject().put("label", "Riff Answer").put("text", cleaned));
            } else {
                String[] lines = cleaned.split("\n+");
                int count = 0;
                for (String ln : lines) {
                    String t = ln.replaceAll("^[-*•0-9.)\\s]+", "").trim();
                    if (!t.isEmpty() && count < 3) {
                        sugs.put(new JSONObject().put("label", count == 0 ? "Natural" : count == 1 ? "Smart" : "Warm").put("text", t));
                        count++;
                    }
                }
                if (sugs.length() == 0) sugs.put(new JSONObject().put("label", "Natural").put("text", cleaned));
            }
            wrapped.put("suggestions", sugs);
            wrapped.put("actions", new JSONArray());
            return wrapped;
        } catch (Exception ignored) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Executes a sequence of AI-planned Android Accessibility actions on the live screen! */
    private void executeAiActions(JSONArray actions, String summary, JSONArray suggestionsToKeep, int creditsLeft, int seq, boolean continueLoop) {
        boolean hasSelectionOrAnalysis = false;
        for (int i = 0; i < actions.length(); i++) {
            JSONObject act = actions.optJSONObject(i);
            if (act != null && "long_press".equals(act.optString("type"))) {
                hasSelectionOrAnalysis = true;
                break;
            }
        }
        final boolean reopenWithSummary = hasSelectionOrAnalysis && suggestionsToKeep != null && suggestionsToKeep.length() > 0;

        if (reopenWithSummary) {
            setOverlayVisibleSync(false);
        } else {
            ui.post(() -> {
                if (seq == requestSeq) closePanel();
            });
        }
        try { Thread.sleep(200); } catch (InterruptedException ignored) {}
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        if (reader == null) {
            ui.post(() -> Toast.makeText(this, "Enable Accessibility to run actions", Toast.LENGTH_SHORT).show());
            return;
        }
        for (int i = 0; i < actions.length(); i++) {
            JSONObject act = actions.optJSONObject(i);
            if (act == null) continue;
            String type = act.optString("type", "");
            int x = act.optInt("x", 0);
            int y = act.optInt("y", 0);
            String text = act.optString("text", "");
            String dir = act.optString("direction", "down");
            int intervalSec = act.optInt("intervalSec", 6);
            boolean submit = act.optBoolean("submit", false);

            switch (type) {
                case "tap":
                    reader.tapAt(x, y);
                    break;
                case "long_press":
                    reader.longPressAt(x, y);
                    try { Thread.sleep(350); } catch (InterruptedException ignored) {}
                    break;
                case "double_tap":
                    reader.doubleTapAt(x, y);
                    break;
                case "drag": {
                    int x2 = act.optInt("x2", x);
                    int y2 = act.optInt("y2", y);
                    reader.dragFromTo(x, y, x2, y2, 340L);
                    try { Thread.sleep(360); } catch (InterruptedException ignored) {}
                    break;
                }
                case "search_in_app":
                    reader.searchInCurrentApp(text);
                    try { Thread.sleep(420); } catch (InterruptedException ignored) {}
                    break;
                case "fill_field": {
                    int eq = text.indexOf('=');
                    if (eq > 0 && eq < text.length() - 1) {
                        reader.fillFieldByLabel(text.substring(0, eq).trim(), text.substring(eq + 1).trim());
                    } else {
                        reader.typeText(text, false);
                    }
                    try { Thread.sleep(240); } catch (InterruptedException ignored) {}
                    break;
                }
                case "click_text":
                    if (!reader.clickNodeByQuery(text) && x > 0 && y > 0) reader.tapAt(x, y);
                    break;
                case "type":
                    reader.typeText(text, submit);
                    break;
                case "comment":
                    reader.commentOnCurrentMedia(text);
                    break;
                case "send_dm":
                    reader.sendDmOnScreen(text);
                    break;
                case "add_to_cart":
                    reader.addToCartOnScreen();
                    break;
                case "like":
                    reader.likeCurrentMedia();
                    break;
                case "swipe_left":
                    reader.performHorizontalSwipe(true);
                    try { Thread.sleep(360); } catch (InterruptedException ignored) {}
                    break;
                case "swipe_right":
                    reader.performHorizontalSwipe(false);
                    try { Thread.sleep(360); } catch (InterruptedException ignored) {}
                    break;
                case "play_pause":
                case "stop_media":
                    reader.dispatchMediaKey("stop_media".equals(type) ? android.view.KeyEvent.KEYCODE_MEDIA_PAUSE : android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
                    try { Thread.sleep(220); } catch (InterruptedException ignored) {}
                    break;
                case "next_track":
                    reader.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT);
                    try { Thread.sleep(220); } catch (InterruptedException ignored) {}
                    break;
                case "prev_track":
                    reader.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                    try { Thread.sleep(220); } catch (InterruptedException ignored) {}
                    break;
                case "scroll":
                    if ("left".equalsIgnoreCase(dir)) reader.performHorizontalSwipe(true);
                    else if ("right".equalsIgnoreCase(dir)) reader.performHorizontalSwipe(false);
                    else reader.performVerticalSwipe(!"up".equalsIgnoreCase(dir));
                    break;
                case "auto_scroll":
                    final int sec = Math.max(3, intervalSec);
                    ui.post(() -> startAutoScroll(sec));
                    return;
                case "open_app":
                    reader.openAppByName(text);
                    try { Thread.sleep(900); } catch (InterruptedException ignored) {}
                    break;
                case "open_dialer":
                    reader.openDialer(text);
                    break;
                case "youtube_search":
                    reader.searchYouTube(text, false);
                    break;
                case "play_youtube":
                    reader.playOnYouTube(text);
                    break;
                case "play_spotify":
                    reader.playOnSpotify(text);
                    break;
                case "open_url":
                    reader.openUrlInBrowser(text);
                    break;
                case "open_incognito":
                    reader.openUrlInChromeIncognito(text);
                    break;
                case "web_search":
                    reader.webSearch(text);
                    break;
                case "back":
                    reader.performBack();
                    break;
                case "home":
                    reader.performHome();
                    break;
                case "wait":
                    try { Thread.sleep(Math.max(400, Math.min(3000, intervalSec * 1000L))); } catch (InterruptedException ignored) {}
                    break;
            }
            try { Thread.sleep(220); } catch (InterruptedException ignored) {}
        }
        // Multi-step autonomous continuation (Skydive-style real-time loop, max 5 cycles per command)
        if (continueLoop && activeLoopStep < 8 && seq == requestSeq && !activeVoiceGoal.isEmpty()) {
            StringBuilder stepLog = new StringBuilder(activeLoopHistory);
            if (stepLog.length() > 0) stepLog.append(" -> ");
            stepLog.append("Step ").append(activeLoopStep).append(": ").append(summary);
            final int nextStep = activeLoopStep + 1;
            final String nextHistory = stepLog.toString();
            final String goalToContinue = activeVoiceGoal;
            final boolean wasVoice = activeVoiceRun;
            try { Thread.sleep(750); } catch (InterruptedException ignored) {}
            if (seq == requestSeq) {
                triggerAssistantCommandInternal(goalToContinue, wasVoice, nextStep, nextHistory);
                return;
            }
        }
        if (reopenWithSummary) {
            setOverlayVisibleSync(true);
            ui.post(() -> showAssistantAnswer(suggestionsToKeep, creditsLeft, seq));
        } else {
            boolean wasVoiceRun = activeVoiceRun;
            taskInProgress = false;
            activeVoiceRun = false;
            if (!wasVoiceRun) {
                ui.post(() -> Toast.makeText(this, summary, Toast.LENGTH_SHORT).show());
            }
        }
    }

    private void notifyCreditEmpty() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("riff_account", "Riffli account", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(this, 22, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "riff_account") : new Notification.Builder(this);
        nm.notify(22, builder.setSmallIcon(R.drawable.ic_stat_riff).setColor(0xFFFF5A36).setContentTitle("Riff needs a top-up").setContentText("Your credits are finished. Tap to add more—no subscription.").setAutoCancel(true).setContentIntent(open).build());
    }

    /** Draws a crisp minimalist Copy or Bookmark icon button (zero text!). */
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

    private android.graphics.drawable.Drawable createActionIconDrawable(final boolean isSave, final boolean active) {
        final int sz = dp(18);
        final int color = active ? Color.parseColor(isSave ? "#FF6B35" : "#16A34A") : Color.parseColor("#4B4453");
        return new android.graphics.drawable.Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public void draw(Canvas c) {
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
                        c.drawRoundRect(w * 0.34f, h * 0.30f, w * 0.84f, h * 0.86f, dp(2), dp(2), p);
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
            @Override public int getIntrinsicWidth() { return sz; }
            @Override public int getIntrinsicHeight() { return sz; }
            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    private void saveAnswerToCloud(String text, String label, ImageView saveBtn) {
        new Thread(() -> {
            String base = (apiBase != null && apiBase.startsWith("https://")) ? apiBase : DEFAULT_API_BASE;
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(base + "/api/reply").openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Authorization", "Bearer " + accessToken);
                JSONObject payload = new JSONObject().put("action", "save").put("text", text).put("label", label);
                try (OutputStream out = c.getOutputStream()) { out.write(payload.toString().getBytes("UTF-8")); }
                int code = c.getResponseCode();
                if (code == 401 && refreshAccessTokenSync()) {
                    c.disconnect();
                    c = (HttpURLConnection) new URL(base + "/api/reply").openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(15000);
                    c.setRequestMethod("POST");
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json");
                    c.setRequestProperty("Authorization", "Bearer " + accessToken);
                    try (OutputStream out = c.getOutputStream()) { out.write(payload.toString().getBytes("UTF-8")); }
                    code = c.getResponseCode();
                }
                final boolean ok = code >= 200 && code < 300;
                ui.post(() -> {
                    if (ok) {
                        saveBtn.setImageDrawable(createActionIconDrawable(true, true));
                        Toast.makeText(this, "Saved to Riffli!", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Couldn't save right now", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception ignored) {
                ui.post(() -> Toast.makeText(this, "Couldn't save right now", Toast.LENGTH_SHORT).show());
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    private Bitmap decodeImageFromUrlOrDataUrl(String src) {
        if (src == null || src.isEmpty()) return null;
        try {
            if (src.startsWith("data:image/")) {
                int comma = src.indexOf(',');
                if (comma > 0) {
                    byte[] bytes = android.util.Base64.decode(src.substring(comma + 1), android.util.Base64.DEFAULT);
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
        } catch (Exception ignored) {}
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
                values.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Riffli");
                values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 1);
            }
            android.net.Uri uri = getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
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

    /** Mode 2: Renders ONE rich, adaptive best answer card (with optional generated image preview + Save to Gallery). */
    private void showAssistantAnswer(JSONArray s, int creditsLeft, int seq) {
        showAssistantAnswer(s, creditsLeft, seq, "");
    }

    private void showAssistantAnswer(JSONArray s, int creditsLeft, int seq, String generatedImageUrl) {
        taskInProgress = false;
        if (panel == null || resultsBox == null || seq != requestSeq || !"assistant".equals(activeMode)) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        JSONObject o = s.length() > 0 ? s.optJSONObject(0) : null;
        if (o == null) { setStatus("Couldn't generate an answer. Try again."); return; }

        final String label = o.optString("label", "Riff Answer");
        final String answerText = o.optString("text", "");
        status.setText(creditsLeft >= 0 ? label + " · " + creditsLeft + " credits left" : label);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(2), Color.parseColor("#F5B7B1"));
        card.setBackground(g);

        if (generatedImageUrl != null && !generatedImageUrl.isEmpty()) {
            final ImageView imgView = new ImageView(this);
            imgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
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

            new Thread(() -> {
                final Bitmap bmp = decodeImageFromUrlOrDataUrl(generatedImageUrl);
                if (bmp != null) {
                    ui.post(() -> {
                        imgView.setImageBitmap(bmp);
                        saveImgBtn.setOnClickListener(v -> {
                            vibrateShort(18);
                            new Thread(() -> {
                                boolean saved = saveBitmapToGallery(bmp);
                                ui.post(() -> Toast.makeText(RiffBubbleService.this, saved ? "Saved to Pictures/Riffli ✓" : "Couldn't save image", Toast.LENGTH_SHORT).show());
                            }).start();
                        });
                        refreshPanelLayout();
                    });
                }
            }).start();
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
        copyBtn.setOnClickListener(v -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Riff", answerText));
            copyBtn.setImageDrawable(createActionIconDrawable(false, true));
            vibrateShort(15);
            Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show();
            ui.postDelayed(() -> copyBtn.setImageDrawable(createActionIconDrawable(false, false)), 1400);
        });

        final ImageView saveBtn = iconActionButton(true);
        saveBtn.setOnClickListener(v -> {
            vibrateShort(15);
            saveAnswerToCloud(answerText, label, saveBtn);
        });

        LinearLayout.LayoutParams iconLp1 = new LinearLayout.LayoutParams(dp(34), dp(34));
        LinearLayout.LayoutParams iconLp2 = new LinearLayout.LayoutParams(dp(34), dp(34));
        iconLp2.leftMargin = dp(8);
        actionRow.addView(copyBtn, iconLp1);
        actionRow.addView(saveBtn, iconLp2);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(8);
        card.addView(actionRow, rowLp);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.topMargin = dp(6);
        resultsBox.addView(card, cardLp);

        if (resultsScroll != null) {
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            resultsScroll.setVisibility(View.VISIBLE);
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.36f);
            resultsScroll.post(() -> {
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
        if (panel == null || resultsBox == null || seq != requestSeq || !"reply".equals(activeMode)) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        status.setText(creditsLeft >= 0 ? "Tap a reply to insert · " + creditsLeft + " credits left" : "Tap a reply to insert");
        String[] borders = {"#F3D5B5", "#E2D9F3", "#F7CFD8"};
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
            cardWrap.setPadding(dp(11), dp(8), dp(11), dp(8));
            GradientDrawable g = new GradientDrawable();
            g.setColor(Color.parseColor("#FFFFFF"));
            g.setCornerRadius(dp(16));
            g.setStroke(dp(1), Color.parseColor(borders[i % 3]));
            cardWrap.setBackground(g);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView badge = new TextView(this);
            badge.setText(lbl);
            badge.setTextSize(10);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setTextColor(Color.parseColor("#6B5B53"));
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(0, -2, 1f);
            topRow.addView(badge, badgeLp);

            final ImageView copyBtn = iconActionButton(false);
            copyBtn.setOnClickListener(v -> {
                vibrateShort(15);
                ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Riff", text));
                Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show();
            });
            final ImageView saveBtn = iconActionButton(true);
            saveBtn.setOnClickListener(v -> {
                vibrateShort(15);
                saveAnswerToCloud(text, rawLabel.isEmpty() ? "Reply" : rawLabel, saveBtn);
            });
            LinearLayout.LayoutParams iconLp1 = new LinearLayout.LayoutParams(dp(28), dp(28));
            LinearLayout.LayoutParams iconLp2 = new LinearLayout.LayoutParams(dp(28), dp(28));
            iconLp2.leftMargin = dp(6);
            topRow.addView(copyBtn, iconLp1);
            topRow.addView(saveBtn, iconLp2);
            cardWrap.addView(topRow, new LinearLayout.LayoutParams(-1, -2));

            TextView body = new TextView(this);
            body.setText(text);
            body.setLineSpacing(dp(2), 1f);
            body.setTextColor(Color.parseColor("#1D1B22"));
            body.setTextSize(13.5f);
            body.setPadding(0, dp(4), 0, dp(2));
            cardWrap.addView(body, new LinearLayout.LayoutParams(-1, -2));

            cardWrap.setOnClickListener(v -> pick(text));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(7);
            resultsBox.addView(cardWrap, lp);
        }
        TextView again = pill("↻  Regenerate · 1 credit", false);
        again.setTextSize(12);
        again.setPadding(dp(10), dp(4), dp(10), dp(4));
        again.setOnClickListener(v -> triggerReplyGeneration(lastCapturedChat, ""));
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, dp(32));
        al.topMargin = dp(7);
        resultsBox.addView(again, al);

        if (resultsScroll != null) {
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            resultsScroll.setVisibility(View.VISIBLE);
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.34f);
            resultsScroll.post(() -> {
                if (resultsScroll != null && resultsScroll.getHeight() > maxH) {
                    resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, maxH));
                }
                refreshPanelLayout();
            });
        }
        refreshPanelLayout();
    }

    private void pick(String text) {
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        if (a == null || !capturedPackage.equals(RiffAccessibilityService.lastPackage)) {
            Toast.makeText(this, "Chat changed — tap Riff for a fresh reply", Toast.LENGTH_SHORT).show();
            closePanel();
            return;
        }
        boolean ok = a.insertIntoMessageBox(text);
        if (!ok) {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Riff", text));
            Toast.makeText(this, "Copied! Paste it in the chat.", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Added — tap Send when ready", Toast.LENGTH_SHORT).show();
        }
        vibrateShort(20);
        closePanel();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
        if (pref.getBoolean("bubbleEnabled", false) && Settings.canDrawOverlays(this)) {
            try {
                Intent restart = new Intent(getApplicationContext(), RiffBubbleService.class);
                restart.putExtra("visible", false);
                PendingIntent pi = PendingIntent.getService(
                    getApplicationContext(),
                    77,
                    restart,
                    PendingIntent.FLAG_ONE_SHOT | PendingIntent.FLAG_IMMUTABLE
                );
                AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
                if (am != null) {
                    am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 800L, pi);
                }
            } catch (Exception ignored) {}
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        running = false;
        activeInstance = null;
        ui.removeCallbacks(pendingHide);
        stopContinuousVoiceLoop();
        stopAutoScroll(false);
        hideDismissZone();
        if (breatheAnim != null) { breatheAnim.cancel(); breatheAnim = null; }
        removeSetupGuide();
        closePanel();
        if (bubble != null) {
            try { wm.removeView(bubble); } catch (Exception ignored) {}
            bubble = null;
        }
        super.onDestroy();
    }
}
