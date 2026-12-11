package app.riffli;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;

/** User-started floating Riff bubble. Tap = read visible chat, get 3 replies, tap one to insert it. */
public class RiffBubbleService extends Service {
    public static boolean running = false;
    private static RiffBubbleService activeInstance = null;
    public static final String DEFAULT_API_BASE = "https://rifflix.lovable.app";
    public static String apiBase = DEFAULT_API_BASE;
    public static String tone = "Auto";
    public static String language = "Auto";
    public static String accessToken = "";
    public static String userId = "";
    private String goal = "Reply to a message";
    private EditText customInput;
    private WindowManager wm;
    private ImageView bubble;
    private LinearLayout panel;
    private LinearLayout resultsBox;
    private LinearLayout loadingRow;
    private android.animation.ObjectAnimator pulseAnim;
    private TextView status;
    private WindowManager.LayoutParams bp;
    private WindowManager.LayoutParams panelLp;
    private int requestSeq = 0;
    private String lastCapturedChat = "";
    private String capturedPackage = "";
    private final Handler ui = new Handler(Looper.getMainLooper());

    public static void setChatVisible(Context ctx, boolean visible) {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        // Debounce hides: chat screens fire many transient events; hiding instantly made the bubble blink.
        svc.ui.post(() -> {
            if (visible) {
                svc.ui.removeCallbacks(svc.pendingHide);
                svc.visibility.show();
                svc.applyBubbleVisibility(true);
            } else if (svc.visibility.shouldScheduleHide()) {
                svc.ui.postDelayed(svc.pendingHide, 1400);
            }
        });
    }
    public static void hideNow(Context ctx) {
        RiffBubbleService svc = activeInstance;
        if (svc == null) return;
        svc.ui.removeCallbacks(svc.pendingHide);
        svc.ui.post(() -> { svc.visibility.show(); svc.applyBubbleVisibility(false); });
    }
    private final BubbleVisibility visibility = new BubbleVisibility();
    private final Runnable pendingHide = () -> { visibility.hidden(); applyBubbleVisibility(false); };

    private void applyBubbleVisibility(boolean visible) {
        if (bubble == null) return;
        if (visible) {
            if (bubble.getVisibility() != View.VISIBLE) {
                bubble.setVisibility(View.VISIBLE);
                bubble.setScaleX(0.6f); bubble.setScaleY(0.6f); bubble.setAlpha(0f);
                bubble.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220)
                    .setInterpolator(new android.view.animation.OvershootInterpolator()).start();
            }
        } else {
            closePanel();
            bubble.setVisibility(View.GONE);
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && "STOP".equals(intent.getAction())) { getSharedPreferences("riff", MODE_PRIVATE).edit().putBoolean("bubbleEnabled", false).apply(); stopSelf(); return START_NOT_STICKY; }
        activeInstance = this;
        android.content.SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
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
            .setContentTitle("Riff is ready").setContentText("Tap the bubble on any chat for reply ideas")
            .addAction(new Notification.Action.Builder(null, "Stop", stop).build()).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(7, n);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int overlayType() { return Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE; }

