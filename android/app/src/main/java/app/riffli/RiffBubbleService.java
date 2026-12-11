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
 * Floating Riff assistant with 2 auto-switching modes:
 * 1) Reply mode (Chat apps with message box) -> 3 send-ready replies.
 * 2) Assistant mode (Gallery, Dating profiles, Reels, Chrome, etc.) -> prompt chat + Send button + visual deep-scroll scan -> 1 best answer.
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
    private String goal = "Reply to a message";
    private EditText customInput;
    private TextView sendBtn;
    private TextView tabReply;
    private TextView tabAssistant;
    private HorizontalScrollView toneBar;
    private HorizontalScrollView quickBar;
    private ScrollView resultsScroll;
    private WindowManager wm;
    private ImageView bubble;
    private LinearLayout panel;
    private LinearLayout resultsBox;
    private LinearLayout loadingRow;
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
        SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
        if (apiBase != null && apiBase.startsWith("https://")) {
            pref.edit().putString("apiBase", apiBase).apply();
        } else {
            apiBase = pref.getString("apiBase", DEFAULT_API_BASE);
        }
        if (accessToken == null || accessToken.isEmpty()) accessToken = pref.getString("accessToken", "");
        if (userId == null || userId.isEmpty()) userId = pref.getString("userId", "");
        startForegroundNote();
        boolean startVisible = intent != null && intent.getBooleanExtra("visible", false);
        if (bubble == null && Settings.canDrawOverlays(this)) showBubble(startVisible);
        else if (startVisible) applyBubbleVisibility(true);
        running = true;
        return START_STICKY;
    }

    private void startForegroundNote() {
        String ch = "riff";
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(ch, "Riff bubble", NotificationManager.IMPORTANCE_MIN));
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, RiffBubbleService.class).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, ch).setSmallIcon(R.drawable.riff_bubble)
            .setContentTitle("Riff is ready").setContentText("Tap the bubble on any app for replies or screen help")
            .addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build();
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
        bubble.setImageResource(R.drawable.riff_bubble_img);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.parseColor("#FAF3E3"));
        ring.setStroke(dp(1), Color.parseColor("#F1DEC6"));
        bubble.setBackground(ring);
        bubble.setPadding(dp(2), dp(2), dp(2), dp(2));
        bubble.setElevation(dp(8));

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
                            // Keep bubble exactly wherever the user placed it (center, top, bottom, or sides).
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
        openPanel();
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showLoading(false, null);
            setStatus("Open Riffli and sign in with Google first.");
            return;
        }
        if ("reply".equals(activeMode)) {
            if (lastCapturedChat.trim().isEmpty()) {
                showLoading(false, null);
                setStatus("No chat messages detected. Switch to Assistant or type below.");
                return;
            }
            triggerReplyGeneration(lastCapturedChat);
        } else {
            // Assistant mode: never waste credits auto-generating 3 chat replies on Gallery/Reels/Profiles!
            showLoading(false, null);
            setStatus("Ask anything about this screen · 1 credit per send");
        }
    }

    private void switchMode(String nextMode) {
        if (nextMode.equals(activeMode)) return;
        activeMode = nextMode;
        styleModeTabs();
        if (resultsBox != null) resultsBox.removeAllViews();
        showLoading(false, null);
        if ("reply".equals(activeMode)) {
            if (toneBar != null) toneBar.setVisibility(View.VISIBLE);
            if (quickBar != null) quickBar.setVisibility(View.GONE);
            RiffAccessibilityService a = RiffAccessibilityService.instance;
            String chat = a != null ? a.readVisibleChat() : "";
            lastCapturedChat = chat;
            if (!chat.trim().isEmpty()) {
                triggerReplyGeneration(chat);
            } else {
                setStatus("Open a chat conversation, or switch to Assistant.");
            }
        } else {
            if (toneBar != null) toneBar.setVisibility(View.GONE);
            if (quickBar != null) quickBar.setVisibility(View.VISIBLE);
            setStatus("Ask anything about this screen · 1 credit per send");
        }
    }

    private void styleModeTabs() {
        if (tabReply == null || tabAssistant == null) return;
        boolean isReply = "reply".equals(activeMode);
        styleTab(tabReply, isReply);
        styleTab(tabAssistant, !isReply);
    }

    private void styleTab(TextView tab, boolean active) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(16));
        if (active) {
            g.setColor(Color.parseColor("#FF6B35"));
            tab.setTextColor(Color.WHITE);
        } else {
            g.setColor(Color.TRANSPARENT);
            tab.setTextColor(Color.parseColor("#6B6472"));
        }
        tab.setBackground(g);
    }

    private boolean shouldDeepScroll(String prompt, String pkg) {
        String p = (prompt == null ? "" : prompt).toLowerCase(Locale.ROOT);
        String pk = (pkg == null ? "" : pkg).toLowerCase(Locale.ROOT);
        return p.contains("scroll") || p.contains("delete") || p.contains("clean")
            || p.contains("duplicate") || p.contains("gallery") || p.contains("photo")
            || p.contains("image") || p.contains("profile") || p.contains("dating")
            || p.contains("reel") || p.contains("feed") || p.contains("scan")
            || p.contains("analyze") || p.contains("analysis") || p.contains("review")
            || pk.contains("gallery") || pk.contains("photos") || pk.contains("tinder")
            || pk.contains("bumble") || pk.contains("hinge");
    }

    private void triggerReplyGeneration(String chat) {
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        String current = reader == null ? "" : reader.readVisibleChat();
        if (!current.isEmpty()) {
            chat = current;
            lastCapturedChat = current;
        } else if (chat == null || chat.trim().isEmpty()) {
            showLoading(false, null);
            setStatus("No readable chat here. Tap again when a chat is open.");
            return;
        }
        final int seq = ++requestSeq;
        if (resultsBox != null) resultsBox.removeAllViews();
        setStatus("Last message: \"" + lastLine(chat) + "\"");
        showLoading(true, "Reading the vibe…");
        final String c = chat;
        final String selectedTone = tone;
        final String selectedPackage = capturedPackage;
        new Thread(() -> fetchFromApi("reply", c, null, selectedTone, selectedPackage, "Reply to a message", "", seq)).start();
    }

    private void triggerAssistantCommand(String command) {
        final String cmd = command == null ? "" : command.trim();
        if (cmd.isEmpty()) {
            Toast.makeText(this, "Type a command or tap a quick action", Toast.LENGTH_SHORT).show();
            return;
        }
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showLoading(false, null);
            setStatus("Open Riffli and sign in with Google first.");
            return;
        }
        // Switch panel to Assistant mode so user gets 1 rich direct answer (never 3 chat replies).
        if (!"assistant".equals(activeMode)) {
            activeMode = "assistant";
            styleModeTabs();
            if (toneBar != null) toneBar.setVisibility(View.GONE);
            if (quickBar != null) quickBar.setVisibility(View.VISIBLE);
        }
        hideKeyboardAndUnfocus();
        final int seq = ++requestSeq;
        if (resultsBox != null) resultsBox.removeAllViews();
        final String selectedPackage = RiffAccessibilityService.lastPackage.isEmpty() ? capturedPackage : RiffAccessibilityService.lastPackage;
        final boolean doScroll = shouldDeepScroll(cmd, selectedPackage);
        setStatus("\"" + (cmd.length() > 38 ? cmd.substring(0, 38) + "…" : cmd) + "\"");
        showLoading(true, doScroll ? "Scanning & scrolling screen…" : "Analyzing screen…");

        new Thread(() -> {
            // Briefly hide overlay so AccessibilityService.takeScreenshot captures a clean, unobstructed screen.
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

        // Header: Riff icon + 2-mode segmented toggle + close button
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView face = new ImageView(this);
        face.setImageResource(R.drawable.riff_thinking);
        head.addView(face, new LinearLayout.LayoutParams(dp(24), dp(24)));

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
        styleModeTabs();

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

        // Mode 1 controls: Tone bar (visible in Reply mode)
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
                if (!lastCapturedChat.trim().isEmpty()) triggerReplyGeneration(lastCapturedChat);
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

        // Mode 2 controls: Contextual quick command chips (visible in Assistant mode)
        quickBar = new HorizontalScrollView(this);
        quickBar.setHorizontalScrollBarEnabled(false);
        LinearLayout quickRow = new LinearLayout(this);
        String pkgLow = capturedPackage == null ? "" : capturedPackage.toLowerCase(Locale.ROOT);
        String[][] quickItems;
        if (pkgLow.contains("gallery") || pkgLow.contains("photos")) {
            quickItems = new String[][]{
                {"🧹 What to delete?", "Scan my gallery screen and tell me which duplicate, blurry, or clutter photos/screenshots I should delete."},
                {"✨ Best photo", "Look at these photos and tell me which one looks best and why."},
                {"🔍 Scan & organize", "Analyze these photos and suggest how to clean up and organize them."}
            };
        } else if (pkgLow.contains("tinder") || pkgLow.contains("bumble") || pkgLow.contains("hinge")) {
            quickItems = new String[][]{
                {"💘 Review profile", "Scroll and analyze this entire dating profile. Give me specific tips to improve photos, bio, and prompts."},
                {"✍️ Better bio", "Rewrite a stronger, natural bio based on this dating profile."},
                {"💬 Opener idea", "Give me one great conversation opener based on this profile."}
            };
        } else {
            quickItems = new String[][]{
                {"🔍 Scan & analyze", "Scroll and analyze this screen and give me the most useful takeaways and next steps."},
                {"📝 Summarize", "Summarize what is on this screen clearly."},
                {"💡 Captions", "Give me the best caption and hook idea for what's on this screen."},
                {"🧭 Guide me", "Guide me step-by-step on what to do next on this screen."}
            };
        }
        for (String[] item : quickItems) {
            final String cmdText = item[1];
            TextView chip = pill(item[0], false);
            chip.setTextSize(11);
            chip.setPadding(dp(10), dp(4), dp(10), dp(4));
            chip.setOnClickListener(v -> triggerAssistantCommand(cmdText));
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
        lt.setText("  Crafting reply…");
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

        // Scrollable results area (caps height cleanly for long Assistant answers)
        resultsScroll = new ScrollView(this);
        resultsScroll.setVerticalScrollBarEnabled(true);
        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        resultsScroll.addView(resultsBox, new ScrollView.LayoutParams(-1, -2));
        panel.addView(resultsScroll, new LinearLayout.LayoutParams(-1, -2));

        // Bottom prompt row: EditText + dedicated Send (➤) button!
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
                triggerAssistantCommand(cmd);
            }
            return true;
        });

        sendBtn = new TextView(this);
        sendBtn.setText("➤");
        sendBtn.setGravity(Gravity.CENTER);
        sendBtn.setTextSize(15);
        sendBtn.setTextColor(Color.WHITE);
        GradientDrawable sendBg = new GradientDrawable();
        sendBg.setColor(Color.parseColor("#FF6B35"));
        sendBg.setCornerRadius(dp(14));
        sendBtn.setBackground(sendBg);
        sendBtn.setOnClickListener(v -> {
            String cmd = customInput == null ? "" : customInput.getText().toString().trim();
            if (!cmd.isEmpty()) {
                customInput.setText("");
                triggerAssistantCommand(cmd);
            } else {
                Toast.makeText(this, "Type a question or command first", Toast.LENGTH_SHORT).show();
            }
        });

        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, dp(38), 1f);
        inputRow.addView(customInput, ilp);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(40), dp(38));
        slp.leftMargin = dp(6);
        inputRow.addView(sendBtn, slp);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(8);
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
        if (y > screenH - dp(300)) {
            y = Math.max(dp(48), by - dp(260));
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

    private String lastLine(String chat) {
        int idx = chat.lastIndexOf("LAST_INCOMING_MESSAGE:");
        String l = idx >= 0 ? chat.substring(idx + "LAST_INCOMING_MESSAGE:".length()).trim() : chat.trim();
        String[] lines = l.split("\\n+");
        l = lines.length > 0 ? lines[lines.length - 1].trim() : l;
        return l.length() > 32 ? l.substring(0, 32) + "…" : l;
    }

    /** Mode 2: Renders ONE rich, direct best answer card with Copy button and credits left. */
    private void showAssistantAnswer(JSONArray s, int creditsLeft, int seq) {
        if (panel == null || resultsBox == null || seq != requestSeq) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        JSONObject o = s.length() > 0 ? s.optJSONObject(0) : null;
        if (o == null) { setStatus("Couldn't generate an answer. Try again."); return; }

        String label = o.optString("label", "Riff Answer");
        final String answerText = o.optString("text", "");
        status.setText(creditsLeft >= 0 ? label + " · " + creditsLeft + " credits left" : label);

        if (resultsScroll != null) {
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.36f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
            resultsScroll.setLayoutParams(slp);
            resultsScroll.post(() -> {
                if (resultsScroll != null && resultsScroll.getHeight() > maxH) {
                    resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, maxH));
                }
            });
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(2), Color.parseColor("#FFC184"));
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
    }

    /** Mode 1: Renders 3 tailored chat reply cards to tap & insert. */
    private void showReplySuggestions(JSONArray s, int creditsLeft, int seq) {
        if (panel == null || resultsBox == null || seq != requestSeq) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        if (resultsScroll != null) {
            resultsScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        }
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
        again.setOnClickListener(v -> { if (!lastCapturedChat.trim().isEmpty()) triggerReplyGeneration(lastCapturedChat); });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, dp(32));
        al.topMargin = dp(7);
        resultsBox.addView(again, al);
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
        closePanel();
        if (bubble != null) {
            try { wm.removeView(bubble); } catch (Exception ignored) {}
            bubble = null;
        }
        super.onDestroy();
    }
}
