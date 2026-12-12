package app.riffli;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.Manifest;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.os.Bundle;
import java.util.Locale;
import java.util.ArrayList;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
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
    private volatile boolean taskInProgress = false;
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
    private final List<String> sessionHistory = new ArrayList<>();
    private String sessionHistoryPkg = "";
    private volatile int lastCooldownSeconds = 0;
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private volatile boolean voiceWakeEnabled = false;
    private volatile boolean activeCommandMode = false;
    private volatile boolean lastRequestWasVoice = false;
    private LinearLayout voiceOrbOverlay;
    private TextView voiceOrbStatus;
    private View voiceOrbRing;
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
        if (refreshToken == null || refreshToken.isEmpty()) refreshToken = pref.getString("refreshToken", "");
        if (supabaseUrl == null || supabaseUrl.isEmpty()) supabaseUrl = pref.getString("supabaseUrl", "");
        if (supabaseKey == null || supabaseKey.isEmpty()) supabaseKey = pref.getString("supabaseKey", "");
        if (customApiKey == null || customApiKey.isEmpty()) customApiKey = pref.getString("customApiKey", "");
        if (userId == null || userId.isEmpty()) userId = pref.getString("userId", "");
        boolean startVisible = intent != null && intent.getBooleanExtra("visible", false);
        boolean assistantTheme = intent != null && intent.getBooleanExtra("assistantTheme", false);
        if (bubble == null && Settings.canDrawOverlays(this)) showBubble(startVisible);
        else if (startVisible) applyBubbleVisibility(true);
        applyBubbleTheme(assistantTheme);
        running = true;
        initTtsIfNeeded();
        boolean wantVoice = pref.getBoolean("voiceWakeEnabled", false);
        if (intent != null && "TOGGLE_VOICE".equals(intent.getAction())) {
            wantVoice = intent.getBooleanExtra("enabled", wantVoice);
        }
        voiceWakeEnabled = wantVoice && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        if (voiceWakeEnabled) {
            ui.postDelayed(() -> startVoiceListening(false), 600);
        } else {
            ui.post(this::stopVoiceListening);
        }
        return START_STICKY;
    }

    // ==================== SIRI-STYLE MULTILINGUAL VOICE ASSISTANT (100% FREE NATIVE) ====================

    public static void setVoiceWakeActive(Context ctx, boolean enabled) {
        RiffBubbleService svc = activeInstance;
        if (svc != null) {
            svc.voiceWakeEnabled = enabled && svc.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            svc.ui.post(() -> {
                if (svc.voiceWakeEnabled) svc.startVoiceListening(false);
                else svc.stopVoiceListening();
            });
            return;
        }
        if (enabled && ctx != null) {
            try {
                Intent i = new Intent(ctx, RiffBubbleService.class);
                i.setAction("TOGGLE_VOICE");
                i.putExtra("enabled", true);
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
                else ctx.startService(i);
            } catch (Exception ignored) {}
        }
    }

    private void initTtsIfNeeded() {
        if (tts != null) return;
        try {
            tts = new TextToSpeech(this, status -> {
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true;
                    try { tts.setSpeechRate(1.04f); } catch (Exception ignored) {}
                }
            });
        } catch (Exception ignored) {}
    }

    private void speakAnswer(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) return;
        initTtsIfNeeded();
        if (!ttsReady || tts == null) return;
        String clean = rawText.replaceAll("https?://\\S+", "").replaceAll("[#*`•]", " ").replaceAll("\\s+", " ").trim();
        if (clean.length() > 380) clean = clean.substring(0, 380);
        try {
            Locale loc = Locale.US;
            if (clean.matches(".*[\\u0900-\\u097F].*")) loc = new Locale("hi", "IN");
            else if (clean.matches(".*[\\u0A80-\\u0AFF].*")) loc = new Locale("gu", "IN");
            else if (clean.toLowerCase(Locale.ROOT).matches(".*\\b(hai|hain|karo|aapka|aaj|batao|nahi|kya|mein|aaya)\\b.*")) loc = new Locale("hi", "IN");
            tts.setLanguage(loc);
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "riffli_voice");
        } catch (Exception ignored) {}
    }

    private void showVoiceOrb(String label) {
        if (!Settings.canDrawOverlays(this)) return;
        if (wm == null) wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        if (voiceOrbOverlay != null) {
            if (voiceOrbStatus != null) voiceOrbStatus.setText(label);
            return;
        }
        voiceOrbOverlay = new LinearLayout(this);
        voiceOrbOverlay.setOrientation(LinearLayout.HORIZONTAL);
        voiceOrbOverlay.setGravity(Gravity.CENTER_VERTICAL);
        voiceOrbOverlay.setPadding(dp(14), dp(10), dp(18), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#EE16141F"));
        bg.setCornerRadius(dp(999));
        bg.setStroke(dp(2), Color.parseColor("#FF5744"));
        voiceOrbOverlay.setBackground(bg);
        voiceOrbOverlay.setElevation(dp(12));

        voiceOrbRing = new View(this);
        GradientDrawable orb = new GradientDrawable();
        orb.setShape(GradientDrawable.OVAL);
        orb.setColors(new int[]{Color.parseColor("#FF6B4A"), Color.parseColor("#E53935")});
        voiceOrbRing.setBackground(orb);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(dp(22), dp(22));
        olp.rightMargin = dp(10);
        voiceOrbOverlay.addView(voiceOrbRing, olp);

        voiceOrbStatus = new TextView(this);
        voiceOrbStatus.setText(label);
        voiceOrbStatus.setTextSize(13.5f);
        voiceOrbStatus.setTextColor(Color.WHITE);
        voiceOrbStatus.setTypeface(null, Typeface.BOLD);
        voiceOrbStatus.setMaxWidth(dp(240));
        voiceOrbStatus.setSingleLine(true);
        voiceOrbStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        voiceOrbOverlay.addView(voiceOrbStatus);

        voiceOrbOverlay.setOnClickListener(v -> {
            activeCommandMode = false;
            hideVoiceOrb();
            if (tts != null) try { tts.stop(); } catch (Exception ignored) {}
        });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        );
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(92);
        try {
            wm.addView(voiceOrbOverlay, lp);
            voiceOrbRing.animate().scaleX(1.25f).scaleY(1.25f).setDuration(420).withEndAction(new Runnable() {
                @Override public void run() {
                    if (voiceOrbRing == null) return;
                    voiceOrbRing.animate().scaleX(0.92f).scaleY(0.92f).setDuration(420).withEndAction(() -> {
                        if (voiceOrbRing != null) voiceOrbRing.animate().scaleX(1.25f).scaleY(1.25f).setDuration(420).withEndAction(this).start();
                    }).start();
                }
            }).start();
        } catch (Exception ignored) {}
    }

    private void hideVoiceOrb() {
        if (voiceOrbRing != null) {
            voiceOrbRing.animate().cancel();
            voiceOrbRing = null;
        }
        if (voiceOrbOverlay != null) {
            try { wm.removeView(voiceOrbOverlay); } catch (Exception ignored) {}
            voiceOrbOverlay = null;
            voiceOrbStatus = null;
        }
    }

    private void triggerManualVoiceCommand() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Allow Microphone in Riffli Setup for Voice Assistant", Toast.LENGTH_LONG).show();
            return;
        }
        vibrateShort(25);
        showVoiceOrb("Listening… speak your command");
        startVoiceListening(true);
    }

    private void startVoiceListening(boolean directCommand) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return;
        activeCommandMode = directCommand;
        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
                speechRecognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) {}
                    @Override public void onBeginningOfSpeech() {}
                    @Override public void onRmsChanged(float rmsdB) {}
                    @Override public void onBufferReceived(byte[] buffer) {}
                    @Override public void onEndOfSpeech() {}
                    @Override public void onError(int error) {
                        if (activeCommandMode) {
                            activeCommandMode = false;
                            hideVoiceOrb();
                        }
                        if (voiceWakeEnabled) {
                            ui.postDelayed(() -> startVoiceListening(false), 900);
                        }
                    }
                    @Override public void onPartialResults(Bundle partialResults) {
                        ArrayList<String> list = partialResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (list == null || list.isEmpty()) return;
                        String heard = list.get(0).trim();
                        if (activeCommandMode && !heard.isEmpty()) {
                            showVoiceOrb("“" + heard + "”");
                        } else if (!activeCommandMode && containsWakeWord(heard)) {
                            vibrateShort(22);
                            showVoiceOrb("Riffli listening…");
                        }
                    }
                    @Override public void onResults(Bundle results) {
                        ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        String heard = (list != null && !list.isEmpty()) ? list.get(0).trim() : "";
                        boolean wasActive = activeCommandMode;
                        activeCommandMode = false;
                        if (!heard.isEmpty()) {
                            if (wasActive) {
                                handleSpokenCommand(stripWakeWord(heard));
                            } else if (containsWakeWord(heard)) {
                                String after = stripWakeWord(heard);
                                if (after.length() >= 3) {
                                    handleSpokenCommand(after);
                                } else {
                                    vibrateShort(25);
                                    showVoiceOrb("Yes? I'm listening…");
                                    ui.postDelayed(() -> startVoiceListening(true), 180);
                                    return;
                                }
                            } else {
                                hideVoiceOrb();
                            }
                        } else {
                            hideVoiceOrb();
                        }
                        if (voiceWakeEnabled) {
                            ui.postDelayed(() -> startVoiceListening(false), 1100);
                        }
                    }
                    @Override public void onEvent(int eventType, Bundle params) {}
                });
            }
            Intent ri = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            ri.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            ri.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            ri.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            ri.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            speechRecognizer.startListening(ri);
        } catch (Exception ignored) {
            if (voiceWakeEnabled) ui.postDelayed(() -> startVoiceListening(false), 1800);
        }
    }

    private void stopVoiceListening() {
        activeCommandMode = false;
        hideVoiceOrb();
        if (speechRecognizer != null) {
            try { speechRecognizer.cancel(); speechRecognizer.destroy(); } catch (Exception ignored) {}
            speechRecognizer = null;
        }
    }

    private boolean containsWakeWord(String s) {
        if (s == null) return false;
        String l = s.toLowerCase(Locale.ROOT);
        return l.contains("riffli") || l.contains("riffly") || l.contains("rifli")
            || l.contains("riffle") || l.contains("hey riff") || l.contains("ok riff")
            || l.contains("रिफली") || l.contains("રિફ્લી");
    }

    private String stripWakeWord(String s) {
        if (s == null) return "";
        return s.replaceAll("(?i)\\b(?:hey|ok|okay|hi|hello)?\\s*(?:riffli|riffly|rifli|riffle|riff)\\b[,.:!?\\s]*", "").trim();
    }

    /** Executes single-step OR multi-step compound spoken commands (e.g. "open Gmail & check today's important emails" or "open Instagram reels"). */
    private void handleSpokenCommand(String rawCommand) {
        final String cmd = rawCommand == null ? "" : rawCommand.trim();
        if (cmd.isEmpty()) { hideVoiceOrb(); return; }
        final String p = cmd.toLowerCase(Locale.ROOT);
        showVoiceOrb("⚡ " + cmd);
        lastRequestWasVoice = true;
        RiffAccessibilityService reader = RiffAccessibilityService.instance;

        // 1. Compound shortcut: Open Instagram Reels directly!
        if ((p.contains("instagram") || p.contains("insta")) && p.contains("reel")) {
            if (reader != null) {
                new Thread(() -> {
                    boolean ok = reader.openInstagramReels();
                    ui.post(() -> {
                        hideVoiceOrb();
                        speakAnswer(ok ? "Opening Instagram Reels." : "Could not open Instagram.");
                    });
                }).start();
                return;
            }
        }

        // 2. Compound multi-step: "open <app> and <analyze/check/summarize/find>" (e.g. Gmail important emails!)
        String targetApp = null;
        if (p.contains("gmail") || p.contains("email") || p.contains("mail")) targetApp = "gmail";
        else if (p.contains("whatsapp")) targetApp = "whatsapp";
        else if (p.contains("gallery") || p.contains("photos")) targetApp = "gallery";
        else if (p.contains("youtube") || p.contains("yt")) targetApp = "youtube";
        else if (p.contains("instagram") || p.contains("insta")) targetApp = "instagram";
        boolean hasFollowUpTask = p.contains("important") || p.contains("check") || p.contains("batao")
            || p.contains("bata") || p.contains("summar") || p.contains("analy") || p.contains("aaj")
            || p.contains("today") || p.contains("delete") || p.contains("duplicate") || p.contains("read")
            || p.contains("kya") || p.contains("kaun") || p.contains("konsi");

        if (targetApp != null && hasFollowUpTask && reader != null) {
            final String appToOpen = targetApp;
            showVoiceOrb("Opening " + appToOpen + " & checking…");
            new Thread(() -> {
                reader.openAppByName(appToOpen);
                try { Thread.sleep(2300); } catch (InterruptedException ignored) {}
                ui.post(() -> {
                    hideVoiceOrb();
                    activeMode = "assistant";
                    applyBubbleTheme(true);
                    if (panel == null) openPanel();
                    triggerAssistantCommand(cmd);
                });
            }).start();
            return;
        }

        // 3. Try instant 0-credit local command first
        if (tryExecuteLocalCommand(cmd)) {
            ui.postDelayed(this::hideVoiceOrb, 1200);
            speakAnswer("Done.");
            return;
        }

        // 4. Otherwise open Assistant panel and run full AI autonomous command + speak answer aloud!
        ui.post(() -> {
            hideVoiceOrb();
            activeMode = "assistant";
            applyBubbleTheme(true);
            if (panel == null) openPanel();
            triggerAssistantCommand(cmd);
        });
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
            .setSmallIcon(R.drawable.riff_bubble)
            .setLargeIcon(largeIcon)
            .setColor(Color.parseColor("#FF6B35"))
            .setOngoing(true)
            .setContentTitle("Riffli is ready")
            .setContentText("Smart replies & instant help on any screen")
            .setContentIntent(openPi)
            .addAction(new Notification.Action.Builder(null, "Open App", openPi).build())
            .addAction(new Notification.Action.Builder(null, "Turn Off", stopPi).build())
            .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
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
        if (autoScrolling) {
            stopAutoScroll(true);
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
        openPanel();
        if (accessToken.isEmpty() || userId.isEmpty()) {
            showLoading(false, null);
            setStatus("Open Riffli and sign in with Google first.");
            return;
        }
        if ("reply".equals(activeMode)) {
            triggerReplyGeneration("", "");
        } else {
            showLoading(false, null);
            setStatus("Ask anything or pick a quick action");
        }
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

    private boolean tryExecuteLocalCommand(String rawCmd) {
        final String cmd = rawCmd.trim();
        final String p = cmd.toLowerCase(Locale.ROOT);
        RiffAccessibilityService reader = RiffAccessibilityService.instance;
        if (reader == null) return false;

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

        // 6. Play Song / Video on YouTube
        if (p.startsWith("play ") || p.equals("play song") || p.contains("play song")
            || p.contains("gaana chalao") || p.contains("song chalao") || ((p.contains("yt") || p.contains("youtube")) && p.contains("chalao"))) {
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
        boolean wantsAiBestComment = p.contains("best comment") || p.contains("good comment") || p.contains("accha comment") || p.contains("acha comment") || p.contains("suggest comment") || p.contains("caption");
        if (p.contains("comment") && !wantsAiBestComment && !p.equals("comments") && !p.contains("open comment")) {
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
                Toast.makeText(this, "Posting comment: " + finalComment, Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    try { Thread.sleep(160); } catch (InterruptedException ignored) {}
                    boolean ok = reader.commentOnCurrentMedia(finalComment);
                    ui.post(() -> Toast.makeText(this, ok ? "Commented ✓" : "Couldn't find comment box", Toast.LENGTH_SHORT).show());
                }).start();
                return true;
            }
        }

        // 8. Like Reel / Video / Post
        if (p.equals("like") || p.startsWith("like ") || p.contains("like reel") || p.contains("like video")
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
        boolean notGenericOpen = !p.contains("comment") && !p.contains("profile") && !p.contains("number") && !p.contains("summary") && !p.contains("analy");
        if (asksOpenApp && notGenericOpen) {
            final String target = cmd
                .replaceAll("(?i)\\b(mere|mare|mera|my|phone|mobile|device|mai|mein|me|se|pe|ko|app|application|open|khol|kholo|kar|karo|kardo|chalu|launch|start|please|plz|es|esa|ye|yeh|the|in|on)\\b", " ")
                .replaceAll("\\s+", " ").trim();
            if (!target.isEmpty()) {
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

        // 10b. Direct WhatsApp Draft Handoff from ANY app (including Instagram!)
        if ((p.contains("whatsapp") || p.contains("wp ")) && (p.contains("send") || p.contains("bhej") || p.contains("message") || p.contains("msg") || p.contains("draft"))) {
            String waMsg = cmd
                .replaceAll("(?i)\\b(whatsapp|wp|pe|par|me|mai|mein|on|in|send|bhej|bhejo|message|msg|draft|kar|karo|kardo|please|plz|esko|isko|ko|to|this|ye|yeh)\\b", " ")
                .replaceAll("\\s+", " ").trim();
            Matcher numM = Pattern.compile("(?:\\+?\\d[\\d\\s\\-()]{7,16}\\d)").matcher(cmd);
            final String waPhone = numM.find() ? numM.group() : "";
            if (!waPhone.isEmpty()) waMsg = waMsg.replace(waPhone, "").trim();
            if (!waMsg.isEmpty() && waMsg.length() >= 2 && !p.contains("likh") && !p.contains("write") && !p.contains("generate")) {
                final String finalWaMsg = waMsg;
                hideKeyboardAndUnfocus();
                closePanel();
                Toast.makeText(this, "Opening WhatsApp draft…", Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    try { Thread.sleep(150); } catch (InterruptedException ignored) {}
                    boolean ok = reader.openWhatsAppDraft(waPhone, finalWaMsg);
                    ui.post(() -> Toast.makeText(this, ok ? "WhatsApp draft ready ✓" : "WhatsApp not found", Toast.LENGTH_SHORT).show());
                }).start();
                return true;
            }
        }

        // 11. Smart Multi-Scroll & Left/Right Swipes ("scroll 5 times", "swipe right 3 times", "swipe left")
        boolean asksScroll = p.contains("scroll") || p.contains("swipe") || p.contains("next reel") || p.contains("previous reel") || p.contains("prev reel");
        boolean asksAnalysis = p.contains("analy") || p.contains("summar") || p.contains("delete") || p.contains("clean") || p.contains("review") || p.contains("explain") || p.contains("tell") || p.contains("bata") || p.contains("konsi") || p.contains("which") || p.contains("best") || p.contains("caption") || p.contains("interest") || p.contains("match");
        if (asksScroll && !asksAnalysis) {
            hideKeyboardAndUnfocus();
            boolean swipeLeft = p.contains("swipe left") || p.contains("scroll left") || p.contains("left swipe");
            boolean swipeRight = p.contains("swipe right") || p.contains("scroll right") || p.contains("right swipe");
            boolean scrollUp = p.contains("scroll up") || p.contains("upar") || p.contains("previous") || p.contains("prev ") || p.contains("back up");
            int count = 1;
            Matcher cntM = Pattern.compile("\\b(\\d+)\\s*(?:times?|baar|bar|x)?\\b").matcher(p);
            if (cntM.find()) {
                try { count = Math.max(1, Math.min(10, Integer.parseInt(cntM.group(1)))); } catch (Exception ignored) {}
            }
            final int finalCount = count;
            setStatus(finalCount > 1 ? ("Scrolling " + finalCount + "x…") : "Scrolling…");
            new Thread(() -> {
                setOverlayVisibleSync(false);
                try { Thread.sleep(130); } catch (InterruptedException ignored) {}
                boolean ok = swipeLeft ? reader.performMultiSwipe(true, finalCount)
                    : swipeRight ? reader.performMultiSwipe(false, finalCount)
                    : reader.performMultiScroll(!scrollUp, finalCount);
                try { Thread.sleep(200); } catch (InterruptedException ignored) {}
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
            showLoading(false, null);
            setStatus("Open Riffli and sign in with Google first.");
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
        taskInProgress = true;
        clearResultsCompact();
        final String selectedPackage = RiffAccessibilityService.lastPackage.isEmpty() ? capturedPackage : RiffAccessibilityService.lastPackage;
        final boolean doScroll = shouldDeepScroll(cmd, selectedPackage);
        setStatus("\"" + (cmd.length() > 38 ? cmd.substring(0, 38) + "…" : cmd) + "\"");
        showLoading(true, doScroll ? "Scanning & scrolling screen…" : "Reading screen & planning…");

        if (!selectedPackage.equals(sessionHistoryPkg)) {
            sessionHistory.clear();
            sessionHistoryPkg = selectedPackage;
        }
        final String lowerCmd = cmd.toLowerCase(Locale.ROOT);
        final String lowerPkg = selectedPackage.toLowerCase(Locale.ROOT);
        final boolean asksOwnProfile = (lowerCmd.contains("meri profile") || lowerCmd.contains("my profile") || lowerCmd.contains("apni profile") || lowerCmd.contains("profile analy") || lowerCmd.contains("profile review"));
        final boolean asksYtSummary = (lowerCmd.contains("summary") || lowerCmd.contains("summar") || lowerCmd.contains("samjha")) && (lowerCmd.contains("yt") || lowerCmd.contains("youtube") || lowerCmd.contains("video") || lowerPkg.contains("youtube"));
        final boolean asksBestComment = lowerCmd.contains("comment") && (lowerCmd.contains("best") || lowerCmd.contains("good") || lowerCmd.contains("accha") || lowerCmd.contains("acha") || lowerCmd.contains("karo") || lowerCmd.contains("kar"));
        final boolean asksWhatsAppHandoff = (lowerCmd.contains("whatsapp") || lowerCmd.contains("wp ")) && (lowerCmd.contains("send") || lowerCmd.contains("bhej") || lowerCmd.contains("draft") || lowerCmd.contains("message") || lowerCmd.contains("msg"));
        final boolean asksDmSend = !asksWhatsAppHandoff && (lowerCmd.contains("dm") || lowerCmd.contains("message")) && (lowerCmd.contains("send") || lowerCmd.contains("kar") || lowerCmd.contains("bhej"));
        final boolean asksGalleryIntel = (lowerCmd.contains("delete") || lowerCmd.contains("select") || lowerCmd.contains("duplicate") || lowerCmd.contains("similar") || lowerCmd.contains("best photo") || lowerCmd.contains("best image"))
            && (lowerCmd.contains("gallery") || lowerCmd.contains("album") || lowerCmd.contains("photo") || lowerCmd.contains("image") || lowerPkg.contains("gallery") || lowerPkg.contains("photos"));
        final boolean asksImageToPrompt = lowerCmd.contains("prompt") && (lowerCmd.contains("image") || lowerCmd.contains("photo") || lowerCmd.contains("pin") || lowerCmd.contains("post") || lowerCmd.contains("pic") || lowerCmd.contains("bana") || lowerCmd.contains("generate") || lowerCmd.contains("create"));
        final boolean asksEmailWriter = lowerCmd.contains("email") || lowerCmd.contains("gmail") || lowerCmd.contains("follow-up") || lowerCmd.contains("follow up") || lowerCmd.contains("mail likh") || lowerCmd.contains("mail draft");
        final boolean asksWebResearch = lowerCmd.startsWith("research ") || lowerCmd.contains("web research") || lowerCmd.contains("web search") || lowerCmd.contains("search web") || lowerCmd.contains("latest news") || lowerCmd.contains("find source") || lowerCmd.contains("verify ");
        final boolean asksDatingSwipe = (lowerCmd.contains("swipe") || lowerCmd.contains("interest") || lowerCmd.contains("match")) && (lowerCmd.contains("dating") || lowerCmd.contains("profile") || lowerCmd.contains("left") || lowerCmd.contains("right") || (RiffAccessibilityService.instance != null && RiffAccessibilityService.instance.isDatingAppPackage(selectedPackage)));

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
            int pages = asksGalleryIntel ? 6 : (doScroll ? 4 : 1);
            RiffAccessibilityService.ScreenScanResult scan = reader != null
                ? reader.deepScanScreen(doScroll || asksGalleryIntel, pages)
                : new RiffAccessibilityService.ScreenScanResult("", new ArrayList<>(), "");
            setOverlayVisibleSync(true);
            ui.post(() -> {
                if (seq == requestSeq && panel != null) {
                    showLoading(true, asksWebResearch ? "Researching web…" : "Thinking…");
                }
            });
            String webContext = asksWebResearch ? fetchLiveWebResearch(cmd) : "";
            StringBuilder historyCtx = new StringBuilder();
            synchronized (sessionHistory) {
                if (!sessionHistory.isEmpty()) {
                    historyCtx.append("\n<recent_conversation>\n");
                    for (String h : sessionHistory) historyCtx.append(h).append("\n");
                    historyCtx.append("</recent_conversation>\n");
                }
            }
            String combinedText = (scan.text == null ? "" : scan.text)
                + (webContext.isEmpty() ? "" : "\n\n<live_web_research>\n" + webContext + "\n</live_web_research>")
                + historyCtx.toString();

            String enrichedCmd = cmd;
            if (asksImageToPrompt) {
                enrichedCmd = cmd + " [AGENT_HINT: Analyze the visible image/pin/post in rich visual detail and output ONE ready-to-paste AI image generation prompt covering: Subject, Pose/Action, Environment, Composition/Framing, Camera & Lens, Lighting, Textures/Materials, Color Palette, Style, Mood, and Aspect Ratio. Return actions:[].]";
            } else if (asksWhatsAppHandoff) {
                enrichedCmd = cmd + " [AGENT_HINT: Draft the exact WhatsApp message requested AND include action {type:'whatsapp_draft', text:'<exact message>'} so Riff opens WhatsApp with the draft immediately from ANY app including Instagram.]";
            } else if (asksEmailWriter) {
                enrichedCmd = cmd + " [AGENT_HINT: Write a crisp, ready-to-send professional email with clear Subject line and Body. If user asked to open/create a Gmail draft, also include action {type:'email_draft', subject:'<subject>', text:'<body>'}.]";
            } else if (asksWebResearch) {
                enrichedCmd = cmd + " [AGENT_HINT: Synthesize the live web research results into a clear, factual answer and ALWAYS include the verified source URLs from <live_web_research> at the end.]";
            } else if (asksBestComment) {
                enrichedCmd = cmd + " [AGENT_HINT: Write the single best natural engaging comment for this reel/video matching its language AND include action {type:'comment', text:'<your exact comment>'} so Riff posts it automatically.]";
            } else if (asksDmSend) {
                enrichedCmd = cmd + " [AGENT_HINT: Write a natural short DM message for this person/screen AND include action {type:'send_dm', text:'<your exact dm>'} so Riff sends it automatically.]";
            } else if (asksGalleryIntel) {
                enrichedCmd = cmd + " [AGENT_HINT: Inspect all scanned gallery frames top-to-bottom and interactive [photo] @(x,y) coordinates. Clearly categorize: 1) Best photos to keep, 2) Exact duplicates, 3) Similar/blurry photos to delete. If user asked to select them, include actions: first {type:'long_press', x:..., y:...} then {type:'tap', x:..., y:...} on the recommended photo coordinates (do NOT click Delete!).]";
            } else if (asksDatingSwipe) {
                enrichedCmd = cmd + " [AGENT_HINT: Evaluate this dating profile against the user's interests/preferences. Give a short verdict + opening line if it's a match, AND include action {type:'scroll', direction:'right'} to Like or {type:'scroll', direction:'left'} to Pass.]";
            }
            recordUserTurn(cmd);
            fetchFromApi("assistant", combinedText, scan.images, scan.interactiveElements, "Auto", selectedPackage, cmd, enrichedCmd, seq);
        }).start();
    }

    private void recordUserTurn(String userText) {
        if (userText == null || userText.trim().isEmpty()) return;
        String clean = userText.trim();
        if (clean.length() > 160) clean = clean.substring(0, 160) + "…";
        synchronized (sessionHistory) {
            sessionHistory.add("User: " + clean);
            while (sessionHistory.size() > 12) sessionHistory.remove(0);
        }
    }

    private void recordAssistantTurn(String replyText) {
        if (replyText == null || replyText.trim().isEmpty()) return;
        String clean = replyText.trim();
        if (clean.length() > 260) clean = clean.substring(0, 260) + "…";
        synchronized (sessionHistory) {
            sessionHistory.add("Riff: " + clean);
            while (sessionHistory.size() > 12) sessionHistory.remove(0);
        }
    }

    /** Live free zero-key Web Research via DuckDuckGo Instant Answer + Wikipedia Opensearch with verified URLs. */
    private String fetchLiveWebResearch(String rawQuery) {
        String q = rawQuery.replaceAll("(?i)^(?:please\\s+)?(?:research|web research|web search|search web|google|verify|find latest|latest news)\\s*(?:about|on|for)?\\s*", "").trim();
        if (q.isEmpty()) q = rawQuery.trim();
        StringBuilder out = new StringBuilder();
        try {
            URL ddg = new URL("https://api.duckduckgo.com/?q=" + URLEncoder.encode(q, "UTF-8") + "&format=json&no_html=1&skip_disambig=1");
            HttpURLConnection c = (HttpURLConnection) ddg.openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "Riffli/1.0");
            if (c.getResponseCode() >= 200 && c.getResponseCode() < 300) {
                String res;
                try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    res = br.lines().reduce("", (a, b) -> a + b);
                }
                JSONObject j = new JSONObject(res);
                String abs = j.optString("AbstractText", "").trim();
                String absUrl = j.optString("AbstractURL", "").trim();
                if (!abs.isEmpty()) {
                    out.append("Summary: ").append(abs).append("\n");
                    if (!absUrl.isEmpty()) out.append("Source: ").append(absUrl).append("\n");
                }
                JSONArray rel = j.optJSONArray("RelatedTopics");
                if (rel != null) {
                    int added = 0;
                    for (int i = 0; i < rel.length() && added < 3; i++) {
                        JSONObject item = rel.optJSONObject(i);
                        if (item != null && item.has("Text")) {
                            out.append("- ").append(item.optString("Text", "")).append(" (").append(item.optString("FirstURL", "")).append(")\n");
                            added++;
                        }
                    }
                }
            }
            c.disconnect();
        } catch (Exception ignored) {}
        try {
            URL wiki = new URL("https://en.wikipedia.org/w/api.php?action=opensearch&search=" + URLEncoder.encode(q, "UTF-8") + "&limit=3&format=json");
            HttpURLConnection c = (HttpURLConnection) wiki.openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "Riffli/1.0");
            if (c.getResponseCode() >= 200 && c.getResponseCode() < 300) {
                String res;
                try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    res = br.lines().reduce("", (a, b) -> a + b);
                }
                JSONArray arr = new JSONArray(res);
                if (arr.length() >= 4) {
                    JSONArray titles = arr.getJSONArray(1);
                    JSONArray urls = arr.getJSONArray(3);
                    for (int i = 0; i < titles.length(); i++) {
                        out.append("Wiki: ").append(titles.optString(i)).append(" - ").append(urls.optString(i)).append("\n");
                    }
                }
            }
            c.disconnect();
        } catch (Exception ignored) {}
        return out.toString().trim();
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
        if (panelLp.flags != nextFlags) {
            panelLp.flags = nextFlags;
            try { wm.updateViewLayout(panel, panelLp); } catch (Exception ignored) {}
        }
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
        TextView micBtn = new TextView(this);
        micBtn.setText("🎤");
        micBtn.setGravity(Gravity.CENTER);
        micBtn.setTextSize(15);
        GradientDrawable micBg = new GradientDrawable();
        micBg.setShape(GradientDrawable.OVAL);
        micBg.setColor(Color.parseColor("#F3EFE9"));
        micBtn.setBackground(micBg);
        micBtn.setOnClickListener(v -> triggerManualVoiceCommand());
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(38), dp(38));
        mlp.leftMargin = dp(6);
        inputRow.addView(micBtn, mlp);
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
        wm.addView(panel, panelLp);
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
                .put("reference", userId + ":" + java.util.UUID.randomUUID().toString());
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
            if ("NO_CREDITS".equals(errCode)) {
                final String finalErr = !errMsg.isEmpty() ? errMsg : "You're out of credits. Upgrade in Riffli.";
                ui.post(() -> {
                    if (seq == requestSeq && panel != null) {
                        taskInProgress = false;
                        showLoading(false, null);
                        setStatus(finalErr);
                        notifyCreditEmpty();
                    }
                });
                return;
            }
            if ("AUTH".equals(errCode) || code == 401) {
                final String finalErr = !errMsg.isEmpty() ? errMsg : "Open Riffli and sign in with Google.";
                ui.post(() -> {
                    if (seq == requestSeq && panel != null) {
                        taskInProgress = false;
                        showLoading(false, null);
                        setStatus(finalErr);
                    }
                });
                return;
            }

            // If server succeeded, deliver result directly!
            if (errMsg.isEmpty() && (hasSuggestions || hasActions)) {
                deliverApiResult(mode, s, actions, j.optInt("creditsRemaining", -1), seq);
                return;
            }

            // Server AI gateway unavailable or rate-limited -> seamlessly fall back to Direct Phone-IP Zero-Key AI!
            JSONObject directRes = callDirectFreeAiFallback(mode, text, images, interactiveElements, selectedTone, selectedPackage, custom);
            if (directRes != null) {
                deliverApiResult(mode, directRes.optJSONArray("suggestions"), directRes.optJSONArray("actions"), -1, seq);
                return;
            }

            final String finalErr = lastCooldownSeconds > 0
                ? ("Free AI ready in " + lastCooldownSeconds + "s — tap again!")
                : (!errMsg.isEmpty() ? errMsg : "Couldn't reach AI right now—try again in a moment.");
            ui.post(() -> {
                if (seq == requestSeq && panel != null) {
                    taskInProgress = false;
                    showLoading(false, null);
                    setStatus(finalErr);
                }
            });
        } catch (Exception e) {
            // Network/timeout to primary server -> try Direct Phone-IP Zero-Key AI before giving up!
            JSONObject directRes = callDirectFreeAiFallback(mode, text, images, interactiveElements, selectedTone, selectedPackage, custom);
            if (directRes != null) {
                deliverApiResult(mode, directRes.optJSONArray("suggestions"), directRes.optJSONArray("actions"), -1, seq);
                return;
            }
            ui.post(() -> {
                if (seq == requestSeq && panel != null) {
                    taskInProgress = false;
                    showLoading(false, null);
                    setStatus("Couldn't connect right now—check internet & try again.");
                }
            });
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void deliverApiResult(String mode, JSONArray s, JSONArray actions, int creditsLeft, int seq) {
        boolean hasActions = actions != null && actions.length() > 0;
        boolean hasSuggestions = s != null && s.length() > 0;
        if ("assistant".equals(mode) && hasActions) {
            String summary = hasSuggestions && s.optJSONObject(0) != null ? s.optJSONObject(0).optString("text", "Done!") : "Done!";
            executeAiActions(actions, summary, hasSuggestions ? s : null, creditsLeft, seq);
            return;
        }
        if ("assistant".equals(mode)) {
            ui.post(() -> showAssistantAnswer(s, creditsLeft, seq));
        } else {
            ui.post(() -> showReplySuggestions(s, creditsLeft, seq));
        }
    }

    /**
     * Direct Phone-IP Zero-Key AI Fallback!
     * Uses the user's own mobile IP (never blocked by shared server IP limits) with automatic
     * vision -> text-only -> mistral model fallback so Riffli ALWAYS delivers smart answers & actions.
     */
    private JSONObject callDirectFreeAiFallback(String mode, String text, List<String> images, String interactiveElements, String selectedTone, String selectedPackage, String custom) {
        boolean isAssistant = "assistant".equals(mode);
        String sysPrompt = isAssistant
            ? "You are Riff, an ultra-capable autonomous Android AI Agent. Analyze the user's screen, interactive elements @(x,y), and command. "
              + "Match the user's language (English, Hindi, Hinglish, Gujarati, or any world language). "
              + "Return ONLY valid JSON: {\"suggestions\":[{\"label\":\"Short Title\",\"text\":\"Clear, helpful, adaptive answer\"}],\"actions\":[]}. "
              + "Supported action objects inside actions array (up to 6): "
              + "{type:'tap',x:int,y:int}, {type:'long_press',x:int,y:int}, {type:'double_tap',x:int,y:int}, "
              + "{type:'click_text',text:'button'}, {type:'type',text:'msg',submit:true/false}, {type:'comment',text:'comment text'}, "
              + "{type:'send_dm',text:'dm text'}, {type:'whatsapp_draft',text:'msg',phone:'optional'}, {type:'email_draft',to:'optional',subject:'subj',text:'body'}, {type:'add_to_cart'}, {type:'like'}, {type:'scroll',direction:'down'|'up'|'left'|'right'}, "
              + "{type:'auto_scroll',intervalSec:6}, {type:'open_app',text:'AppName'}, {type:'open_dialer',text:'phone number'}, "
              + "{type:'youtube_search',text:'query'}, {type:'play_youtube',text:'query'}, {type:'back'}, {type:'home'}, {type:'wait',intervalSec:1}. "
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

        lastCooldownSeconds = 0;
        String firstImg = (images != null && !images.isEmpty()) ? images.get(0) : null;
        // Attempt 1: Pollinations openai with vision (if screenshot available)
        if (firstImg != null && firstImg.startsWith("data:image/")) {
            JSONObject r = callPollinationsOnce("openai", sysPrompt, brief.toString(), firstImg, true, isAssistant);
            if (r != null) return r;
            if (lastCooldownSeconds > 10) return null;
            if (lastCooldownSeconds > 0) {
                try { Thread.sleep((lastCooldownSeconds + 1) * 1000L); } catch (InterruptedException ignored) {}
                lastCooldownSeconds = 0;
                JSONObject rRetry = callPollinationsOnce("openai", sysPrompt, brief.toString(), firstImg, true, isAssistant);
                if (rRetry != null) return rRetry;
            }
        }
        // Attempt 2: Pollinations openai text-only JSON
        JSONObject r2 = callPollinationsOnce("openai", sysPrompt, brief.toString(), null, true, isAssistant);
        if (r2 != null) return r2;
        if (lastCooldownSeconds > 10) return null;
        if (lastCooldownSeconds > 0) {
            try { Thread.sleep((lastCooldownSeconds + 1) * 1000L); } catch (InterruptedException ignored) {}
            lastCooldownSeconds = 0;
            JSONObject r2Retry = callPollinationsOnce("openai", sysPrompt, brief.toString(), null, true, isAssistant);
            if (r2Retry != null) return r2Retry;
        }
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
            if (code == 402 || code == 429) {
                try {
                    InputStream es = c.getErrorStream();
                    if (es != null) {
                        String errBody;
                        try (BufferedReader ebr = new BufferedReader(new InputStreamReader(es, "UTF-8"))) {
                            errBody = ebr.lines().reduce("", (a, b) -> a + b);
                        }
                        Matcher rm = Pattern.compile("Retry after\\s+(\\d+)s", Pattern.CASE_INSENSITIVE).matcher(errBody);
                        if (rm.find()) lastCooldownSeconds = Integer.parseInt(rm.group(1));
                    }
                } catch (Exception ignored) {}
                return null;
            }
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
    private void executeAiActions(JSONArray actions, String summary, JSONArray suggestionsToKeep, int creditsLeft, int seq) {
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
                case "whatsapp_draft":
                    reader.openWhatsAppDraft(act.optString("phone", ""), text);
                    break;
                case "email_draft":
                    reader.openEmailDraft(act.optString("to", ""), act.optString("subject", ""), text);
                    break;
                case "add_to_cart":
                    reader.addToCartOnScreen();
                    break;
                case "like":
                    reader.likeCurrentMedia();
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
            try { Thread.sleep(320); } catch (InterruptedException ignored) {}
        }
        if (reopenWithSummary) {
            setOverlayVisibleSync(true);
            ui.post(() -> showAssistantAnswer(suggestionsToKeep, creditsLeft, seq));
        } else {
            taskInProgress = false;
            ui.post(() -> Toast.makeText(this, summary, Toast.LENGTH_LONG).show());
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

    /** Mode 2: Renders ONE rich, adaptive best answer card with crisp Copy & Save icons (no text!). */
    private void showAssistantAnswer(JSONArray s, int creditsLeft, int seq) {
        taskInProgress = false;
        if (panel == null || resultsBox == null || seq != requestSeq || !"assistant".equals(activeMode)) return;
        showLoading(false, null);
        resultsBox.removeAllViews();
        JSONObject o = s.length() > 0 ? s.optJSONObject(0) : null;
        if (o == null) { setStatus("Couldn't generate an answer. Try again."); return; }

        final String label = o.optString("label", "Riff Answer");
        final String answerText = o.optString("text", "");
        recordAssistantTurn(answerText);
        if (lastRequestWasVoice) {
            lastRequestWasVoice = false;
            speakAnswer(answerText);
        }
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
            resultsBox.addView(card, lp);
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

    @Override public void onDestroy() {
        stopVoiceListening();
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {}
            tts = null;
            ttsReady = false;
        }
        running = false;
        activeInstance = null;
        ui.removeCallbacks(pendingHide);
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