    private void showBubble(boolean startVisible) {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        bubble = new ImageView(this);
        bubble.setImageResource(R.drawable.riff_bubble_img);
        GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setColor(Color.parseColor("#FAF3E3"));
        bubble.setBackground(ring); bubble.setPadding(dp(1), dp(1), dp(1), dp(1));
        bubble.setElevation(dp(8));
        // gentle idle "breathing"
        android.animation.ObjectAnimator br = android.animation.ObjectAnimator.ofPropertyValuesHolder(bubble,
            android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.05f), android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, .96f));
        br.setDuration(1600); br.setRepeatCount(-1); br.setRepeatMode(android.animation.ValueAnimator.REVERSE); br.start();
        int size = dp(46);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        bp = new WindowManager.LayoutParams(size, size, overlayType(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        bp.gravity = Gravity.TOP | Gravity.START; bp.x = ChatSnapshot.initialX(screenW, size); bp.y = dp(12);
        bubble.setVisibility(startVisible ? View.VISIBLE : View.GONE);
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy; boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); ox = bp.x; oy = bp.y; moved = false; v.animate().scaleX(.9f).scaleY(.9f).setDuration(90); return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getRawX() - sx) + Math.abs(e.getRawY() - sy) > dp(8)) moved = true;
                        int sw = getResources().getDisplayMetrics().widthPixels;
                        int sh = getResources().getDisplayMetrics().heightPixels;
                        bp.x = Math.max(dp(4), Math.min(sw - size - dp(4), ox + (int) (e.getRawX() - sx)));
                        bp.y = Math.max(dp(8), Math.min(sh - size - dp(48), oy + (int) (e.getRawY() - sy)));
                        wm.updateViewLayout(bubble, bp);
                        repositionPanelUnderBubble();
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.animate().scaleX(1).scaleY(1).setDuration(160).setInterpolator(new android.view.animation.OvershootInterpolator());
                        if (!moved) onBubbleTap();
                        return true;
                }
                return false;
            }
        });
        wm.addView(bubble, bp);
    }

    private void showTip() {
        LinearLayout tip = new LinearLayout(this); tip.setOrientation(LinearLayout.VERTICAL); tip.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = dp(18); tip.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(Color.parseColor("#FAF8F2")); bg.setCornerRadius(dp(26)); bg.setStroke(dp(1), Color.parseColor("#E9E4DD"));
        tip.setBackground(bg); tip.setElevation(dp(14));
        TextView t = new TextView(this); t.setText("Open any chat and tap me.\nI'll suggest what to say!"); t.setGravity(Gravity.CENTER); t.setTextSize(16); t.setTypeface(Typeface.DEFAULT_BOLD); t.setTextColor(Color.parseColor("#24212B"));
        tip.addView(t);
        TextView ok = pill("Got it", true); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48)); lp.topMargin = dp(14);
        tip.addView(ok, lp);
        WindowManager.LayoutParams wl = new WindowManager.LayoutParams(dp(280), -2, overlayType(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        wl.gravity = Gravity.TOP | Gravity.START; wl.x = dp(16); wl.y = bp.y + dp(70);
        ok.setOnClickListener(v -> wm.removeView(tip));
        tip.setScaleX(.8f); tip.setScaleY(.8f); tip.setAlpha(0);
        wm.addView(tip, wl);
        tip.animate().scaleX(1).scaleY(1).alpha(1).setDuration(320).setInterpolator(new android.view.animation.OvershootInterpolator());
    }

    /** BrainPal-style tactile pill button. */
    private TextView pill(String text, boolean primary) {
        TextView b = new TextView(this); b.setText(text); b.setGravity(Gravity.CENTER); b.setTypeface(Typeface.DEFAULT_BOLD); b.setTextSize(15);
        b.setTextColor(Color.parseColor(primary ? "#3A2410" : "#24212B")); b.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable g = primary ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#FFF0B8"), Color.parseColor("#FFC184")}) : new GradientDrawable();
        if (!primary) g.setColor(Color.parseColor("#F1EEE7"));
        g.setCornerRadius(dp(40)); b.setBackground(g);
        b.setOnTouchListener((v, e) -> { if (e.getAction() == MotionEvent.ACTION_DOWN) v.animate().scaleX(.95f).scaleY(.95f).setDuration(80); else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) v.animate().scaleX(1).scaleY(1).setDuration(160); return false; });
        return b;
    }

    private void onBubbleTap() {
        if (panel != null) { closePanel(); return; }
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        String chat = a != null ? a.readVisibleChat() : "";
        lastCapturedChat = chat;
        capturedPackage = RiffAccessibilityService.lastPackage;
        openPanel();
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showLoading(false, null);
            setStatus("Open Riffli and sign in with Google first.");
            return;
        }
        if (chat.trim().isEmpty()) {
            showLoading(false, null);
            setStatus("No readable text here. Open a chat or article and tap again.");
            return;
        }
        triggerGeneration(chat);
    }

    private void triggerGeneration(String chat) {
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        String current = reader == null ? "" : reader.readVisibleChat();
        if (current.isEmpty() || !capturedPackage.equals(RiffAccessibilityService.lastPackage)) {
            closePanel(); return;
        }
        chat = current;
        lastCapturedChat = current;
        final int seq = ++requestSeq;
        if (resultsBox != null) resultsBox.removeAllViews();
        String preview = lastLine(chat);
        setStatus(goal.equals("Reply to a message") ? "Last message: \"" + preview + "\"" : goal + " · 1 credit");
        showLoading(true, goal.equals("Reply to a message") ? "Reading the vibe…" : "Working on it…");
        final String c = chat;
        final String selectedTone = tone;
        final String selectedPackage = capturedPackage;
        final String selectedGoal = goal;
        final String custom = customInput == null ? "" : customInput.getText().toString().trim();
        final boolean scan = isScanGoal(selectedGoal);
        if (scan) showLoading(true, "Scrolling & reading…");
        new Thread(() -> { RiffAccessibilityService r = RiffAccessibilityService.instance; String payload = scan && r != null ? r.scrollAndRead(4) : c; fetchReplies(payload.isEmpty() ? c : payload, selectedTone, selectedPackage, selectedGoal, custom, seq); }).start();
    }

    private void openPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int p = dp(11); panel.setPadding(p, dp(9), p, dp(10));
        GradientDrawable bg = new GradientDrawable(); bg.setColor(Color.parseColor("#FAF8F2")); bg.setCornerRadius(dp(20)); bg.setStroke(dp(1), Color.parseColor("#E9E4DD"));
        panel.setBackground(bg); panel.setElevation(dp(12));

        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView face = new ImageView(this); face.setImageResource(R.drawable.riff_thinking);
        head.addView(face, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView t = new TextView(this); t.setText("  Riff"); t.setTextSize(14); t.setTypeface(Typeface.DEFAULT_BOLD); t.setTextColor(Color.parseColor("#24212B"));
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = new TextView(this); x.setText("✕"); x.setTextSize(14); x.setTextColor(Color.parseColor("#77717D")); x.setPadding(dp(10), 0, dp(2), 0); x.setOnClickListener(v -> closePanel());
        head.addView(x); panel.addView(head);

        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tones = new LinearLayout(this);
        final java.util.List<TextView> toneViews = new java.util.ArrayList<>();
        final String[] toneList = new String[]{"Auto", "Natural", "Funny", "Confident", "Polite", "Pro"};
        for (String tn : toneList) {
            TextView c = pill(tn, tn.equals(tone)); c.setTextSize(11); c.setPadding(dp(10), dp(4), dp(10), dp(4));
            toneViews.add(c);
            c.setOnClickListener(v -> {
                tone = tn;
                for (int i = 0; i < toneList.length; i++) styleTonePill(toneViews.get(i), toneList[i].equals(tone));
                if (!lastCapturedChat.trim().isEmpty()) triggerGeneration(lastCapturedChat);
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, dp(28)); l.rightMargin = dp(5); tones.addView(c, l);
        }
        hs.addView(tones); LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2); hl.topMargin = dp(7); panel.addView(hs, hl);

        android.widget.HorizontalScrollView actionsScroll = new android.widget.HorizontalScrollView(this); actionsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(this);
        final String[] modes = new String[]{"Reply", "Meaning", "Summary", "Guide", "Scan & scroll", "Captions", "Profile tips", "Photo cleanup"};
        final String[] modeGoals = new String[]{"Reply to a message", "Understand the message", "Summarize this screen", "Guide me", "Scan this feed", "Caption & title ideas", "Improve my dating profile", "Find photos to clean up"};
        for (int i = 0; i < modes.length; i++) {
            final int index = i; TextView action = pill(modes[i], false); action.setTextSize(11); action.setPadding(dp(9), dp(3), dp(9), dp(3));
            action.setOnClickListener(v -> { goal = modeGoals[index]; if (!lastCapturedChat.trim().isEmpty()) triggerGeneration(lastCapturedChat); });
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-2, dp(27)); al.rightMargin = dp(4); actions.addView(action, al);
        }
        actionsScroll.addView(actions); LinearLayout.LayoutParams asl = new LinearLayout.LayoutParams(-1, -2); asl.topMargin = dp(4); panel.addView(actionsScroll, asl);

        // Compact animated generating indicator right below the controls
        loadingRow = new LinearLayout(this);
        loadingRow.setOrientation(LinearLayout.HORIZONTAL);
        loadingRow.setGravity(Gravity.CENTER_VERTICAL);
        loadingRow.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable lbg = new GradientDrawable(); lbg.setColor(Color.parseColor("#FFF4E6")); lbg.setCornerRadius(dp(12));
        loadingRow.setBackground(lbg);
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        pb.setIndeterminate(true);
        loadingRow.addView(pb, new LinearLayout.LayoutParams(dp(16), dp(16)));
        TextView lt = new TextView(this); lt.setTag("loadText"); lt.setText("  Crafting reply…"); lt.setTextSize(11); lt.setTypeface(Typeface.DEFAULT_BOLD); lt.setTextColor(Color.parseColor("#C2410C"));
        loadingRow.addView(lt);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, -2); llp.topMargin = dp(6);
        loadingRow.setVisibility(View.GONE);
        panel.addView(loadingRow, llp);

        status = new TextView(this); status.setTextSize(11); status.setTextColor(Color.parseColor("#77717D")); status.setPadding(0, dp(5), 0, dp(2)); status.setSingleLine(true); status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        panel.addView(status);

        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        panel.addView(resultsBox, new LinearLayout.LayoutParams(-1, -2));

        customInput = new EditText(this); customInput.setHint("Ask Riff anything…"); customInput.setTextSize(12); customInput.setSingleLine(true);
        customInput.setPadding(dp(9), 0, dp(9), 0); GradientDrawable inputBg = new GradientDrawable(); inputBg.setColor(Color.WHITE); inputBg.setCornerRadius(dp(12)); inputBg.setStroke(dp(1), Color.parseColor("#E9E4DD")); customInput.setBackground(inputBg);
        customInput.setOnEditorActionListener((v, actionId, event) -> { goal = "Ask anything"; triggerGeneration(lastCapturedChat); return true; });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, dp(36)); clp.topMargin = dp(6); panel.addView(customInput, clp);

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int panelW = Math.min(dp(272), screenW - dp(24));
        panelLp = new WindowManager.LayoutParams(panelW, -2, overlayType(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        panelLp.gravity = Gravity.TOP | Gravity.START;
        computePanelPosition(panelW);
        panel.setAlpha(0f); panel.setScaleY(0.92f);
        wm.addView(panel, panelLp);
        panel.animate().alpha(1f).scaleY(1f).setDuration(200).setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
    }

    private void styleTonePill(TextView b, boolean primary) {
        b.setTextColor(Color.parseColor(primary ? "#3A2410" : "#24212B"));
        GradientDrawable g = primary ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#FFF0B8"), Color.parseColor("#FFC184")}) : new GradientDrawable();
        if (!primary) g.setColor(Color.parseColor("#F1EEE7"));
        g.setCornerRadius(dp(40)); b.setBackground(g);
    }

    private void computePanelPosition(int panelW) {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int bx = bp != null ? bp.x : ChatSnapshot.initialX(screenW, dp(46));
        int by = bp != null ? bp.y : dp(12);
        int x = bx + dp(23) - panelW / 2;
        x = Math.max(dp(10), Math.min(screenW - panelW - dp(10), x));
        int y = by + dp(52);
        if (y > screenH - dp(250)) {
            y = Math.max(dp(36), by - dp(230));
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
                pulseAnim.setDuration(550); pulseAnim.setRepeatCount(-1); pulseAnim.setRepeatMode(android.animation.ValueAnimator.REVERSE);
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
            panel = null; resultsBox = null; loadingRow = null; status = null; panelLp = null; customInput = null;
        }
    }

    private void fetchReplies(String chat, String selectedTone, String selectedPackage, String selectedGoal, String custom, int seq) {
        String base = (apiBase != null && apiBase.startsWith("https://")) ? apiBase : DEFAULT_API_BASE;
        HttpURLConnection c = null;
        try {
            JSONObject body = new JSONObject().put("text", chat).put("tone", selectedTone).put("language", language)
                .put("platform", selectedPackage).put("goal", selectedGoal).put("custom", custom)
                .put("reference", userId + ":" + java.util.UUID.randomUUID().toString());
            c = (HttpURLConnection) new URL(base + "/api/reply").openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(45000);
            c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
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
            ui.post(() -> showSuggestions(s, false, seq));
        } catch (Exception e) {
            ui.post(() -> { if (seq == requestSeq && panel != null) { showLoading(false, null); setStatus("Network issue—no credit used. Tap New ideas to retry."); } });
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

    /** Real-chat-aware offline quick replies when internet is unavailable. */
    private JSONArray buildOfflineReplies(String chat) {
        int targetIndex = chat.lastIndexOf("LAST_INCOMING_MESSAGE:");
        if (targetIndex >= 0) chat = chat.substring(targetIndex + "LAST_INCOMING_MESSAGE:".length()).trim();
        String lower = chat.toLowerCase();
        boolean hinglish = lower.matches(".*\\b(kya|hai|haan|nahi|kal|aaj|bhai|yaar|theek|kar|raha|rahi|milte|plan|chal|baat)\\b.*");
        boolean isQuestion = chat.contains("?") || lower.contains("kya") || lower.contains("when") || lower.contains("where") || lower.contains("plan");
        boolean isSorry = lower.contains("sorry") || lower.contains("maaf") || lower.contains("late");
        JSONArray arr = new JSONArray();
        try {
            if (hinglish) {
                if (isSorry) {
                    arr.put(new JSONObject().put("label", "Offline · Chill").put("text", "Arre koi baat nahi, sab theek hai! Jab free ho tab baat karte hain."));
                    arr.put(new JSONObject().put("label", "Offline · Warm").put("text", "No worries yaar, tension mat lo. Baad mein aram se milte hain."));
                    arr.put(new JSONObject().put("label", "Offline · Short").put("text", "Koi nahi, all good!"));
                } else if (isQuestion) {
                    arr.put(new JSONObject().put("label", "Offline · Natural").put("text", "Haan bilkul! Tum batao kitne baje aur kahan suit karega?"));
                    arr.put(new JSONObject().put("label", "Offline · Chill").put("text", "Abhi thoda busy hu, thodi der mein pakka batata hu!"));
                    arr.put(new JSONObject().put("label", "Offline · Fun").put("text", "Scene set hai! Bas time bata do, main ready hu."));
                } else {
                    arr.put(new JSONObject().put("label", "Offline · Natural").put("text", "Haan bilkul, sahi bola! Aur batao kya chal raha hai?"));
                    arr.put(new JSONObject().put("label", "Offline · Warm").put("text", "Haha nice! Achha laga sun ke, baat karte hain."));
                    arr.put(new JSONObject().put("label", "Offline · Short").put("text", "Done hai, milte hain!"));
                }
            } else {
                if (isSorry) {
                    arr.put(new JSONObject().put("label", "Offline · Warm").put("text", "No worries at all! Totally understand, catch up whenever you're free."));
                    arr.put(new JSONObject().put("label", "Offline · Short").put("text", "All good, don't stress about it!"));
                    arr.put(new JSONObject().put("label", "Offline · Friendly").put("text", "Happens to the best of us — we're good!"));
                } else if (isQuestion) {
                    arr.put(new JSONObject().put("label", "Offline · Natural").put("text", "Sounds good to me! What time works best for you?"));
                    arr.put(new JSONObject().put("label", "Offline · Quick").put("text", "Give me a few minutes and I'll get back to you properly."));
                    arr.put(new JSONObject().put("label", "Offline · Playful").put("text", "I'm in! Tell me the plan and I'll be there."));
                } else {
                    arr.put(new JSONObject().put("label", "Offline · Natural").put("text", "Love that! Tell me more when you get a minute."));
                    arr.put(new JSONObject().put("label", "Offline · Short").put("text", "Sounds great, thanks for letting me know!"));
                    arr.put(new JSONObject().put("label", "Offline · Friendly").put("text", "Haha totally agree with you on that one."));
                }
            }
        } catch (Exception ignored) {}
        return arr;
    }

    private void showSuggestions(JSONArray s, boolean offline, int seq) {
        if (panel == null || resultsBox == null || seq != requestSeq) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        status.setText(offline ? "Offline · tap to add" : "Tap a reply to insert");
        String[] colors = {"#FFF0B8", "#E4DAFF", "#C3EEDC"};
        int count = Math.min(3, s.length());
        for (int i = 0; i < count; i++) {
            JSONObject o = s.optJSONObject(i); if (o == null) continue;
            final String text = o.optString("text");
            TextView card = new TextView(this);
            android.text.SpannableString sp = new android.text.SpannableString(o.optString("label").toUpperCase() + "\n" + text);
            int ll = o.optString("label").length();
            sp.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, ll, 0);
            sp.setSpan(new android.text.style.RelativeSizeSpan(.72f), 0, ll, 0);
            sp.setSpan(new android.text.style.ForegroundColorSpan(Color.parseColor("#77717D")), 0, ll, 0);
            card.setText(sp); card.setLineSpacing(dp(1), 1f);
            card.setTextColor(Color.parseColor("#24212B")); card.setTextSize(13); card.setPadding(dp(10), dp(7), dp(10), dp(7));
            GradientDrawable g = new GradientDrawable(); g.setColor(Color.WHITE); g.setCornerRadius(dp(14)); g.setStroke(dp(2), Color.parseColor(colors[i % 3]));
            card.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(6);
            card.setOnClickListener(v -> pick(text));
            card.setAlpha(0); card.setTranslationY(dp(10));
            resultsBox.addView(card, lp);
            card.animate().alpha(1).translationY(0).setStartDelay(i * 65L).setDuration(220).setInterpolator(new android.view.animation.OvershootInterpolator());
        }
        TextView again = pill("↻  Regenerate · 1 credit", false); again.setTextSize(12); again.setPadding(dp(10), dp(4), dp(10), dp(4));
        again.setOnClickListener(v -> { if (!lastCapturedChat.trim().isEmpty()) triggerGeneration(lastCapturedChat); });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, dp(32)); al.topMargin = dp(7);
        resultsBox.addView(again, al);
    }

    private static boolean isScanGoal(String g) { return g.equals("Scan this feed") || g.equals("Caption & title ideas") || g.equals("Improve my dating profile") || g.equals("Find photos to clean up"); }

    private void pick(String text) {
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        if (isScanGoal(goal)) { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Riff", text)); Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show(); return; }
        if (a == null || !capturedPackage.equals(RiffAccessibilityService.lastPackage)
                || !lastCapturedChat.equals(a.readVisibleChat())) {
            Toast.makeText(this, "Chat changed — tap Riff for a fresh reply", Toast.LENGTH_SHORT).show();
            closePanel(); return;
        }
        boolean ok = a != null && a.insertIntoMessageBox(text);
        if (!ok) {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Riff", text));
            Toast.makeText(this, "Copied! Paste it in the chat.", Toast.LENGTH_SHORT).show();
        } else Toast.makeText(this, "Added — tap Send when ready", Toast.LENGTH_SHORT).show();
        if (Build.VERSION.SDK_INT >= 26) ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(VibrationEffect.createOneShot(20, 120));
        closePanel();
    }

    @Override public void onDestroy() {
        running = false; activeInstance = null; closePanel();
        if (bubble != null) { wm.removeView(bubble); bubble = null; }
        super.onDestroy();
    }
}
