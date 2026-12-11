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
import java.util.List;
import java.util.Locale;

/**
 * Floating Riff assistant with 2 auto-switching themes & modes:
 * 1) Reply mode (Peach Riff bubble) -> 3 send-ready chat/email replies.
 * 2) Assistant mode (Red Devil Riff bubble) -> real vertical swipe control, visual deep-scroll scan, 1 best answer.
 * Also renders a floating in-Settings setup guide card during onboarding permissions.
 */
public class RiffBubbleService extends Service {
    public static boolean running = false;
    private static RiffBubbleService activeInstance = null;
    public static final String DEFAULT_API_BASE = "https://riffli.lovable.app";
    public static String apiBase = DEFAULT_API_BASE;
    public static String tone = "Auto";
    public static String language = "Auto";
    public static String accessToken = "";
    public static String userId = "";

    private String activeMode = "reply"; // "reply" or "assistant"
    private boolean bubbleAssistantTheme = false;
    private EditText customInput;
    private TextView sendBtn;
    private TextView tabReply;
    private TextView tabAssistant;
    private ImageView panelMascot;
    private HorizontalScrollView toneBar;
    private HorizontalScrollView quickBar;
    private ScrollView resultsScroll;
    private WindowManager wm;
    private ImageView bubble;
    private LinearLayout panel;
    private LinearLayout resultsBox;
    private LinearLayout loadingRow;
    private LinearLayout setupGuideView;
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
        if (panel != null) {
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
        } catch (Exception ignored) {}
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
                if (svc.panel != null) return;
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
            svc.visibility.hidden();
            svc.applyBubbleVisibility(false);
        });
    }

    private void applyBubbleTheme(boolean assistant) {
        bubbleAssistantTheme = assistant;
        if (bubble != null) {
            bubble.setImageResource(assistant ? R.drawable.riff_devil_bubble : R.drawable.riff_bubble_img);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.parseColor(assistant ? "#FFE6E2" : "#FAF3E3"));
            ring.setStroke(dp(2), Color.parseColor(assistant ? "#E53935" : "#F1DEC6"));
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
        } else {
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
        if (accessToken == null || accessToken.isEmpty()) accessToken = pref.getString("accessToken", "");
        if (userId == null || userId.isEmpty()) userId = pref.getString("userId", "");
        boolean startVisible = intent != null && intent.getBooleanExtra("visible", false);
        boolean assistantTheme = intent != null && intent.getBooleanExtra("assistantTheme", false);
        if (bubble == null && Settings.canDrawOverlays(this)) showBubble(startVisible);
        else if (startVisible) applyBubbleVisibility(true);
        applyBubbleTheme(assistantTheme);
        running = true;
        return START_STICKY;
    }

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
            .setSmallIcon(R.drawable.riff_bubble)
            .setLargeIcon(largeIcon)
            .setColor(Color.parseColor("#FF6B35"))
            .setOngoing(true)
            .setContentTitle("Riffli is active")
            .setContentText("Tap the floating bubble for replies or AI screen help")
            .setContentIntent(openPi)
            .addAction(new Notification.Action.Builder(null, "Open App", openPi).build())
            .addAction(new Notification.Action.Builder(null, "Turn Off", stopPi).build())
            .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(7, n);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int overlayType() { return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE; }

    private void saveBubblePosition(int x, int y) {
        getSharedPreferences("riff", MODE_PRIVATE).edit()
            .putInt("bubbleX", x)
            .putInt("bubbleY", y)
            .apply();
    }

    private void showBubble(boolean startVisible) {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        bubble = new ImageView(this);
        bubble.setPadding(dp(2), dp(2), dp(2), dp(2));
        bubble.setElevation(dp(8));
        applyBubbleTheme(bubbleAssistantTheme);

        breatheAnim = android.animation.ObjectAnimator.ofPropertyValuesHolder(
            bubble,
            android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.04f),
            android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, 0.97f)
        );
        breatheAnim.setDuration(1800);
        breatheAnim.setRepeatCount(-1);
        breatheAnim.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        breatheAnim.start();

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

        final int touchSlop = dp(14);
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
                        }
                        if (moved) {
                            int sw = getResources().getDisplayMetrics().widthPixels;
                            int sh = getResources().getDisplayMetrics().heightPixels;
                            bp.x = Math.max(dp(4), Math.min(sw - size - dp(4), ox + (int) dx));
                            bp.y = Math.max(dp(40), Math.min(sh - size - dp(48), oy + (int) dy));
                            try { wm.updateViewLayout(bubble, bp); } catch (Exception ignored) {}
                            repositionPanelUnderBubble();
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140)
                            .setInterpolator(new android.view.animation.OvershootInterpolator()).start();
                        if (!moved) {
                            onBubbleTap();
                        } else {
                            saveBubblePosition(bp.x, bp.y);
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                        return true;
                }
                return false;
            }
        });
        wm.addView(bubble, bp);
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
        if (panel != null) { closePanel(); return; }
        ui.removeCallbacks(pendingHide);
        visibility.show();
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        boolean isChat = a != null && a.isChatContext();
        activeMode = isChat ? "reply" : "assistant";
        capturedPackage = RiffAccessibilityService.lastPackage;
        lastCapturedChat = a != null ? a.readVisibleChat() : "";
        applyBubbleTheme(!isChat);
        openPanel();
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showLoading(false, null);
            setStatus("Open Riffli and sign in with Google first.");
            return;
        }
        if ("reply".equals(activeMode)) {
            triggerReplyGeneration(lastCapturedChat, "");
        } else {
            showLoading(false, null);
            setStatus("Ask anything or tap a quick action · 1 credit");
        }
    }

    private void switchMode(String nextMode) {
        if (nextMode.equals(activeMode)) return;
        activeMode = nextMode;
        boolean isAssistant = "assistant".equals(activeMode);
        applyBubbleTheme(isAssistant);
        styleModeTabs();
        clearResultsCompact();
        showLoading(false, null);
        if (!isAssistant) {
            if (toneBar != null) toneBar.setVisibility(View.VISIBLE);
            if (quickBar != null) quickBar.setVisibility(View.GONE);
            RiffAccessibilityService a = RiffAccessibilityService.instance;
            lastCapturedChat = a != null ? a.readVisibleChat() : "";
            triggerReplyGeneration(lastCapturedChat, "");
        } else {
            if (toneBar != null) toneBar.setVisibility(View.GONE);
            if (quickBar != null) quickBar.setVisibility(View.VISIBLE);
            setStatus("Ask anything or tap a quick action · 1 credit");
        }
    }

    private void clearResultsCompact() {
        if (resultsBox != null) resultsBox.removeAllViews();
        if (resultsScroll != null) {
            resultsScroll.setVisibility(View.GONE);
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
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

    /** Detects pure navigation/scroll commands like "scroll reel", "next reel", "scroll down", "scroll up". */
    private boolean isPureScrollCommand(String cmd) {
        String p = cmd.toLowerCase(Locale.ROOT).trim();
        boolean asksScroll = p.contains("scroll") || p.contains("swipe") || p.contains("next reel") || p.contains("previous reel") || p.contains("prev reel");
        boolean asksAnalysis = p.contains("analy") || p.contains("summar") || p.contains("delete") || p.contains("clean") || p.contains("review") || p.contains("explain") || p.contains("tell") || p.contains("bata") || p.contains("konsi") || p.contains("which") || p.contains("best") || p.contains("caption");
        return asksScroll && !asksAnalysis;
    }

    private boolean isScrollUpCommand(String cmd) {
        String p = cmd.toLowerCase(Locale.ROOT);
        return p.contains("scroll up") || p.contains("upar") || p.contains("previous") || p.contains("prev ") || p.contains("back up");
    }

    private boolean isAssistantActionCommand(String cmd) {
        String p = cmd.toLowerCase(Locale.ROOT);
        return p.contains("scroll") || p.contains("swipe") || p.contains("delete") || p.contains("clean")
            || p.contains("scan") || p.contains("analy") || p.contains("summar") || p.contains("profile")
            || p.contains("gallery") || p.contains("photo") || p.contains("reel");
    }

    private boolean shouldDeepScroll(String prompt, String pkg) {
        String p = (prompt == null ? "" : prompt).toLowerCase(Locale.ROOT);
        String pk = (pkg == null ? "" : pkg).toLowerCase(Locale.ROOT);
        return p.contains("scroll") || p.contains("delete") || p.contains("clean")
            || p.contains("duplicate") || p.contains("gallery") || p.contains("photo")
            || p.contains("image") || p.contains("profile") || p.contains("dating")
            || p.contains("reel") || p.contains("feed") || p.contains("scan")
            || p.contains("analy") || p.contains("review")
            || pk.contains("gallery") || pk.contains("photos") || pk.contains("tinder")
            || pk.contains("bumble") || pk.contains("hinge");
    }

    private void handlePromptSend(String rawCmd) {
        String cmd = rawCmd == null ? "" : rawCmd.trim();
        if (cmd.isEmpty()) {
            Toast.makeText(this, "Type a question or command first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isPureScrollCommand(cmd)) {
            executeDirectScroll(cmd);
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

    private void executeDirectScroll(String cmd) {
        hideKeyboardAndUnfocus();
        final boolean scrollDown = !isScrollUpCommand(cmd);
        setStatus(scrollDown ? "Scrolling down…" : "Scrolling up…");
        new Thread(() -> {
            setOverlayVisibleSync(false);
            try { Thread.sleep(130); } catch (InterruptedException ignored) {}
            RiffAccessibilityService reader = RiffAccessibilityService.instance;
            boolean ok = reader != null && reader.performVerticalSwipe(scrollDown);
            try { Thread.sleep(220); } catch (InterruptedException ignored) {}
            setOverlayVisibleSync(true);
            ui.post(() -> {
                if (panel != null) {
                    setStatus(ok ? (scrollDown ? "Scrolled down ✓ (0 credits used)" : "Scrolled up ✓ (0 credits used)") : "Could not scroll this screen.");
                }
            });
        }).start();
    }

    private void triggerReplyGeneration(String chat, String customInstruction) {
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showLoading(false, null);
            setStatus("Open Riffli and sign in with Google first.");
            return;
        }
        final int seq = ++requestSeq;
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
            // If chat text is sparse/empty (e.g. image message or self-chat), capture a clean screenshot for visual context!
            if (finalChat.trim().length() < 25 && reader != null) {
                setOverlayVisibleSync(false);
                try { Thread.sleep(120); } catch (InterruptedException ignored) {}
                String shot = reader.captureScreenshotDataUrl();
                setOverlayVisibleSync(true);
                if (shot != null) {
                    imgs = new java.util.ArrayList<>();
                    imgs.add(shot);
                }
            }
            fetchFromApi("reply", finalChat, imgs, selectedTone, selectedPackage, "Reply to a message", customInstruction, seq);
        }).start();
    }

    private void triggerAssistantCommand(String command) {
        final String cmd = command == null ? "" : command.trim();
        if (cmd.isEmpty()) return;
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showLoading(false, null);
            setStatus("Open Riffli and sign in with Google first.");
            return;
        }
        if (!"assistant".equals(activeMode)) {
            activeMode = "assistant";
            applyBubbleTheme(true);
            styleModeTabs();
            if (toneBar != null) toneBar.setVisibility(View.GONE);
            if (quickBar != null) quickBar.setVisibility(View.VISIBLE);
        }
        hideKeyboardAndUnfocus();
        final int seq = ++requestSeq;
        clearResultsCompact();
        final String selectedPackage = RiffAccessibilityService.lastPackage.isEmpty() ? capturedPackage : RiffAccessibilityService.lastPackage;
        final boolean doScroll = shouldDeepScroll(cmd, selectedPackage);
        setStatus("\"" + (cmd.length() > 38 ? cmd.substring(0, 38) + "…" : cmd) + "\"");
        showLoading(true, doScroll ? "Scanning & scrolling screen…" : "Analyzing screen…");

        new Thread(() -> {
            setOverlayVisibleSync(false);
            try { Thread.sleep(140); } catch (InterruptedException ignored) {}
            RiffAccessibilityService reader = RiffAccessibilityService.instance;
            RiffAccessibilityService.ScreenScanResult scan = reader != null
                ? reader.deepScanScreen(doScroll, doScroll ? 3 : 1)
                : new RiffAccessibilityService.ScreenScanResult("", new java.util.ArrayList<>());
            setOverlayVisibleSync(true);
            ui.post(() -> {
                if (seq == requestSeq && panel != null) {
                    showLoading(true, "Crafting best answer…");
                }
            });
            fetchFromApi("assistant", scan.text, scan.images, "Auto", selectedPackage, cmd, cmd, seq);
        }).start();
    }

    private void setOverlayVisibleSync(boolean show) {
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        ui.post(() -> {
            int vis = show ? View.VISIBLE : View.INVISIBLE;
            if (panel != null) panel.setVisibility(vis);
            if (bubble != null) bubble.setVisibility(vis);
            latch.countDown();
        });
        try { latch.await(400, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) {}
    }

    private void hideKeyboardAndUnfocus() {
        if (customInput != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(customInput.getWindowToken(), 0);
            customInput.clearFocus();
        }
        setPanelFocusable(false);
    }

    private void setPanelFocusable(boolean focusable) {
        if (panel == null || panelLp == null || wm == null) return;
        if (focusable) {
            panelLp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        } else {
            panelLp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        }
        try { wm.updateViewLayout(panel, panelLp); } catch (Exception ignored) {}
    }

    private void openPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int p = dp(11);
        panel.setPadding(p, dp(9), p, dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#FAF8F2"));
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), Color.parseColor("#E9E4DD"));
        panel.setBackground(bg);
        panel.setElevation(dp(14));

        // Header: Mascot + 2-mode toggle + close
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        panelMascot = new ImageView(this);
        panelMascot.setImageResource("assistant".equals(activeMode) ? R.drawable.riff_devil_bubble : R.drawable.riff_thinking);
        head.addView(panelMascot, new LinearLayout.LayoutParams(dp(26), dp(26)));

        LinearLayout modeSwitch = new LinearLayout(this);
        modeSwitch.setOrientation(LinearLayout.HORIZONTAL);
        modeSwitch.setPadding(dp(2), dp(2), dp(2), dp(2));
        GradientDrawable switchBg = new GradientDrawable();
        switchBg.setColor(Color.parseColor("#EFECE4"));
        switchBg.setCornerRadius(dp(18));
        modeSwitch.setBackground(switchBg);

        tabReply = new TextView(this);
        tabReply.setText("Reply");
        tabReply.setTextSize(11);
        tabReply.setTypeface(Typeface.DEFAULT_BOLD);
        tabReply.setPadding(dp(12), dp(4), dp(12), dp(4));
        tabReply.setOnClickListener(v -> switchMode("reply"));

        tabAssistant = new TextView(this);
        tabAssistant.setText("Assistant");
        tabAssistant.setTextSize(11);
        tabAssistant.setTypeface(Typeface.DEFAULT_BOLD);
        tabAssistant.setPadding(dp(12), dp(4), dp(12), dp(4));
        tabAssistant.setOnClickListener(v -> switchMode("assistant"));

        modeSwitch.addView(tabReply);
        modeSwitch.addView(tabAssistant);

        LinearLayout.LayoutParams mslp = new LinearLayout.LayoutParams(-2, -2);
        mslp.leftMargin = dp(8);
        head.addView(modeSwitch, mslp);

        View spacer = new View(this);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1));

        TextView x = new TextView(this);
        x.setText("✕");
        x.setTextSize(15);
        x.setTextColor(Color.parseColor("#77717D"));
        x.setPadding(dp(10), dp(2), dp(2), dp(2));
        x.setOnClickListener(v -> closePanel());
        head.addView(x);
        panel.addView(head);

        // Mode 1 controls: Tone bar
        toneBar = new HorizontalScrollView(this);
        toneBar.setHorizontalScrollBarEnabled(false);
        LinearLayout tones = new LinearLayout(this);
        final java.util.List<TextView> toneViews = new java.util.ArrayList<>();
        final String[] toneList = new String[]{"Auto", "Natural", "Funny", "Confident", "Polite", "Pro"};
        for (String tn : toneList) {
            TextView c = pill(tn, tn.equals(tone));
            c.setTextSize(11);
            c.setPadding(dp(10), dp(4), dp(10), dp(4));
            toneViews.add(c);
            c.setOnClickListener(v -> {
                tone = tn;
                for (int i = 0; i < toneList.length; i++) styleTonePill(toneViews.get(i), toneList[i].equals(tone));
                triggerReplyGeneration(lastCapturedChat, "");
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, dp(28));
            l.rightMargin = dp(5);
            tones.addView(c, l);
        }
        toneBar.addView(tones);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = dp(7);
        toneBar.setVisibility("reply".equals(activeMode) ? View.VISIBLE : View.GONE);
        panel.addView(toneBar, hl);

        // Mode 2 controls: Contextual quick command chips
        quickBar = new HorizontalScrollView(this);
        quickBar.setHorizontalScrollBarEnabled(false);
        LinearLayout quickRow = new LinearLayout(this);
        String pkgLow = capturedPackage == null ? "" : capturedPackage.toLowerCase(Locale.ROOT);
        String[][] quickItems;
        if (pkgLow.contains("gallery") || pkgLow.contains("photos")) {
            quickItems = new String[][]{
                {"🧹 What to delete?", "Scroll and analyze my gallery photos, then list exact duplicates, clutter screenshots, or blurry photos to delete by row & column."},
                {"✨ Best photo", "Look at these photos and tell me which one looks best and why."},
                {"🔍 Scan & organize", "Scroll and analyze these photos and give me a quick cleanup plan."}
            };
        } else if (pkgLow.contains("tinder") || pkgLow.contains("bumble") || pkgLow.contains("hinge")) {
            quickItems = new String[][]{
                {"💘 Review profile", "Scroll through this entire dating profile and give me concrete tips to upgrade photos, bio, and prompts."},
                {"✍️ Better bio", "Write a sharper, natural bio based on this dating profile."},
                {"💬 Opener idea", "Give me one great conversation opener based on this profile."}
            };
        } else if (pkgLow.contains("instagram") || pkgLow.contains("youtube") || pkgLow.contains("musically")) {
            quickItems = new String[][]{
                {"⬇️ Next Reel", "scroll reel"},
                {"📝 Summarize", "Summarize what's in this video/post clearly."},
                {"💡 Captions", "Give me a catchy caption and hook idea for this."},
                {"🧭 Guide me", "Explain what's happening on this screen and what to do next."}
            };
        } else {
            quickItems = new String[][]{
                {"🔍 Scan & analyze", "Scroll and analyze this screen and give me the key takeaways and next steps."},
                {"✉️ Draft email", "Draft a clean, ready-to-send email based on this screen."},
                {"📝 Summarize", "Summarize what is on this screen clearly."},
                {"🧭 Guide me", "Guide me step-by-step on what to do next on this screen."}
            };
        }
        for (String[] item : quickItems) {
            final String cmdText = item[1];
            TextView chip = pill(item[0], false);
            chip.setTextSize(11);
            chip.setPadding(dp(10), dp(4), dp(10), dp(4));
            chip.setOnClickListener(v -> handlePromptSend(cmdText));
            LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-2, dp(28));
            ql.rightMargin = dp(5);
            quickRow.addView(chip, ql);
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
        status.setSingleLine(true);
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
        customInput.setHint("Ask Riff anything…");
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
        int panelW = Math.min(dp(296), screenW - dp(20));
        panelLp = new WindowManager.LayoutParams(
            panelW, -2, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        );
        panelLp.gravity = Gravity.TOP | Gravity.START;
        computePanelPosition(panelW);
        panel.setAlpha(0f);
        panel.setScaleY(0.92f);
        wm.addView(panel, panelLp);
        panel.animate().alpha(1f).scaleY(1f).setDuration(180).setInterpolator(new android.view.animation.OvershootInterpolator(1.05f)).start();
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
        });
    }

    private void setStatus(String s) { ui.post(() -> { if (status != null) status.setText(s); }); }

    private void closePanel() {
        requestSeq++;
        if (pulseAnim != null) { pulseAnim.cancel(); pulseAnim = null; }
        if (panel != null) {
            try { wm.removeView(panel); } catch (Exception ignored) {}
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

    private void fetchFromApi(String mode, String text, List<String> images, String selectedTone, String selectedPackage, String selectedGoal, String custom, int seq) {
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
                .put("reference", userId + ":" + java.util.UUID.randomUUID().toString());
            if (images != null && !images.isEmpty()) {
                JSONArray imgArr = new JSONArray();
                for (String img : images) imgArr.put(img);
                body.put("images", imgArr);
            }
            c = (HttpURLConnection) new URL(base + "/api/reply").openConnection();
            c.setConnectTimeout(12000);
            c.setReadTimeout(60000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Authorization", "Bearer " + accessToken);
            try (OutputStream output = c.getOutputStream()) { output.write(body.toString().getBytes("UTF-8")); }
            InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
            if (in == null) throw new IOException("Empty reply response");
            String res;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                res = reader.lines().reduce("", (a, b) -> a + b);
            }
            JSONObject j = new JSONObject(res);
            if (j.has("error") && !j.isNull("error") && j.optJSONArray("suggestions") == null) {
                String error = j.getString("error");
                boolean noCredits = "NO_CREDITS".equals(j.optString("errorCode"));
                ui.post(() -> { if (seq == requestSeq && panel != null) { showLoading(false, null); setStatus(error); if (noCredits) notifyCreditEmpty(); } });
                return;
            }
            JSONArray s = j.getJSONArray("suggestions");
            int creditsLeft = j.optInt("creditsRemaining", -1);
            if ("assistant".equals(mode)) {
                ui.post(() -> showAssistantAnswer(s, creditsLeft, seq));
            } else {
                ui.post(() -> showReplySuggestions(s, creditsLeft, seq));
            }
        } catch (Exception e) {
            ui.post(() -> { if (seq == requestSeq && panel != null) { showLoading(false, null); setStatus("Network issue—no credit used. Try again."); } });
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void notifyCreditEmpty() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("riff_account", "Riffli account", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(this, 22, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "riff_account") : new Notification.Builder(this);
        nm.notify(22, builder.setSmallIcon(R.drawable.riff_bubble).setContentTitle("Riff needs a top-up").setContentText("Your credits are finished. Tap to add more—no subscription.").setAutoCancel(true).setContentIntent(open).build());
    }

    /** Mode 2: Renders ONE rich, adaptive best answer card (compact when short, scrollable when detailed). */
    private void showAssistantAnswer(JSONArray s, int creditsLeft, int seq) {
        if (panel == null || resultsBox == null || seq != requestSeq) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        JSONObject o = s.length() > 0 ? s.optJSONObject(0) : null;
        if (o == null) { setStatus("Couldn't generate an answer. Try again."); return; }

        String label = o.optString("label", "Riff Answer");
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

        TextView body = new TextView(this);
        body.setText(answerText);
        body.setTextSize(13);
        body.setLineSpacing(dp(2), 1.05f);
        body.setTextColor(Color.parseColor("#24212B"));
        card.addView(body);

        TextView copyBtn = pill("Copy answer", false);
        copyBtn.setTextSize(11);
        copyBtn.setPadding(dp(12), dp(4), dp(12), dp(4));
        copyBtn.setOnClickListener(v -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Riff", answerText));
            Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, dp(28));
        clp.topMargin = dp(8);
        clp.gravity = Gravity.END;
        card.addView(copyBtn, clp);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(-1, -2);
        cardLp.topMargin = dp(6);
        card.setAlpha(0f);
        card.setTranslationY(dp(8));
        resultsBox.addView(card, cardLp);
        card.animate().alpha(1f).translationY(0f).setDuration(200).start();

        if (resultsScroll != null) {
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            resultsScroll.setVisibility(View.VISIBLE);
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.36f);
            resultsScroll.post(() -> {
                if (resultsScroll != null && resultsScroll.getHeight() > maxH) {
                    resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, maxH));
                }
            });
        }
    }

    /** Mode 1: Renders 3 tailored chat/email reply cards to tap & insert. */
    private void showReplySuggestions(JSONArray s, int creditsLeft, int seq) {
        if (panel == null || resultsBox == null || seq != requestSeq) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        status.setText(creditsLeft >= 0 ? "Tap a reply to insert · " + creditsLeft + " credits left" : "Tap a reply to insert");
        String[] colors = {"#FFF0B8", "#E4DAFF", "#C3EEDC"};
        int count = Math.min(3, s.length());
        for (int i = 0; i < count; i++) {
            JSONObject o = s.optJSONObject(i);
            if (o == null) continue;
            final String text = o.optString("text");
            TextView card = new TextView(this);
            android.text.SpannableString sp = new android.text.SpannableString(o.optString("label").toUpperCase() + "\n" + text);
            int ll = o.optString("label").length();
            sp.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, ll, 0);
            sp.setSpan(new android.text.style.RelativeSizeSpan(.72f), 0, ll, 0);
            sp.setSpan(new android.text.style.ForegroundColorSpan(Color.parseColor("#77717D")), 0, ll, 0);
            card.setText(sp);
            card.setLineSpacing(dp(1), 1f);
            card.setTextColor(Color.parseColor("#24212B"));
            card.setTextSize(13);
            card.setPadding(dp(10), dp(7), dp(10), dp(7));
            GradientDrawable g = new GradientDrawable();
            g.setColor(Color.WHITE);
            g.setCornerRadius(dp(14));
            g.setStroke(dp(2), Color.parseColor(colors[i % 3]));
            card.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(6);
            card.setOnClickListener(v -> pick(text));
            card.setAlpha(0);
            card.setTranslationY(dp(10));
            resultsBox.addView(card, lp);
            card.animate().alpha(1).translationY(0).setStartDelay(i * 65L).setDuration(220).setInterpolator(new android.view.animation.OvershootInterpolator());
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
        }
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
        if (Build.VERSION.SDK_INT >= 26) ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(VibrationEffect.createOneShot(20, 120));
        closePanel();
    }

    @Override public void onDestroy() {
        running = false;
        activeInstance = null;
        ui.removeCallbacks(pendingHide);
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
