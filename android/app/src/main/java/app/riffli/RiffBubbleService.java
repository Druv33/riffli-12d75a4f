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
    public static String apiBase = "";
    public static String tone = "Natural";
    public static String language = "Auto";
    private WindowManager wm;
    private ImageView bubble;
    private LinearLayout panel;
    private WindowManager.LayoutParams bp;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent != null && "STOP".equals(intent.getAction())) { stopSelf(); return START_NOT_STICKY; }
        startForegroundNote();
        if (bubble == null && Settings.canDrawOverlays(this)) showBubble();
        running = true;
        return START_NOT_STICKY;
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

    private void showBubble() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        bubble = new ImageView(this);
        bubble.setImageResource(R.drawable.riff_bubble_img);
        GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setColor(Color.parseColor("#FAF3E3")); ring.setStroke(dp(2), Color.parseColor("#FFC184"));
        bubble.setBackground(ring); bubble.setPadding(dp(3), dp(3), dp(3), dp(3));
        bubble.setElevation(dp(10));
        // gentle idle "breathing"
        android.animation.ObjectAnimator br = android.animation.ObjectAnimator.ofPropertyValuesHolder(bubble,
            android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f, 1.05f), android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f, .96f));
        br.setDuration(1600); br.setRepeatCount(-1); br.setRepeatMode(android.animation.ValueAnimator.REVERSE); br.start();
        bp = new WindowManager.LayoutParams(dp(60), dp(60), overlayType(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        bp.gravity = Gravity.TOP | Gravity.START; bp.x = 0; bp.y = dp(240);
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float sx, sy; int ox, oy; boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN: sx = e.getRawX(); sy = e.getRawY(); ox = bp.x; oy = bp.y; moved = false; v.animate().scaleX(.9f).scaleY(.9f).setDuration(90); return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(e.getRawX() - sx) + Math.abs(e.getRawY() - sy) > dp(8)) moved = true;
                        bp.x = ox + (int) (e.getRawX() - sx); bp.y = oy + (int) (e.getRawY() - sy); wm.updateViewLayout(bubble, bp); return true;
                    case MotionEvent.ACTION_UP:
                        v.animate().scaleX(1).scaleY(1).setDuration(160).setInterpolator(new android.view.animation.OvershootInterpolator());
                        int w = getResources().getDisplayMetrics().widthPixels;
                        bp.x = bp.x + dp(30) < w / 2 ? 0 : w - dp(60); wm.updateViewLayout(bubble, bp); // snap to edge
                        if (!moved) onBubbleTap();
                        return true;
                }
                return false;
            }
        });
        wm.addView(bubble, bp);
        android.content.SharedPreferences pref = getSharedPreferences("riff", MODE_PRIVATE);
        if (!pref.getBoolean("tip", false)) { pref.edit().putBoolean("tip", true).apply(); showTip(); }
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
        if (chat.isEmpty()) {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) chat = String.valueOf(cm.getPrimaryClip().getItemAt(0).coerceToText(this));
        }
        openPanel();
        if (chat.trim().isEmpty()) { setStatus("Turn on 'Riff screen reading' in Riffli, or copy the message first."); return; }
        setStatus("Riff is thinking…");
        final String c = chat;
        new Thread(() -> fetchReplies(c)).start();
    }

    private TextView status;
    private void openPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16); panel.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(Color.parseColor("#FAF8F2")); bg.setCornerRadius(dp(28)); bg.setStroke(dp(1), Color.parseColor("#E9E4DD"));
        panel.setBackground(bg); panel.setElevation(dp(12));
        LinearLayout head = new LinearLayout(this); head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView face = new ImageView(this); face.setImageResource(R.drawable.riff_thinking);
        head.addView(face, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView t = new TextView(this); t.setText("  Riff's ideas"); t.setTextSize(18); t.setTypeface(Typeface.DEFAULT_BOLD); t.setTextColor(Color.parseColor("#24212B"));
        head.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        TextView x = new TextView(this); x.setText("✕"); x.setTextSize(18); x.setPadding(dp(12), 0, 0, 0); x.setOnClickListener(v -> closePanel());
        head.addView(x); panel.addView(head);
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this); hs.setHorizontalScrollBarEnabled(false);
        LinearLayout tones = new LinearLayout(this);
        for (String tn : new String[]{"Natural", "Funny", "Flirty", "Confident", "Polite", "Professional"}) {
            TextView c = pill(tn, tn.equals(tone)); c.setTextSize(13);
            c.setOnClickListener(v -> { tone = tn; closePanel(); onBubbleTap(); });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, dp(36)); l.rightMargin = dp(6); tones.addView(c, l);
        }
        hs.addView(tones); LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2); hl.topMargin = dp(10); panel.addView(hs, hl);
        status = new TextView(this); status.setTextColor(Color.parseColor("#77717D")); status.setPadding(0, dp(8), 0, dp(4)); panel.addView(status);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -2, overlayType(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM; lp.y = dp(90); lp.horizontalMargin = 0.03f;
        panel.setAlpha(0f); panel.setTranslationY(dp(40));
        wm.addView(panel, lp);
        panel.animate().alpha(1).translationY(0).setDuration(260).setInterpolator(new android.view.animation.OvershootInterpolator(1.2f));
    }
    private void setStatus(String s) { ui.post(() -> { if (status != null) status.setText(s); }); }
    private void closePanel() { if (panel != null) { wm.removeView(panel); panel = null; } }

    private void fetchReplies(String chat) {
        try {
            JSONObject body = new JSONObject().put("text", chat).put("tone", tone).put("language", language)
                .put("platform", RiffAccessibilityService.lastPackage);
            HttpURLConnection c = (HttpURLConnection) new URL(apiBase + "/api/reply").openConnection();
            c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json");
            c.getOutputStream().write(body.toString().getBytes("UTF-8"));
            InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
            String res = new BufferedReader(new InputStreamReader(in)).lines().reduce("", (a, b) -> a + b);
            JSONObject j = new JSONObject(res);
            if (j.has("error") && !j.isNull("error") && j.optJSONArray("suggestions") == null) { setStatus(j.getString("error")); return; }
            JSONArray s = j.getJSONArray("suggestions");
            ui.post(() -> showSuggestions(s));
        } catch (Exception e) { setStatus("Couldn't reach Riff. Check internet."); }
    }

    private void showSuggestions(JSONArray s) {
        if (panel == null) return;
        status.setText("Tap a reply to add it · you press Send");
        TextView again = pill("↻  New ideas", false); again.setOnClickListener(v -> { closePanel(); onBubbleTap(); });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, dp(44)); al.topMargin = dp(10);
        String[] colors = {"#FFF0B8", "#E4DAFF", "#C3EEDC"};
        for (int i = 0; i < s.length(); i++) {
            JSONObject o = s.optJSONObject(i); if (o == null) continue;
            final String text = o.optString("text");
            TextView card = new TextView(this);
            android.text.SpannableString sp = new android.text.SpannableString(o.optString("label").toUpperCase() + "\n" + text);
            int ll = o.optString("label").length();
            sp.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, ll, 0);
            sp.setSpan(new android.text.style.RelativeSizeSpan(.75f), 0, ll, 0);
            sp.setSpan(new android.text.style.ForegroundColorSpan(Color.parseColor("#77717D")), 0, ll, 0);
            card.setText(sp); card.setLineSpacing(dp(2), 1f);
            card.setTextColor(Color.parseColor("#24212B")); card.setTextSize(15); card.setPadding(dp(14), dp(12), dp(14), dp(12));
            GradientDrawable g = new GradientDrawable(); g.setColor(Color.WHITE); g.setCornerRadius(dp(20)); g.setStroke(dp(2), Color.parseColor(colors[i % 3]));
            card.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(8);
            card.setOnClickListener(v -> pick(text));
            card.setAlpha(0); card.setTranslationY(dp(16));
            panel.addView(card, lp);
            card.animate().alpha(1).translationY(0).setStartDelay(i * 90L).setDuration(280).setInterpolator(new android.view.animation.OvershootInterpolator());
        }
        panel.addView(again, al);
    }

    private void pick(String text) {
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        boolean ok = a != null && a.insertIntoMessageBox(text);
        if (!ok) {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Riff", text));
            Toast.makeText(this, "Copied! Paste it in the chat.", Toast.LENGTH_SHORT).show();
        } else Toast.makeText(this, "Added — tap Send when ready", Toast.LENGTH_SHORT).show();
        if (Build.VERSION.SDK_INT >= 26) ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(VibrationEffect.createOneShot(20, 120));
        closePanel();
    }

    @Override public void onDestroy() {
        running = false; closePanel();
        if (bubble != null) { wm.removeView(bubble); bubble = null; }
        super.onDestroy();
    }
}
