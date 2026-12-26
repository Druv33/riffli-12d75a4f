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
    private static final String DEFAULT_API_BASE = "https://riffli.vercel.app";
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
    private volatile boolean creditAlertSent = false;
    private LinearLayout inputRow;

    private WindowManager wm;
    private volatile ImageView bubble;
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

    private String replyStyle() {
        String value = getSharedPreferences("riff", MODE_PRIVATE).getString("replyStyle", "");
        return value.substring(0, Math.min(800, value.length()));
    }

    private HorizontalScrollView quickBar;
    private String activeMode = "reply";
    private volatile boolean bubbleAssistantTheme = false;
    private android.animation.ObjectAnimator pulseAnim;
    private android.animation.ObjectAnimator breatheAnim;
    private TextView status;
    private WindowManager.LayoutParams bp;
    private WindowManager.LayoutParams panelLp;
    private volatile int requestSeq = 0;
    private String lastCapturedChat = "";
    private JSONArray recentDrafts;
    private String draftOwner = "", draftPackage = "", draftSource = "", draftPrompt = "";
    private String draftKind = "", lastResultMode = "";
    private RiffAccessibilityService.ReplyTarget draftTarget;
    private JSONArray recentAnswer;
    private String answerOwner = "", answerPackage = "", answerImage = "", answerPrompt = "";
    private boolean collapsed;

    private void forgetDrafts() {
        recentDrafts = null;
        draftTarget = null;
        draftOwner = draftPackage = draftSource = draftPrompt = draftKind = "";
    }

    private void forgetAnswer() {
        recentAnswer = null;
        answerOwner = answerPackage = answerImage = answerPrompt = voiceReceipt = "";
        previous = "";
        previousAt = 0;
    }

    private void forgetResults() {
        forgetDrafts();
        forgetAnswer();
        lastResultMode = "";
    }

    private boolean hasStoredResult(boolean assistant) {
        String pkg = RiffAccessibilityService.lastPackage;
        return assistant
                ? recentAnswer != null && answerOwner.equals(userId) && answerPackage.equals(pkg)
                : recentDrafts != null && draftOwner.equals(userId) && draftPackage.equals(pkg);
    }

    private void restoreAssistant() {
        setStatus("");
        if (hasStoredResult(true)) {
            lastPrompt = answerPrompt;
            sayLine(answerPrompt.isEmpty() ? "" : "You  ·  " + shorten(answerPrompt, 165));
            showAssistantAnswer(recentAnswer, cachedCredits, requestSeq, answerImage);
        } else {
            forgetAnswer();
            showAssistantQuickTools();
            offerVoice(false);
        }
    }

    private void restoreDrafts() {
        if (!hasStoredResult(false)) {
            forgetDrafts();
            showGenerateReplyButton();
            return;
        }
        final int seq = requestSeq;
        final String snapshot = draftSource, pkg = draftPackage, kind = draftKind;
        final RiffAccessibilityService.ReplyTarget target = draftTarget;
        setStatus("Checking the conversation…");
        workers.execute(() -> {
            boolean same = false;
            try {
                RiffAccessibilityService a = RiffAccessibilityService.instance;
                same = a != null && a.matches(pkg)
                        && (target == null || target.sameAs(a.replyTarget(pkg)))
                        && (!"chat".equals(kind) || snapshot.equals(a.readVisibleChat()))
                        && (!"note".equals(kind) || snapshot.equals(a.readVisibleNote(pkg)))
                        && (!"post".equals(kind) || snapshot.equals(a.visibleLabels()));
            } catch (RuntimeException stale) { /* A moved editor cannot accept a saved card. */ }
            final boolean valid = same;
            ui.post(() -> {
                if (panel == null || seq != requestSeq || !"reply".equals(activeMode)) return;
                if (!valid || !hasStoredResult(false)) {
                    forgetDrafts();
                    showGenerateReplyButton();
                    return;
                }
                lastCapturedChat = draftSource;
                lastPrompt = draftPrompt;
                lastContext = draftKind;
                showReplySuggestions(recentDrafts, cachedCredits, seq);
            });
        });
    }

    private void clearCurrentResult() {
        requestSeq++;
        clearSpeech();
        taskInProgress = localAction = collapsed = false;
        gestureMode(false);
        showLoading(false, null);
        lastPrompt = lastCapturedChat = "";
        sayLine("");
        setStatus("");
        clearResultsCompact();
        if ("reply".equals(activeMode)) forgetDrafts();
        else forgetAnswer();
        lastResultMode = "";
        if (cachedCredits == 0) showTopUpCard("Your balance is empty.", 1);
        else if ("reply".equals(activeMode)) showGenerateReplyButton();
    }

    private void minimizePanel() {
        if (panel == null) return;
        if (!taskInProgress && !transcribing) { closePanel(); return; }
        collapsed = true;
        hideKeyboardAndUnfocus();
        panel.setVisibility(View.INVISIBLE);
        showWorkingPill("Working…");
    }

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
    private String previous = "";
    private volatile String attachment;
    private long previousAt;
    private TextView photoBtn;
    private volatile boolean picking;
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
                        if (svc != activeInstance || !running || MainActivity.foreground
                                || !RiffAccessibilityService.enabledWindow || svc.picking
                                || !svc.getSharedPreferences("riff", MODE_PRIVATE).getBoolean("bubbleEnabled",false)
                                || !Settings.canDrawOverlays(svc)) return;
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

    private void applyBubbleTheme(boolean assistant) {
        boolean changed = bubbleAssistantTheme != assistant;
        bubbleAssistantTheme = assistant;
        int art = assistant ? R.drawable.riff_arrow : R.drawable.riff_bloom;
        if (!assistant && listeningPill) hideWorkingPill();
        if (assistant && visible && !HandsFreeService.active && cachedCredits != 0 && running
                && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED
                && getSharedPreferences("riff", MODE_PRIVATE).getBoolean("voiceConsent3", true)) {
            try {
                startForegroundService(new Intent(this, HandsFreeService.class).putExtra("conversation", true));
            } catch (RuntimeException ignored) {}
        }
        if (bubble != null) {
            bubble.setImageResource(art);
            bubble.setBackground(null);
            bubble.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int pad = dp(assistant ? 4 : 2);
            bubble.setPadding(pad, pad, pad, pad);
            bubble.setContentDescription(assistant ? "Riffli Assistant" : "Riffli Reply");
            if (changed && visible && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                bubble.animate().cancel();
                bubble.setScaleX(.74f);
                bubble.setScaleY(.74f);
                bubble.setRotation(assistant ? -12 : 12);
                bubble.animate()
                        .rotation(0)
                        .alpha(1)
                        .scaleX(1)
                        .scaleY(1)
                        .setDuration(225)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.3f))
                        .start();
            }
        }
        if (panelMascot != null) panelMascot.setImageResource(art);
        voiceBadge(HandsFreeService.state);
    }

    private long lastAttach;
    private final Runnable retryAttach = () -> {
        if (activeInstance == this && running && !picking && !MainActivity.foreground
                && !bubbleShown() && RiffAccessibilityService.instance != null)
            RiffAccessibilityService.instance.refreshActiveApp();
    };
    private void applyBubbleVisibility(boolean visible) {
        if (visible && (bubble == null || !bubble.isAttachedToWindow()) && !picking) {
            if (lastAttach > 0 && SystemClock.uptimeMillis() - lastAttach < 800) {
                ui.removeCallbacks(retryAttach);
                ui.postAtTime(retryAttach, lastAttach + 810);
                return;
            }
            if (bubble != null && wm != null) {
                try { wm.removeViewImmediate(bubble); } catch (RuntimeException ignored) {}
                bubble = null;
            }
            showBubble(true);
        }
        if (bubble == null) { this.visible = false; return; }
        this.visible = visible;
        if (!visible) {
            hideWorkingPill();
        }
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

            if (bubbleAssistantTheme && !HandsFreeService.active && cachedCredits != 0 && running
                    && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED
                    && getSharedPreferences("riff", MODE_PRIVATE).getBoolean("voiceConsent3", true)) {
                try {
                    startForegroundService(new Intent(this, HandsFreeService.class).putExtra("conversation", true));
                } catch (RuntimeException ignored) {}
            }
            syncListenPill(HandsFreeService.state);
            ui.postDelayed(() -> syncListenPill(HandsFreeService.state), 450);
        } else {
            stopCounter();
            forgetResults();
            stopVoice();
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
        apiBase = origin(this);
        if (apiBase != null && apiBase.startsWith("https://")) {
            pref.edit().putString("apiBase", apiBase).apply();
        } else {
            apiBase = pref.getString("apiBase", DEFAULT_API_BASE);
        }
        SharedPreferences.Editor ed = pref.edit();
        if (!pref.getBoolean("bubbleEnabled",false)) {
            running = false;
            stopSelf();
            return START_NOT_STICKY;
        }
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
        boolean startVisible = intent != null && intent.getBooleanExtra("visible", false)
                && !MainActivity.foreground && RiffAccessibilityService.enabledWindow;
        boolean assistantTheme = intent != null && intent.getBooleanExtra("assistantTheme", false);
        if (bubble == null && Settings.canDrawOverlays(this)) showBubble(startVisible);
        else if (startVisible) applyBubbleVisibility(true);
        if (startVisible || panel == null)
            applyBubbleTheme(
                    startVisible ? assistantTheme : !RiffAccessibilityService.lastDetectedChatMode);
        if (RiffAccessibilityService.instance != null)
            RiffAccessibilityService.instance.refreshActiveApp();
        running = true;
        RiffWidget.refresh(this);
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
        icon.setImageResource(R.drawable.riff_bloom);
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

    private String counterOwner = "";

    private boolean counterCharged;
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
                                                labels, page, SystemClock.elapsedRealtime())) {
                                    if (!counterCharged) {
                                        counterCharged = true;
                                        String owner = counterOwner;
                                        workers.execute(() -> {
                                            try (DeviceHold hold = new DeviceHold(owner)) {
                                                hold.completed = counterEpoch == epoch && owner.equals(userId) && a.matches(pkg);
                                                if (hold.completed) ui.post(() -> {
                                                    if (counterEpoch == epoch) displayCount();
                                                });
                                            } catch (Exception error) {
                                                ui.post(() -> { if (counterEpoch == epoch) stopCounter(); });
                                            }
                                        });
                                    } else displayCount();
                                }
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
        if (listeningPill) hideWorkingPill();
        if (cachedCredits == 0) return;
        counterPkg = pkg;
        counterOwner = userId;
        counterCharged = false;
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
        counterOwner = "";
        pendingIndex = -1;
        ui.removeCallbacks(afterScroll);
        ui.removeCallbacks(recheckCounter);
        if (counter != null)
            try {
                wm.removeViewImmediate(counter);
            } catch (Exception ignored) {
            }
        counter = null;
        stopStepCounter();
        stopTimeTracker();
        syncListenPill(HandsFreeService.state);
    }

    private void startAutoScroll(int sec) {
        stopAutoScroll(false);
        if (cachedCredits == 0) return;
        scrollingPkg = RiffAccessibilityService.lastPackage;
        autoScrollIntervalMs = Math.min(20000, Math.max(1200, sec * 1000));
        autoScrolling = true;
        showAutoScrollPill();
        String pkg = scrollingPkg;
        autoScrollTask =
                new Runnable() {
                    int left = 40;
                    final String owner = userId;

                    @Override
                    public void run() {
                        if (!autoScrolling || autoScrollTask != this) return;
                        workers.execute(
                                () -> {
                                    RiffAccessibilityService a = RiffAccessibilityService.instance;
                                    boolean ok = false;
                                    try (DeviceHold first = left == 40 ? new DeviceHold(owner) : null) {
                                        if (first == null) verifyBalance();
                                        if (a != null
                                                && autoScrolling
                                                && autoScrollTask == this
                                                && owner.equals(userId)
                                                && a.matches(pkg))
                                            ok = a.performVerticalSwipe(true);
                                        if (first != null) first.completed = ok;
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
        String ch = "riff_min_v3";
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel =
                    new NotificationChannel(
                            ch, "Riffli Background", NotificationManager.IMPORTANCE_MIN);
            channel.setDescription("Silent background service for Riffli bubble");
            channel.setShowBadge(false);
            channel.setSound(null, null);
            channel.enableVibration(false);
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

        Bitmap largeIcon = BitmapFactory.decodeResource(getResources(), R.drawable.riff_bloom);
        Notification.Builder nb =
                Build.VERSION.SDK_INT >= 26
                        ? new Notification.Builder(this, ch)
                        : new Notification.Builder(this);
        Notification n =
                nb.setSmallIcon(R.drawable.ic_stat_riff)
                        .setColor(0xFFFF5A36)
                        .setOngoing(true)
                        .setOnlyAlertOnce(true)
                        .setVisibility(Notification.VISIBILITY_SECRET)
                        .setContentTitle("Riffli active")
                        .setContentIntent(openPi)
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

    @Override
    public void onConfigurationChanged(android.content.res.Configuration next) {
        super.onConfigurationChanged(next);
        if (bp == null || wm == null || bubble == null || !bubble.isAttachedToWindow()) return;
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        bp.x = Math.max(dp(4), Math.min(bp.x, metrics.widthPixels - bp.width - dp(4)));
        bp.y = Math.max(dp(36), Math.min(bp.y, metrics.heightPixels - bp.height - dp(40)));
        try {
            wm.updateViewLayout(bubble, bp);
        } catch (RuntimeException ignored) {
        }
        repositionWorkingPill();
        repositionCounter();
        repositionPanelUnderBubble();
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
        lastAttach = SystemClock.uptimeMillis();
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
        SharedPreferences coordinates = getSharedPreferences("riff", MODE_PRIVATE);
        int defaultX = coordinates.getInt("bubbleX", Math.max(margin, (screenW - size) / 2));
        int defaultY = coordinates.getInt("bubbleY", dp(44));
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
        RiffBubbleService s = activeInstance;
        if (s == null || !s.visible) return false;
        ImageView icon = s.bubble;
        return icon != null && icon.isAttachedToWindow() && icon.getVisibility() == View.VISIBLE;
    }

    // Voice and screen permission are requested from a foreground activity. A shared
    // still is scoped to this app and consumed only by the next screen question.
    private volatile boolean checkingVoice, preparingVoice;
    private volatile String voiceFrame, voiceFramePackage;
    private volatile long voiceFrameUntil;

    private void discardVoiceFrame() {
        voiceFrame = null;
        voiceFramePackage = null;
        voiceFrameUntil = 0;
    }

    static void checkVoiceBalance() {
        RiffBubbleService s = activeInstance;
        if (s == null || !running || !readyForUtterance()) return;
        String account = userId;
        s.workers.execute(() -> {
            try { s.verifyBalance(); }
            catch (Exception failed) {
                if (account.equals(userId) && s == activeInstance) s.ui.post(s::stopVoice);
            }
        });
    }

    static boolean waitingForVoiceSetup() {
        RiffBubbleService s = activeInstance;
        return s != null && (s.preparingVoice || (s.picking && s.speakAfterFrame == s.requestSeq));
    }

    static boolean readyForUtterance() {
        RiffBubbleService s=activeInstance;
        return voiceAllowed() && s!=null && !s.transcribing && !s.taskInProgress && s.attachment==null && !s.formReview;
    }

    static Point cueOrigin() {
        RiffBubbleService svc = activeInstance;
        if (svc == null || !svc.visible || svc.bubble == null || !svc.bubble.isAttachedToWindow()) return null;
        int[] xy = new int[2];
        svc.bubble.getLocationOnScreen(xy);
        return new Point(xy[0] + svc.bubble.getWidth()/2, xy[1] + svc.bubble.getHeight()/2);
    }

    private android.animation.ValueAnimator bubbleGlide;
    private int savedRestX = Integer.MIN_VALUE, savedRestY = Integer.MIN_VALUE;

    static void glideBubbleTo(float tx, float ty, int ms) {
        RiffBubbleService s = activeInstance;
        if (s == null || !s.visible || s.bubble == null || s.bp == null || s.wm == null) return;
        s.ui.post(() -> {
            if (!s.visible || s.bubble == null || s.bp == null || !s.bubble.isAttachedToWindow()) return;
            android.util.DisplayMetrics dm = s.getResources().getDisplayMetrics();
            int bw = s.bp.width > 0 ? s.bp.width : s.dp(56);
            int bh = s.bp.height > 0 ? s.bp.height : s.dp(56);
            if (s.savedRestX == Integer.MIN_VALUE) {
                s.savedRestX = s.bp.x;
                s.savedRestY = s.bp.y;
            }
            // Offset diagonally beside the target so the bubble visibly moves to click WITHOUT blocking the touch
            int offX = (tx + bw + s.dp(24) < dm.widthPixels) ? s.dp(24) : -(bw + s.dp(24));
            int offY = (ty + bh + s.dp(24) < dm.heightPixels) ? s.dp(20) : -(bh + s.dp(20));
            int destX = Math.max(s.dp(4), Math.min(dm.widthPixels - bw - s.dp(4), Math.round(tx) + offX));
            int destY = Math.max(s.dp(32), Math.min(dm.heightPixels - bh - s.dp(32), Math.round(ty) + offY));
            int startX = s.bp.x;
            int startY = s.bp.y;
            if (s.bubbleGlide != null) s.bubbleGlide.cancel();
            s.bubbleGlide = android.animation.ValueAnimator.ofFloat(0f, 1f);
            s.bubbleGlide.setDuration(Math.max(150, Math.min(340, ms)));
            s.bubbleGlide.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
            s.bubbleGlide.addUpdateListener(anim -> {
                if (s.bubble == null || s.bp == null || !s.bubble.isAttachedToWindow()) return;
                float f = (float) anim.getAnimatedValue();
                s.bp.x = Math.round(startX + (destX - startX) * f);
                s.bp.y = Math.round(startY + (destY - startY) * f);
                try {
                    s.wm.updateViewLayout(s.bubble, s.bp);
                    s.repositionWorkingPill();
                } catch (RuntimeException ignored) {}
            });
            s.bubbleGlide.start();
            s.bubble.animate().scaleX(1.12f).scaleY(1.12f).setDuration(110)
                    .withEndAction(() -> {
                        if (s.bubble != null) s.bubble.animate().scaleX(1f).scaleY(1f).setDuration(110).start();
                    }).start();
        });
    }

    static void parkBubble() {
        RiffBubbleService s = activeInstance;
        if (s == null || s.savedRestX == Integer.MIN_VALUE) return;
        s.ui.post(() -> {
            if (!s.visible || s.bubble == null || s.bp == null || !s.bubble.isAttachedToWindow()) {
                s.savedRestX = Integer.MIN_VALUE;
                return;
            }
            int destX = s.savedRestX;
            int destY = s.savedRestY;
            s.savedRestX = Integer.MIN_VALUE;
            s.savedRestY = Integer.MIN_VALUE;
            int startX = s.bp.x;
            int startY = s.bp.y;
            if (s.bubbleGlide != null) s.bubbleGlide.cancel();
            s.bubbleGlide = android.animation.ValueAnimator.ofFloat(0f, 1f);
            s.bubbleGlide.setDuration(240);
            s.bubbleGlide.setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f));
            s.bubbleGlide.addUpdateListener(anim -> {
                if (s.bubble == null || s.bp == null || !s.bubble.isAttachedToWindow()) return;
                float f = (float) anim.getAnimatedValue();
                s.bp.x = Math.round(startX + (destX - startX) * f);
                s.bp.y = Math.round(startY + (destY - startY) * f);
                try {
                    s.wm.updateViewLayout(s.bubble, s.bp);
                    s.repositionWorkingPill();
                } catch (RuntimeException ignored) {}
            });
            s.bubbleGlide.start();
        });
    }

    static boolean voiceAllowed() {
        RiffBubbleService s = activeInstance;
        return running
                && s != null
                && !s.preparingVoice && !s.picking
                && bubbleShown()
                && cachedCredits != 0
                && !MainActivity.foreground
                && RiffAccessibilityService.dismissedPackage.isEmpty();
    }

    static void syncWallet(int n) {
        cachedCredits = n;
        RiffBubbleService s = activeInstance;
        if (s != null) s.ui.post(()->s.voiceBadge(HandsFreeService.state));
        if (s != null && n > 0) s.creditAlertSent = false;
        if (n == 0 && s != null)
            s.ui.post(
                    () -> {
                        if (cachedCredits != 0) return;
                        if (s.counter != null)
                            Toast.makeText(
                                            s,
                                            "Counted " + s.reels.total + " · Credits used up",
                                            Toast.LENGTH_SHORT)
                                    .show();
                        s.stopCounter();
                        s.stopAutoScroll(false);
                        s.stopService(new Intent(s, HandsFreeService.class));
                        if (s.listeningPill) s.hideWorkingPill();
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

    private volatile int dictationSeq = -1;
    private String dictationOwner = "", dictationPackage = "";

    static void askForDictation() {
        RiffBubbleService s = activeInstance;
        if (s != null) s.ui.postDelayed(s::dictate, 350);
    }

    private void dictate() {
        if (panel == null || picking || taskInProgress || transcribing || !"assistant".equals(activeMode)) return;
        if (cachedCredits <= 0) { showTopUpCard("Check your credits first.", 1); return; }
        if (customInput != null && customInput.length() > 0) {
            setStatus("Finish or clear your typed message before speaking.");
            return;
        }
        clearSpeech();
        hideKeyboardAndUnfocus();
        dictationOwner = userId;
        dictationPackage = capturedPackage;
        int seq = ++requestSeq;
        dictationSeq = seq;
        picking = true;
        panel.setVisibility(View.INVISIBLE);
        try {
            startActivity(new Intent(this, DictationActivity.class).putExtra("seq", seq)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            ui.postDelayed(() -> {
                if (dictationSeq == seq) finishDictation(seq, "", "Tap Mic to try again.");
            }, 45000);
        } catch (RuntimeException e) {
            finishDictation(seq, "", "Couldn't open voice input. Please type instead.");
        }
    }

    static boolean dictationActive(int id) {
        RiffBubbleService s = activeInstance;
        return id >= 0 && running && s != null && s.picking && s.dictationSeq == id
                && s.requestSeq == id && !userId.isEmpty() && userId.equals(s.dictationOwner)
                && !MainActivity.foreground;
    }

    static void finishDictation(int id, String words, String message) {
        RiffBubbleService s = activeInstance;
        if (s == null || id < 0) return;
        s.ui.postDelayed(() -> {
            if (s.dictationSeq != id) return;
            boolean valid = dictationActive(id);
            s.dictationSeq = -1;
            s.picking = false;
            if (s.panel == null) return;
            RiffAccessibilityService reader = RiffAccessibilityService.instance;
            if (!valid || reader == null || !s.dictationPackage.equals(RiffAccessibilityService.lastPackage)
                    || !reader.matches(s.dictationPackage) || s.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
                s.closePanel();
                return;
            }
            s.panel.setVisibility(View.VISIBLE);
            if (words.isEmpty()) { s.setStatus(message); return; }
            s.handlePromptSend(words);
        }, 280);
    }

    static boolean voiceSetupValid(String pkg,int seq) {
        RiffBubbleService s=activeInstance;
        return s!=null && running && cachedCredits!=0 && s.panel!=null && s.bubbleAssistantTheme &&
                pkg!=null && pkg.equals(s.capturedPackage) && seq==s.requestSeq &&
                pkg.equals(RiffAccessibilityService.lastPackage) && !s.picking && !s.taskInProgress &&
                !MainActivity.foreground && !s.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    static void voicePermissionClosed(boolean share,String pkg,int seq) {
        RiffBubbleService s=activeInstance;
        if (s==null) return;
        s.ui.postDelayed(()->{
            if (seq != s.requestSeq) return;
            if(!voiceSetupValid(pkg,seq)) {
                s.preparingVoice = false;
                if (s.panel != null && seq == s.requestSeq) s.panel.setVisibility(View.VISIBLE);
                return;
            }
            s.panel.setVisibility(View.VISIBLE);
            s.voiceBadge(HandsFreeService.state);
            if (share) s.shareScreen(true);
            s.preparingVoice = false;
            if (!s.picking && HandsFreeService.active && s.attachment==null && s.customInput.length()==0) {
                s.closePanel();
                s.syncListenPill(HandsFreeService.state);
            }
        },320);
    }

    static void voiceState(String message) {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(
                    () -> {
                        if (!HandsFreeService.active && s.panel==null && s.visible)
                            s.applyBubbleTheme(!RiffAccessibilityService.lastDetectedChatMode);
                        s.voiceBadge(message);
                        if (message.startsWith("Pause playback") || message.startsWith("Mic busy"))
                            Toast.makeText(s,message,Toast.LENGTH_SHORT).show();
                        if (s.panel != null
                                && s.bubbleAssistantTheme
                                && !s.taskInProgress
                                && !s.transcribing
                                && !s.picking
                                && s.attachment == null
                                && s.status != null
                                && s.status
                                        .getText()
                                        .toString()
                                        .matches(
                                                "(?s)^(Starting voice|Listening|Mic"
                                                        + " |Paused|Live|Heard the wake|Finishing"
                                                        + " your|Voice off|Voice stopped).*"))
                            s.setStatus(message);
                    });
    }

    private TextView transcript, liveDot, moreButton;
    private ImageButton micButton;
    private void stopVoice() {
        discardVoiceFrame();
        clearSpeech();
        stopService(new Intent(this, HandsFreeService.class));
        hideWorkingPill();
    }
    private void toggleTools() {
        if (quickBar != null) quickBar.setVisibility(View.GONE);
        refreshPanelLayout();
    }
    private boolean voiceOpened;
    private volatile int speechEpoch;
    private volatile boolean formReview, transcribing;
    private String lastPrompt = "";
    private String lastContext = "chat";
    private final ArrayDeque<Spoken> waiting = new ArrayDeque<>();
    private final Runnable drainSpeech = this::drainSpeech;

    private static final class Spoken {
        final String app, words, account;
        final byte[] wav;
        final long expires = SystemClock.elapsedRealtime() + 45000;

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
                        s.forgetResults();
                        s.closePanel();
                        s.voiceReceipt = "";
                        s.reviewUntil = 0;
                        s.lastShopQuery = "";
                        s.previous = "";
                    });
    }

    private boolean listeningPill;
    private boolean stepCounterActive;
    private int stepCount;
    private android.hardware.SensorManager stepSensorMgr;
    private android.hardware.SensorEventListener stepListener;
    private long lastAccelStepMs;
    private boolean timeTrackerActive;
    private int timeTrackerSec;
    private Runnable timeTrackerTick;
    private Runnable quickPillClear;

    private void syncListenPill(String state) {
        if (panel != null
                || counter != null
                || stepCounterActive
                || timeTrackerActive
                || timerRemaining > 0
                || taskInProgress
                || !bubbleAssistantTheme
                || !voiceAllowed()
                || !HandsFreeService.active
                || state.startsWith("Voice off")
                || state.startsWith("Voice stopped")) {
            if (listeningPill) hideWorkingPill();
            return;
        }
        String label =
                state.startsWith("Paused")
                        ? "Paused"
                        : state.startsWith("Mic")
                                ? "Check mic"
                                : "Listening";
        displayPill(label, true);
    }

    private void voiceBadge(String state) {
        syncListenPill(state);
        if (liveDot == null) return;
        boolean listening = HandsFreeService.active && bubbleAssistantTheme;
        liveDot.setTextColor(listening ? 0xFF177557 : 0xFF784526);
        liveDot.setText(cachedCredits < 0 ? "" : String.valueOf(cachedCredits));
        liveDot.setContentDescription(cachedCredits < 0 ? "Checking credits" : cachedCredits + " credits left");
        liveDot.setVisibility(bubbleAssistantTheme ? View.VISIBLE : View.GONE);
        if (micButton != null) {
            micButton.setVisibility(View.GONE);
        }
        if(moreButton!=null) moreButton.setVisibility(View.GONE);
    }

    private void sayLine(String text) {
        if (transcript == null) return;
        boolean hide =
                text == null
                        || text.isEmpty()
                        || "reply".equals(activeMode)
                        || text.startsWith("Hey Riff")
                        || text.startsWith("You ");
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
                                "Try “scroll down” or type a command.");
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
                        s.setStatus("Three commands waiting · Say “stop” to cancel");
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
                                    if (activeInstance != RiffBubbleService.this
                                            || !item.account.equals(userId)) {
                                        return;
                                    }
                                    if (words.isEmpty()) {
                                        if (panel != null && compactVoice) closePanel();
                                        syncListenPill(HandsFreeService.state);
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
                                            && item.account.equals(userId)
                                            && !taskInProgress) {
                                        if (panel != null && compactVoice) closePanel();
                                        syncListenPill(HandsFreeService.state);
                                    }
                                });
                    } finally {
                        item.clear();
                        ui.post(
                                () -> {
                                    if (epoch == speechEpoch) {
                                        transcribing = false;
                                        if (!taskInProgress && panel != null && workingPill != null)
                                            showLoading(false, null);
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
        if (panel == null
                && kind != Commands.Kind.STOP
                && kind != Commands.Kind.STOP_COUNT
                && kind != Commands.Kind.VOICE_OFF) {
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
        sayLine("You  ·  " + shorten(command, 140));
    }

    static void windowChanged(String pkg, boolean supported) {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(
                    () -> {
                        if (s.picking) return;
                        s.removePointer();
                        s.forgetResults();
                        s.discardVoiceFrame();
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
        boolean micGranted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (micGranted && p.getBoolean("voiceConsent3", true)) {
            try {
                startForegroundService(new Intent(this, HandsFreeService.class).putExtra("conversation", true));
                return;
            } catch (RuntimeException ignored) {}
        }
        if (!explicit && p.getBoolean("voiceSetup4",false)) return;
        if (checkingVoice || preparingVoice || picking || panel == null || taskInProgress) return;
        checkingVoice = true;
        final int seq = requestSeq;
        final String owner = userId, pkg = capturedPackage;
        workers.execute(() -> {
            try {
                verifyBalance();
                ui.post(() -> {
                    checkingVoice = false;
                    if (voiceSetupValid(pkg, seq) && owner.equals(userId) && customInput.length() == 0)
                        launchVoiceSetup();
                });
            } catch (Exception e) {
                ui.post(() -> {
                    checkingVoice = false;
                    if (seq == requestSeq && owner.equals(userId) && panel != null) problem(e, "");
                });
            }
        });
    }

    private void launchVoiceSetup() {
        try {
            preparingVoice = true;
            if (panel != null) {
                hideKeyboardAndUnfocus();
                panel.setVisibility(View.INVISIBLE);
                ui.postDelayed(
                        () -> {
                            if (panel != null
                                    && !taskInProgress
                                    && !transcribing
                                    && !picking
                                    && panel.getVisibility() == View.INVISIBLE && preparingVoice) {
                                preparingVoice = false;
                                panel.setVisibility(View.VISIBLE);
                            }
                        },
                        45000);
            }
            startActivity(
                    new Intent(this, VoiceCaptureActivity.class)
                            .putExtra("target",capturedPackage).putExtra("seq",requestSeq)
                            .putExtra("canShare",RiffAccessibilityService.instance!=null
                                && !RiffAccessibilityService.instance.home(capturedPackage) && attachment==null)
                            .addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK
                                            | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Exception ex) {
            preparingVoice = false;
            if (panel != null) panel.setVisibility(View.VISIBLE);
            setStatus("Allow voice from an unlocked screen with “enable voice”");
        }
    }

    private void onBubbleTap() {
        long now = SystemClock.uptimeMillis();
        if (now - lastTapHandledAt < 215
                || picking
                || !visible
                || !RiffAccessibilityService.enabledWindow) return;
        lastTapHandledAt = now;
        ui.removeCallbacks(pendingHide);
        visibility.show();
        if (panel != null) {
            compactVoice = false;
            voiceOpened = false;
            if (collapsed) {
                collapsed = false;
                panel.setVisibility(View.VISIBLE);
                hideWorkingPill();
            } else minimizePanel();
            return;
        }
        boolean assistantMode = !RiffAccessibilityService.lastDetectedChatMode
                && ((HandsFreeService.active && bubbleAssistantTheme)
                        || (lastResultMode.equals("assistant") && hasStoredResult(true))
                        || !(lastResultMode.equals("reply") && hasStoredResult(false)));
        activeMode = assistantMode ? "assistant" : "reply";
        capturedPackage = RiffAccessibilityService.lastPackage;
        lastCapturedChat = "";
        applyBubbleTheme(assistantMode);
        openPanel();
        if (panel == null) return;
        if (cachedCredits == 0 && !hasStoredResult(assistantMode)) {
            showTopUpCard("Your balance is empty.", 1);
            return;
        }
        if (assistantMode) {
            if (!HandsFreeService.active && cachedCredits != 0 && running
                    && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                getSharedPreferences("riff", MODE_PRIVATE).edit().putBoolean("voiceConsent3", true).apply();
                try {
                    startForegroundService(new Intent(this, HandsFreeService.class).putExtra("conversation", true));
                } catch (RuntimeException ignored) {}
            }
            restoreAssistant();
        } else restoreDrafts();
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
        if (nextMode.equals(activeMode) || panel == null || taskInProgress) return;
        clearSpeech();
        sayLine("");
        voiceOpened = false;
        requestSeq++;
        taskInProgress = false;
        localAction = false;
        compactVoice = false;
        gestureMode(false);
        // Keep hands-free mic alive while floating bubble stays on screen
        activeMode = nextMode;
        lastPrompt = "";
        lastCapturedChat = "";
        lastContext = "chat";
        customInput.setHint("reply".equals(activeMode) ? "Add a hint or paste a message…" : "Ask or command Riff…");
        boolean assistant = nextMode.equals("assistant");
        applyBubbleTheme(assistant);
        styleModeTabs();
        clearResultsCompact();
        showLoading(false, null);
        customInput.setText("");
        attachment = null;
        clearStill();
        photoBtn.setText("＋ Photo");
        if (toneBar != null) toneBar.setVisibility(assistant ? View.GONE : View.VISIBLE);
        if (quickBar != null) quickBar.setVisibility(View.GONE);
        if (inputRow != null) inputRow.setVisibility(View.VISIBLE);
        if (cachedCredits == 0 && !hasStoredResult(assistant)) {
            showTopUpCard("Your balance is empty.", 1);
            return;
        }
        if (!assistant) {
            restoreDrafts();
        } else {
            if (!HandsFreeService.active && cachedCredits != 0 && running
                    && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                getSharedPreferences("riff", MODE_PRIVATE).edit().putBoolean("voiceConsent3", true).apply();
                try {
                    startForegroundService(new Intent(this, HandsFreeService.class).putExtra("conversation", true));
                } catch (RuntimeException ignored) {}
            }
            restoreAssistant();
        }
    }

    private volatile String frameAccount = "", framePackage = "";
    private ImageView still;

    private int speakAfterFrame=-1;
    private void shareScreen() { shareScreen(false); }
    private void shareScreen(boolean withVoice) {
        if (taskInProgress || picking || panel == null || !"assistant".equals(activeMode)) return;
        if (cachedCredits == 0) {
            showTopUpCard("No credits left.", 1);
            return;
        }
        if (attachment != null) {
            setStatus("Remove the current attachment first.");
            return;
        }
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        if (a == null || a.home(capturedPackage) || !a.matches(capturedPackage)) {
            setStatus("Open an enabled app to share its screen.");
            return;
        }
        clearSpeech();
        hideKeyboardAndUnfocus();
        int seq = ++requestSeq;
        if(HandsFreeService.active && !withVoice) stopVoice();
        speakAfterFrame=withVoice ? seq : -1;
        frameAccount = userId;
        framePackage = capturedPackage;
        picking = true;
        panel.setVisibility(View.INVISIBLE);
        if (bubble != null) bubble.setAlpha(0f);
        try {
            startActivity(
                    new Intent(this, ScreenGrantActivity.class)
                            .putExtra("seq", seq)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException denied) {
            frameReady(seq, null, null);
        }
        ui.postDelayed(
                () -> {
                    if (requestSeq == seq && !framePackage.isEmpty()) frameReady(seq, null, null);
                },
                90000);
    }

    static boolean framePending(int seq) {
        RiffBubbleService s = activeInstance;
        return s != null
                && running
                && s.picking
                && s.requestSeq == seq
                && !s.frameAccount.isEmpty()
                && !s.framePackage.isEmpty()
                && s.frameAccount.equals(userId)
                && s.bubbleAssistantTheme
                && cachedCredits > 0;
    }

    static boolean frameAllowed(int seq) {
        RiffBubbleService s = activeInstance;
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        return s != null && a != null && framePending(seq) && a.safeFrame(s.framePackage);
    }

    static void frameReady(int seq, String jpeg, Bitmap thumb) {
        RiffBubbleService s = activeInstance;
        if (s == null) return;
        s.ui.post(
                () -> {
                    s.visible = true;
                    if (s.bubble != null) {
                        s.bubble.animate().cancel();
                        s.bubble.setAlpha(1f);
                        s.bubble.setScaleX(1f);
                        s.bubble.setScaleY(1f);
                        s.bubble.setVisibility(View.VISIBLE);
                    }
                    if (s.requestSeq != seq || s.framePackage.isEmpty() || !s.picking) return;
                    boolean ok = false;
                    try {
                        ok = jpeg != null && thumb != null && frameAllowed(seq);
                    } catch (RuntimeException ignored) {
                    }
                    String origin = s.framePackage;
                    s.framePackage = "";
                    s.frameAccount = "";
                    s.picking = false;
                    if (s.panel == null || !origin.equals(RiffAccessibilityService.lastPackage)) {
                        s.closePanel();
                        return;
                    }
                    s.panel.setVisibility(View.VISIBLE);
                    if (s.speakAfterFrame == seq) {
                        s.speakAfterFrame = -1;
                        s.discardVoiceFrame();
                        if (ok) {
                            s.voiceFrame = jpeg;
                            s.voiceFramePackage = origin;
                            s.voiceFrameUntil = SystemClock.elapsedRealtime() + 30000;
                            s.ui.postDelayed(() -> {
                                if (SystemClock.elapsedRealtime() >= s.voiceFrameUntil) s.discardVoiceFrame();
                            }, 30100);
                        }
                        if (HandsFreeService.active) {
                            s.closePanel();
                            s.syncListenPill(HandsFreeService.state);
                        } else s.setStatus("Tap the mic to retry or type a command.");
                        return;
                    }
                    if (!ok) { s.setStatus("No screen shared. You can still type."); return; }
                    s.attachment = jpeg;
                    if (s.still != null) {
                        s.still.setImageBitmap(thumb);
                        s.still.setVisibility(View.VISIBLE);
                    }
                    s.setStatus("Screen attached · Tap preview to remove");
                });
    }

    private void clearStill() {
        if (still != null) {
            still.setVisibility(View.GONE);
            still.setImageDrawable(null);
        }
    }

    static void selectedPhoto(int seq, String jpeg) {
        RiffBubbleService s = activeInstance;
        if (s != null)
            s.ui.post(
                    () -> {
                        if (!s.picking
                                || !s.framePackage.isEmpty()
                                || s.requestSeq != seq
                                || s.photoBtn == null) return;
                        s.picking = false;
                        s.clearStill();
                        if (s.panel != null) s.panel.setVisibility(View.VISIBLE);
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
            picking = true;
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

    private void actionStyle(TextView view, boolean wallet) {
        view.setGravity(Gravity.CENTER);
        view.setTextColor(Color.WHITE);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        view.setTextSize(14);
        view.setPadding(dp(8), 0, dp(8), 0);
        GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                wallet ? new int[]{0xFF583841, 0xFF3C2631, 0xFF241F2C} :
                        new int[]{0xFFF86835, 0xFFE04526, 0xFFC12E22});
        surface.setCornerRadius(dp(25));
        surface.setStroke(dp(1), wallet ? 0x77FFD087 : 0x88FFD5A4);
        view.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x45FFFFFF), surface, null));
        view.setElevation(dp(3));
        view.setFilterTouchesWhenObscured(true);
    }

    private void showGenerateReplyButton() {
        if (panel == null || resultsBox == null) return;
        clearResultsCompact();
        if (customInput != null) customInput.setHint("Optional instruction or paste message…");
        setStatus("");
        TextView genBtn = pill("✦   Generate 3 replies  ·  1 credit", true);
        actionStyle(genBtn, false);
        genBtn.setOnClickListener(
                v ->
                        triggerReplyGeneration(
                                "",
                                customInput == null
                                        ? ""
                                        : customInput.getText().toString().trim()));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-1, dp(45));
        glp.topMargin = dp(4);
        resultsBox.addView(genBtn, glp);
        if (resultsScroll != null) resultsScroll.setVisibility(View.VISIBLE);
        refreshPanelLayout();
    }

    private void clearResultsCompact() {
        formReview=false;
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
        styleTab(tabReply, isReply, "#D9481C");
        styleTab(tabAssistant, !isReply, "#BD3825");
        if (sendBtn != null) {
            GradientDrawable sendBg = new GradientDrawable();
            sendBg.setColors(
                    isReply
                            ? new int[] {0xFFFF7B39, 0xFFDB431B}
                            : new int[] {0xFFF25D34, 0xFFBD3825});
            sendBg.setCornerRadius(dp(20));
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

    // ==================== USER COMMAND AND SESSION CONTROLS ====================

    private String pendingReminderSubject = "";
    private String pendingReminderType = "Reminder";

    private void startSkydiveFromLocal(String cmd) {
        if (panel == null) return;
        taskInProgress = false;
        localAction = false;
        activeMode = "assistant";
        runTask(cmd, false);
    }

    private boolean tryHandleReminderCommand(String raw) {
        if (!"assistant".equals(activeMode) || raw == null) return false;
        String lower = raw.toLowerCase(java.util.Locale.ROOT).trim();
        boolean isPendingFollowup = !pendingReminderSubject.isEmpty()
                && (lower.matches(".*\\b(today|tomorrow|kal|aaj|am|pm|\\d{1,2}:\\d{2}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[/-]\\d{1,2})\\b.*"));
        boolean isRemIntent = lower.matches(
                ".*\\b(remind me|set reminder|add reminder|birthday reminder|anniversary reminder|festival reminder|yaad dilana|reminder set|reminder add|birthday set)\\b.*")
                || (lower.contains("birthday") && (lower.contains("remind") || lower.contains("save") || lower.contains("add") || lower.contains("set")));
        if (!isRemIntent && !isPendingFollowup) return false;

        String type = isPendingFollowup ? pendingReminderType : "Reminder";
        if (lower.contains("birthday") || lower.contains("bday")) type = "Birthday";
        else if (lower.contains("anniversary")) type = "Anniversary";
        else if (lower.contains("festival") || lower.contains("diwali") || lower.contains("holi")) type = "Festival";
        else if (lower.contains("event") || lower.contains("meeting")) type = "Event";

        java.util.Calendar cal = java.util.Calendar.getInstance();
        boolean hasDate = false;
        if (lower.contains("tomorrow") || lower.contains("kal")) {
            cal.add(java.util.Calendar.DAY_OF_MONTH, 1);
            hasDate = true;
        } else if (lower.contains("today") || lower.contains("aaj")) {
            hasDate = true;
        }
        java.util.regex.Matcher ymdM = java.util.regex.Pattern.compile("\\b(20\\d{2})-(\\d{1,2})-(\\d{1,2})\\b").matcher(lower);
        java.util.regex.Matcher dmyM = java.util.regex.Pattern.compile("\\b(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b").matcher(lower);
        if (ymdM.find()) {
            cal.set(Integer.parseInt(ymdM.group(1)), Integer.parseInt(ymdM.group(2)) - 1, Integer.parseInt(ymdM.group(3)));
            hasDate = true;
        } else if (dmyM.find()) {
            int d = Integer.parseInt(dmyM.group(1));
            int m = Integer.parseInt(dmyM.group(2));
            int y = dmyM.group(3) != null ? Integer.parseInt(dmyM.group(3)) : cal.get(java.util.Calendar.YEAR);
            if (y < 100) y += 2000;
            cal.set(y, m - 1, d);
            hasDate = true;
        }

        int hour = 9, minute = 0;
        boolean hasTime = false;
        java.util.regex.Matcher tM = java.util.regex.Pattern.compile("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\b").matcher(lower);
        java.util.regex.Matcher t24 = java.util.regex.Pattern.compile("\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b").matcher(lower);
        if (tM.find()) {
            hour = Integer.parseInt(tM.group(1));
            minute = tM.group(2) != null ? Integer.parseInt(tM.group(2)) : 0;
            String ap = tM.group(3);
            if ("pm".equals(ap) && hour < 12) hour += 12;
            if ("am".equals(ap) && hour == 12) hour = 0;
            hasTime = true;
        } else if (t24.find()) {
            hour = Integer.parseInt(t24.group(1));
            minute = Integer.parseInt(t24.group(2));
            hasTime = true;
        }

        String subject = isPendingFollowup ? pendingReminderSubject : raw.replaceAll("(?i)\\b(remind me to|remind me|set a|set|add a|add|birthday|anniversary|festival|reminder|for|on|at|today|tomorrow|aaj|kal|yaad dilana|karo|kar do)\\b", "").replaceAll("\\b\\d{1,2}(:\\d{2})?\\s*(am|pm)?\\b", "").replaceAll("\\s+", " ").trim();
        if (subject.isEmpty()) subject = type;

        if (!hasDate && !hasTime) {
            pendingReminderSubject = subject;
            pendingReminderType = type;
            clearResultsCompact();
            sayLine("You · " + raw);
            TextView q = new TextView(this);
            q.setText("🔔 When should I remind you about “" + subject + "” (" + type + ")?\nTap a quick time below or type/speak a date & time:");
            q.setTextSize(12.5f);
            q.setTextColor(Color.parseColor("#24212B"));
            q.setPadding(dp(10), dp(8), dp(10), dp(8));
            resultsBox.addView(q);

            LinearLayout chips = new LinearLayout(this);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            String[] opts = new String[] {"Today 6:00 PM", "Tomorrow 9:00 AM", "Tomorrow 6:00 PM"};
            for (String opt : opts) {
                TextView ch = new TextView(this);
                ch.setText(opt);
                ch.setTextSize(11.5f);
                ch.setTextColor(Color.parseColor("#784526"));
                ch.setPadding(dp(10), dp(6), dp(10), dp(6));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xFFFFEFE6);
                bg.setCornerRadius(dp(14));
                bg.setStroke(dp(1), 0xFFE8B89E);
                ch.setBackground(bg);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
                clp.rightMargin = dp(6);
                ch.setOnClickListener(v -> handlePromptSend(opt));
                chips.addView(ch, clp);
            }
            resultsBox.addView(chips);
            return true;
        }

        String dateYmd = String.format(java.util.Locale.US, "%04d-%02d-%02d",
                cal.get(java.util.Calendar.YEAR),
                cal.get(java.util.Calendar.MONTH) + 1,
                cal.get(java.util.Calendar.DAY_OF_MONTH));
        String timeHm = String.format(java.util.Locale.US, "%02d:%02d", hour, minute);
        String repeat = ("Birthday".equals(type) || "Anniversary".equals(type) || "Festival".equals(type)) ? "yearly" : "once";
        ReminderScheduler.addQuickReminder(this, subject, type, dateYmd, timeHm, repeat, raw);
        pendingReminderSubject = "";
        pendingReminderType = "Reminder";
        clearResultsCompact();
        sayLine("You · " + raw);
        TextView done = new TextView(this);
        done.setText("🔔 Reminder set!\n" + subject + " (" + type + ")\n" + dateYmd + " at " + timeHm + ("yearly".equals(repeat) ? " · Repeats yearly" : ""));
        done.setTextSize(12.5f);
        done.setTextColor(Color.parseColor("#177557"));
        done.setPadding(dp(10), dp(8), dp(10), dp(8));
        resultsBox.addView(done);
        return true;
    }

    private void handlePromptSend(String raw) {
        String command = raw.trim();
        if (tryHandleReminderCommand(command)) return;
        Commands c = Commands.parse(command);
        if (c.kind == Commands.Kind.START_TRACKER) {
            startTimeTracker();
            return;
        }
        if (c.kind == Commands.Kind.STOP_TRACKER) {
            int tracked = timeTrackerSec;
            stopTimeTracker();
            showQuickToastPill("Tracked " + formatTimer(tracked));
            return;
        }
        if (c.kind == Commands.Kind.START_STEPS) {
            startStepCounter();
            return;
        }
        if (c.kind == Commands.Kind.STOP_STEPS) {
            int finalSteps = stepCount;
            stopStepCounter();
            showQuickToastPill("Steps stopped · " + finalSteps + " steps");
            return;
        }
        if (c.kind == Commands.Kind.BACK || c.kind == Commands.Kind.HOME || c.kind == Commands.Kind.RECENTS) {
            RiffAccessibilityService svc = RiffAccessibilityService.instance;
            if (svc != null) {
                boolean ok = c.kind == Commands.Kind.BACK
                        ? svc.performBack()
                        : c.kind == Commands.Kind.HOME ? svc.performHome() : svc.performRecents();
                showQuickToastPill(ok
                        ? (c.kind == Commands.Kind.BACK ? "Back" : c.kind == Commands.Kind.HOME ? "Home" : "Recents")
                        : "Couldn’t perform navigation");
                return;
            }
        }
        if (c.kind == Commands.Kind.STOP
                || c.kind == Commands.Kind.STOP_COUNT
                || c.kind == Commands.Kind.VOICE_OFF
                || c.kind == Commands.Kind.CLEAR) {
            clearSpeech();
            sayLine("");
            requestSeq++;
            cancelGeneration();
            taskInProgress = false;
            localAction = false;
            gestureMode(false);
            showLoading(false, null);
            clearResultsCompact();
            if (c.kind == Commands.Kind.STOP || c.kind == Commands.Kind.VOICE_OFF) {
                if (RiffAccessibilityService.instance != null) RiffAccessibilityService.instance.cancelCue();
                discardVoiceFrame();
                stopVoice();
                stopAutoScroll(false);
                stopCounter();

            }
            if (c.kind == Commands.Kind.VOICE_OFF) {
                getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", false).apply();
                stopService(new Intent(this, HandsFreeService.class));
                setStatus("Voice off · Type “enable voice” to start");
            } else if (c.kind == Commands.Kind.CLEAR) {
                forgetResults();
                lastShopQuery = "";
                reviewUntil = 0;
                attachment = null;
                clearStill();
                if (photoBtn != null) photoBtn.setText("＋ Photo");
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
        if (cachedCredits == 0) {
            showTopUpCard("Your balance is empty.", 1);
            return;
        }
        if ("reply".equals(activeMode) && c.kind != Commands.Kind.REPLY) {
            // Route explicitly addressed compose commands even if Gmail selected Reply.
            DraftRequest destination = DraftRequest.parse(command);
            if (destination != null && !destination.recipient.isEmpty()) {
                switchMode("assistant");
                runTask(command, false);
            } else triggerReplyGeneration("", command);
            return;
        }
        if (c.kind == Commands.Kind.VOICE_ON) {
            ensureAssistant();
            offerVoice(true);
            return;
        }
        if (c.kind == Commands.Kind.REPLY && !"reply".equals(activeMode)) {
            switchMode("reply");
            if (recentDrafts == null) triggerReplyGeneration("", "");
            return;
        }
        if (c.kind == Commands.Kind.REPLY) {
            triggerReplyGeneration("", "");
            return;
        }
        ensureAssistant();
        FormRequest form=FormRequest.parse(command);
        if(form!=null && attachment==null) { reviewField(form); return; }
        runTask(command, false);
    }

    private void reviewField(FormRequest field) {
        RiffAccessibilityService reader=RiffAccessibilityService.instance;
        if(panel==null || reader==null || resultsBox==null) return;
        hideKeyboardAndUnfocus();
        final String app=RiffAccessibilityService.lastPackage, owner=userId;
        int seq=++requestSeq;
        clearResultsCompact();
        showLoading(false,null);
        android.view.accessibility.AccessibilityNodeInfo target=reader.emptyField(app,field);
        if(target==null) {setStatus("Show one empty "+field.kind+" field on a safe page."); return;}
        formReview=true;
        long expires=SystemClock.elapsedRealtime()+30000;
        setStatus("Review "+field.kind+" in "+app);
        TextView value=new TextView(this);
        value.setText(field.value);
        value.setTextColor(0xFF302620);
        value.setPadding(dp(8),dp(10),dp(8),dp(10));
        resultsBox.addView(value);
        TextView accept=pill("Fill "+field.kind+" · 1 credit",true);
        accept.setGravity(Gravity.CENTER);
        accept.setOnClickListener(v->{
            if(seq!=requestSeq || !owner.equals(userId)) return;
            v.setEnabled(false);
            taskInProgress = true;
            workers.execute(() -> {
                try (DeviceHold hold = new DeviceHold(owner)) {
                    hold.completed = seq == requestSeq && owner.equals(userId)
                            && SystemClock.elapsedRealtime() < expires
                            && reader == RiffAccessibilityService.instance && reader.fillReviewed(app, field, target);
                    ui.post(() -> {
                        if (seq != requestSeq) return;
                        taskInProgress = false;
                        clearResultsCompact();
                        setStatus(hold.completed ? "Field filled. Review before submitting." : "Field changed. Nothing inserted.");
                    });
                } catch (Exception e) {
                    ui.post(() -> { if (seq == requestSeq) problem(e, ""); });
                }
            });
        });
        resultsBox.addView(accept,new LinearLayout.LayoutParams(-1,dp(44)));
        resultsScroll.setVisibility(View.VISIBLE);
        refreshPanelLayout();
        ui.postDelayed(()->{
            if(seq==requestSeq && accept.isAttachedToWindow()){clearResultsCompact();setStatus("Field review expired.");}
        },30000);
    }

    private void openComposer(DraftRequest d, String answer) {
        if (d == null || RiffAccessibilityService.disabledPackages.contains(d.target)
                || getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
        String[] parts = DraftRequest.split(answer, d.gmail);
        String body = parts[1];
        if (body.isEmpty()) return;
        Intent compose;
        if (d.gmail) {
            android.net.Uri address = android.net.Uri.parse("mailto:"
                    + android.net.Uri.encode(d.recipient, "@")
                    + "?subject=" + android.net.Uri.encode(parts[0])
                    + "&body=" + android.net.Uri.encode(body));
            compose = new Intent(Intent.ACTION_SENDTO, address)
                    .putExtra(Intent.EXTRA_EMAIL, new String[]{d.recipient})
                    .putExtra(Intent.EXTRA_SUBJECT, parts[0]).putExtra(Intent.EXTRA_TEXT, body);
        } else if (d.recipient.isEmpty()) {
            compose = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, body);
        } else {
            compose = new Intent(Intent.ACTION_VIEW, new android.net.Uri.Builder()
                    .scheme("whatsapp").authority("send")
                    .appendQueryParameter("phone", d.recipient)
                    .appendQueryParameter("text", body).build());
        }
        try {
            // The destination app owns editing, recipient review and sending.
            startActivity(compose.setPackage(d.target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            setStatus("Review your draft before sending");
            keepReceiptUntil = 0;
        } catch (RuntimeException e) {
            setStatus("Couldn’t open that app. Copy the draft below.");
        }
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
        runTask(raw, reply, null);
    }

    private void runTask(String raw, boolean reply, String expectedContact) {
        if (panel == null || taskInProgress || picking) return;
        removePointer();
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
        final String shared = !reply && photo == null && pkg.equals(voiceFramePackage)
                && SystemClock.elapsedRealtime() < voiceFrameUntil && Commands.screenNeeded(raw) ? voiceFrame : null;
        discardVoiceFrame();
        Commands original = Commands.parse(raw);
        Shortcuts alias =
                original.kind == Commands.Kind.SHORTCUT ? Shortcuts.parse(original.arg) : null;
        String route = raw;
        if (!reply && photo == null && alias != null && !alias.erase && alias.target.isEmpty()) {
            String action =
                    getSharedPreferences("riff-shortcuts", 0).getString(who + "." + alias.name, "");
            if (Shortcuts.permitted(action)) route = action;
        }
        DraftRequest draft = reply || photo != null ? null : DraftRequest.parse(raw);
        if (draft != null) {
            if (!draft.problem.isEmpty()) {
                setStatus(draft.problem);
                customInput.setText(raw);
                return;
            }
            if (RiffAccessibilityService.disabledPackages.contains(draft.target)) {
                setStatus("Enable this app in Riffli before creating a draft.");
                return;
            }
        }
        Commands c = Commands.parse(route);
        if (draft == null && !reply && photo == null && c.kind == Commands.Kind.ASK
                && raw.matches("(?iu)^(?:send|submit|pay|checkout|buy|place order|send it|post it|bhej do|भेज दो|મોકલો)[.!]?$")) {
            setStatus("Review the details and confirm in the app.");
            return;
        }
        boolean local = draft == null && !reply && photo == null && c.kind != Commands.Kind.ASK;
        if (cachedCredits == 0) {
            showTopUpCard("Your balance is empty.", 1);
            return;
        }
        localAction = local;
        taskInProgress = true;
        clearResultsCompact();
        showLoading(
                true,
                reply
                        ? "Reading this conversation…"
                        : local
                                ? switch (c.kind) {
                                    case REELS -> "Opening Instagram Reels…";
                                    case SHORTS -> "Opening YouTube Shorts…";
                                    case OPEN -> "Opening " + shorten(c.arg, 36) + "…";
                                    case PLAN -> "Starting your steps…";
                                    default -> "Running · 1 credit";
                                }
                                : draft != null ? "Writing your draft · 2 credits" : photo != null ? "Working on your photo…" : "Thinking…");
        lastPrompt = raw;
        sayLine(raw.isEmpty() ? "" : "You  ·  " + shorten(raw, 165));
        setStatus(reply ? "Reply · " + tone : "");
        if (local) {
            sendBtn.setText("■");
            sendBtn.setContentDescription("Stop task");
        }
        String history = hasStoredResult(true) && SystemClock.elapsedRealtime() - previousAt < 300000 ? previous : "";
        RiffAccessibilityService a = RiffAccessibilityService.instance;
        workers.execute(
                () -> {
                    try {
                        if (a == null)
                            throw new ApiProblem(
                                    409, "Open an enabled, unlocked app and try again.", 1);
                        if (!a.matches(pkg) && reply)
                            throw new ApiProblem(
                                    409, "Open an enabled, unlocked app and try again.", 1);
                        if (seq != requestSeq || !who.equals(userId)) return;
                        if (local) {
                            if (seq != requestSeq
                                    || !who.equals(userId)
                                    || !a.matches(pkg)) returnOrPause();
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
                                TaskPlan steps = c.kind == Commands.Kind.PLAN ? TaskPlan.parse(c.arg) : null;
                                // Replies pay for the generated set. Cart review pays at selection.
                                if (steps == null || steps.cart || steps.goal == TaskPlan.Goal.DRAFT) {
                                    verifyBalance();
                                    plan(a, pkg, c, seq, who, null);
                                } else {
                                    try (DeviceHold hold = new DeviceHold(who)) {
                                        plan(a, pkg, c, seq, who, hold);
                                    }
                                }
                                return;
                            }
                            String result;
                            if (c.kind == Commands.Kind.START_COUNT || c.kind == Commands.Kind.AUTO
                                    || c.kind == Commands.Kind.HELP) {
                                verifyBalance();
                                if (seq != requestSeq || !who.equals(userId) || !a.matches(pkg)) returnOrPause();
                                result = perform(a, pkg, screen, c, seq);
                            } else {
                                try (DeviceHold hold = new DeviceHold(who)) {
                                    if (seq != requestSeq || !who.equals(userId) || !a.matches(pkg)
                                            || a.checkRestrictedScreen(a.home(pkg) ? "" : a.visibleLabels(), pkg) != null)
                                        returnOrPause();
                                    result = perform(a, pkg, screen, c, seq);
                                    hold.completed = TaskPlan.successfulLocal(result);
                                }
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
                                                    && pkg.equals(
                                                            RiffAccessibilityService.lastPackage)) {
                                                startCounter(pkg, screen);
                                            } else if (c.kind == Commands.Kind.AUTO
                                                    && result != null
                                                    && result.startsWith("Auto-scroll")
                                                    && pkg.equals(
                                                            RiffAccessibilityService.lastPackage)) {
                                                startAutoScroll(
                                                        c.arg.isEmpty()
                                                                ? 6
                                                                : Integer.parseInt(c.arg));
                                            } else if (result != null && !result.isEmpty()) {
                                                Toast.makeText(
                                                                RiffBubbleService.this,
                                                                result,
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                            }
                                            return;
                                        }
                                        if (result == null) {
                                            setStatus("Couldn’t verify this action.");
                                            return;
                                        }
                                        if ((c.kind == Commands.Kind.START_COUNT
                                                        || c.kind == Commands.Kind.AUTO)
                                                && cachedCredits == 0) {
                                            showTopUpCard(
                                                    "No credits left for an active session.", 1);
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
                                        if (c.kind == Commands.Kind.START_COUNT && counter != null
                                                || c.kind == Commands.Kind.AUTO && autoScrolling) {
                                            compactVoice = false;
                                            closePanel();
                                            return;
                                        }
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
                        RiffAccessibilityService.ReplyTarget target = null;
                        if (reply) {
                            boolean home = a.home(pkg);
                            if (expectedContact != null && !a.verifiedChat(pkg, expectedContact))
                                throw new ApiProblem(
                                        409, "The chat changed. No draft requested.", 1);
                            boolean gmail = ScreenContext.GMAIL.equals(pkg);
                            if (!home) target = a.replyTarget(pkg);
                            String chat = home || gmail ? "" : a.readVisibleChat();
                            if (expectedContact != null && !chat.startsWith("VISIBLE_CHAT_ONLY")) {
                                String fallbackChat = a.visibleLabels();
                                if (!fallbackChat.isEmpty()) chat = fallbackChat;
                            }
                            String labels =
                                    home || chat.startsWith("VISIBLE_CHAT_ONLY")
                                            ? ""
                                            : a.visibleLabels();
                            replyKind = ScreenContext.forReply(home, pkg, labels, chat, raw);
                            if (gmail) {
                                if (a.checkRestrictedScreen(labels, pkg) != null)
                                    throw new ApiProblem(403, "Paused on a sensitive screen.", 1);
                                String topic = target == null ? "" : shorten(target.subject, 320);
                                if (!topic.isEmpty() || !raw.isEmpty() || ScreenContext.mailThread(labels)) {
                                    replyKind = "email";
                                    text = !topic.isEmpty() ? "Email subject: " + topic :
                                            ScreenContext.mailThread(labels) ? shorten(labels, 2800) : raw;
                                }
                            }
                            if ("empty".equals(replyKind) && !gmail && !home && expectedContact == null
                                    && a.checkRestrictedScreen(labels,pkg) == null) {
                                String note = a.readVisibleNote(pkg);
                                if (!note.isEmpty()) {
                                    replyKind = "note";
                                    text = note;
                                } else if (labels != null && labels.trim().length() >= 15) {
                                    replyKind = "chat";
                                    text = labels;
                                }
                            }
                            if ("empty".equals(replyKind)) {
                                if (!raw.isEmpty()) {
                                    replyKind = "draft";
                                    text = raw;
                                } else {
                                    String fallbackLabels = labels != null && !labels.isEmpty() ? labels : a.visibleLabels();
                                    if (Build.VERSION.SDK_INT >= 30 && a.checkRestrictedScreen(fallbackLabels, pkg) == null) {
                                        String shot = a.captureScreenshotDataUrl();
                                        if (shot != null) images.add(shot);
                                    }
                                    if (!images.isEmpty() || (fallbackLabels != null && !fallbackLabels.trim().isEmpty())) {
                                        replyKind = "post";
                                        text = fallbackLabels != null ? fallbackLabels : "";
                                    } else {
                                        ui.post(
                                                () -> {
                                                    if (seq != requestSeq || panel == null) return;
                                                    taskInProgress = false;
                                                    showLoading(false, null);
                                                    lastCapturedChat = "";
                                                    lastContext = "draft";
                                                    customInput.setHint("Describe what to write…");
                                                    showGenerateReplyButton();
                                                    setStatus("Show any screen or type a topic to generate replies · No credit used.");
                                                });
                                        return;
                                    }
                                }
                            }
                            if ("post".equals(replyKind)) {
                                if (a.checkRestrictedScreen(labels, pkg) != null)
                                    throw new ApiProblem(403, "Screen help is paused here.", 1);
                                text = labels;
                                if (Build.VERSION.SDK_INT >= 30 && a.matches(pkg)) {
                                    String shot = a.captureScreenshotDataUrl();
                                    if (shot != null) images.add(shot);
                                }
                                if (images.isEmpty() && labels.length() < 50 && raw.isEmpty())
                                    throw new ApiProblem(
                                            422,
                                            "Describe the post to get three comment ideas.",
                                            1);
                            } else if (!"note".equals(replyKind) && !"email".equals(replyKind))
                                text =
                                        "chat".equals(replyKind)
                                                ? (chat.isEmpty() ? labels : chat)
                                                : raw;
                        } else if (draft != null) {
                            // Compose from the explicit instruction only. Don't include screen or contacts.
                            if (a.checkRestrictedScreen(a.home(pkg) ? "" : a.visibleLabels(), pkg) != null)
                                throw new ApiProblem(403, "Paused on a sensitive screen.", 1);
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
                                                pkg, () -> requestSeq == seq && running);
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
                                && !raw.toLowerCase(Locale.ROOT).startsWith("remember ")) {
                            String lbls = a.home(pkg) ? "" : a.visibleLabels();
                            String elems = a.dumpInteractiveElements();
                            text = elems != null && !elems.isEmpty()
                                    ? (lbls.isEmpty() ? "SCREEN_ELEMENTS:\n" + elems : lbls + "\nSCREEN_ELEMENTS:\n" + elems)
                                    : lbls;
                            if (!lbls.isEmpty() && a.checkRestrictedScreen(lbls, pkg) != null)
                                throw new ApiProblem(403, "Screen help is paused here.", 1);
                            if (shared != null || Build.VERSION.SDK_INT >= 30) {
                                String img = shared != null ? shared : a.captureScreenshotDataUrl();
                                if (img != null) images.add(img);
                            }
                            if (Commands.screenNeeded(raw) && !a.home(pkg) && text.isEmpty() && images.isEmpty())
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
                        RiffAccessibilityService.ReplyTarget sourceTarget = target;
                        String snapshot = text;
                        String context = replyKind;
                        JSONObject body =
                                new JSONObject()
                                        .put("mode", reply ? "reply" : "assistant")
                                        .put("replyContext", context)
                                        .put("text", shorten(!reply && text.isEmpty() ? a.dumpInteractiveElements() : text, 8800))
                                        .put("platform", a.home(pkg) ? "Android Home" : pkg)
                                        .put("language", reply ? language : "Auto")
                                        .put("tone", tone)
                                        .put("replyStyle", reply ? replyStyle() : null)
                                        .put(
                                                "replyLength",
                                                reply
                                                        ? getSharedPreferences("riff", MODE_PRIVATE)
                                                                .getString("replyLength", "Short")
                                                        : null)
                                        .put(
                                                "emojiStyle",
                                                reply
                                                        ? getSharedPreferences("riff", MODE_PRIVATE)
                                                                .getString(
                                                                        "emojiStyle",
                                                                        "Match conversation")
                                                        : null)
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
                        if ("note".equals(context) || "post".equals(context)) body.put("language","Auto");
                        if ("note".equals(context)) body.put("autoMemory",false);
                        if (draft != null)
                            body.put("draftKind", draft.gmail ? "gmail" : "whatsapp")
                                .put("text", "")
                                .put("goal", "Compose an unsent draft")
                                .put("custom", draft.prompt).put("autoMemory", false)
                                .put("language", "Auto").put("platform", draft.gmail ? "Gmail" : "WhatsApp");
                        if (draft == null && photo != null) body.put("attachment", photo);
                        if (draft == null && !images.isEmpty()) body.put("images", new JSONArray(images));
                        if (!reply && draft == null
                                && !history.isEmpty()
                                && photo == null
                                && !raw.startsWith("/image ")
                                && !raw.toLowerCase(Locale.ROOT).startsWith("remember ")) body.put("previousSteps", shorten(history, 1200));
                        if (expectedContact != null && !a.verifiedChat(pkg, expectedContact))
                            throw new ApiProblem(
                                    409, "The conversation changed. Tap Reply to refresh.", 1);
                        if (seq != requestSeq || !who.equals(userId)) return;
                        if (reply) ui.post(() -> {
                            if (seq == requestSeq && taskInProgress && panel != null)
                                showLoading(true, "Writing three replies…");
                        });
                        JSONObject response = post(body, 110000, seq);
                        if (seq != requestSeq || !who.equals(userId)) return;
                        JSONArray suggestions = response.getJSONArray("suggestions");
                        int left = response.getInt("creditsRemaining");
                        syncWallet(left);
                        getSharedPreferences("riff", 0).edit().putInt("cachedCredits", left).apply();
                        if (!a.matches(pkg)) returnOrPause();
                        boolean changed = reply && (("chat".equals(context) && !snapshot.equals(a.readVisibleChat()))
                                || (sourceTarget != null && !sourceTarget.sameAs(a.replyTarget(pkg))));
                        String image = response.optString("generatedImageUrl", "");
                        String answer = suggestions.getJSONObject(0).getString("text");
                        if (!reply && answer != null) {
                            String firstLine = answer.split("\r?\n", 2)[0].trim();
                            if (firstLine.matches("(?i)^(?:answer\\s*:|=)\\s*.{1,36}$")) {
                                final String mathPill = "🧮 " + firstLine;
                                ui.post(() -> {
                                    showWorkingPill(mathPill);
                                    ui.postDelayed(() -> {
                                        if (!taskInProgress && !HandsFreeService.active) hideWorkingPill();
                                    }, 9500);
                                });
                            }
                        }
                        final JSONArray aiActions = (!reply && draft == null) ? response.optJSONArray("actions") : null;
                        final boolean continueLoop = (!reply && draft == null) && response.optBoolean("continueLoop", false);
                        final boolean confirmReq = (!reply && draft == null) && response.optBoolean("confirmRequired", false);
                        final String confirmReason = (!reply && draft == null) ? response.optString("confirmReason", "") : "";
                        ui.post(
                                () -> {
                                    if (seq != requestSeq || panel == null || !who.equals(userId))
                                        return;
                                    if (!a.matches(pkg)) {
                                        closePanel();
                                        return;
                                    }
                                    taskInProgress = false;
                                    if (reply) {
                                        lastContext = changed ? "draft" : context;
                                        lastCapturedChat = snapshot;
                                        forgetDrafts();
                                        recentDrafts = suggestions;
                                        draftKind = lastContext;
                                        draftSource = snapshot;
                                        draftOwner = who;
                                        draftPackage = pkg;
                                        draftPrompt = raw;
                                        draftTarget = changed ? null : sourceTarget;
                                        lastResultMode = "reply";
                                        showReplySuggestions(suggestions, left, seq);
                                        if (changed) setStatus("Chat changed · Copy only · " + left + " credits left");
                                    } else {
                                        if (photo != null) {
                                            attachment = null;
                                            clearStill();
                                            if (photoBtn != null) photoBtn.setText("＋ Photo");
                                        }
                                        previous =
                                                photo == null && image.isEmpty()
                                                        ? (history.isEmpty() ? "" : history.substring(Math.max(0,history.length()-305)) + "\n") + "User: "
                                                                + shorten(raw, 320)
                                                                + "\nAssistant: "
                                                                + shorten(answer, 535)
                                                        : "";
                                        previousAt = SystemClock.elapsedRealtime();
                                        if (aiActions != null && aiActions.length() > 0) {
                                            taskInProgress = true;
                                            runSkydiveLoop(
                                                    a,
                                                    who,
                                                    raw,
                                                    tone,
                                                    autoMemory,
                                                    aiActions,
                                                    answer,
                                                    left,
                                                    continueLoop,
                                                    confirmReq,
                                                    confirmReason,
                                                    seq);
                                        } else {
                                            showAssistantAnswer(suggestions, left, seq, image);
                                        }
                                        if (draft != null) {
                                            previous = "";
                                            if (a.matches(pkg) && !a.home(pkg)
                                                    && a.checkRestrictedScreen(a.visibleLabels(), pkg) != null) return;
                                            if (a.matches(pkg)) openComposer(draft, answer);
                                        }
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
                    if (taskInProgress && "assistant".equals(activeMode)) showWorkingPill(label);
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
            RiffAccessibilityService a, String from, Commands c, int seq, String account, DeviceHold hold) {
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
                () -> requestSeq == seq && account.equals(userId) && running && (hold != null || cachedCredits > 0);
        if (dest == null
                || a.home(dest)
                || RiffAccessibilityService.disabledPackages.contains(dest)) {
            finishPlan(seq, "Choose an installed app and enable it in Riffli → Apps.");
            return;
        }
        boolean guided = spec.goal != TaskPlan.Goal.SEARCH;
        if (guided
                && !(spec.goal == TaskPlan.Goal.DRAFT ? TaskPlan.WA : TaskPlan.IG).equals(dest)) {
            finishPlan(seq, "That app could not be verified.");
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
        if (spec.goal == TaskPlan.Goal.SEARCH && !spec.cart) {
            if ("com.android.chrome".equals(dest) || "com.google.android.googlequicksearchbox".equals(dest)) {
                boolean ok = a.webSearch(spec.query);
                if (hold != null) hold.completed = ok;
                finishPlan(seq, ok ? "Searched “" + spec.query + "”" : "Couldn’t open browser search. Open Chrome and search “" + spec.query + "”.");
                return;
            }
            if ("com.google.android.youtube".equals(dest)) {
                boolean ok = a.searchYouTube(spec.query, false);
                if (hold != null) hold.completed = ok;
                finishPlan(seq, ok ? "YouTube search requested · " + spec.query : "Couldn’t open YouTube search. Make sure YouTube is installed and added in Riffli → Apps.");
                return;
            }
            if ("com.spotify.music".equals(dest)) {
                boolean ok = a.playOnSpotify(spec.query);
                if (hold != null) hold.completed = ok;
                finishPlan(seq, ok ? "Spotify request sent · " + spec.query : "Couldn’t open Spotify search. Make sure Spotify is installed and added in Riffli → Apps.");
                return;
            }
        }
        if (!dest.equals(from)) {
            stage(seq, guided ? "1/4 · Opening " + title : "1/3 · Opening " + title);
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
        stage(seq, (guided ? "2/4" : "2/3") + " · Searching");
        String report =
                follow ? "Entered search · " + spec.query : a.search(spec.query, dest, live);
        if (report == null && !follow && live.getAsBoolean()) {
            // Self-heal: if currently inside a sub-screen (e.g. Reels/full video), press Back and retry Search!
            stage(seq, "Finding Search…");
            a.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            SystemClock.sleep(520);
            if (live.getAsBoolean() && a.matches(dest)) {
                report = a.search(spec.query, dest, live);
            }
        }
        if (!follow) rememberQuery(dest, spec.query, report, seq);
        if (!live.getAsBoolean()) return;
        if (report == null) {
            finishPlan(
                    seq,
                    "Tap the Search tab in " + title + " and try again.");
            return;
        }
        boolean searched = report.matches("^(Entered|Submitted).*");
        if (guided && searched) {
            boolean chat = spec.goal == TaskPlan.Goal.DRAFT;
            stage(seq, chat ? "3/4 · Finding chat" : "3/4 · Finding post");
            if (!a.openSearchResult(spec, dest, live)) {
                finishPlan(
                        seq,
                        chat
                                ? "I couldn’t verify a unique contact in the search results. Open"
                                        + " the chat to continue."
                                : "I couldn’t verify a first post in the search results. No post"
                                        + " opened.");
                return;
            }
            stage(seq, chat ? "4/4 · Checking chat" : "4/4 · Checking post");
            if (!a.verifyResult(spec, dest, live)) {
                finishPlan(
                        seq,
                        chat
                                ? "No clear incoming message in a verified chat. Nothing sent."
                                : "I tapped the top result but couldn’t verify the post.");
                return;
            }
            if (!live.getAsBoolean()) return;
            if (!chat) {
                if (hold != null) hold.completed = true;
                finishPlan(
                        seq,
                        "Opened the first visible post for “" + spec.query + "” in Instagram.");
                return;
            }
            ui.post(
                    () -> {
                        if (!live.getAsBoolean() || panel == null) return;
                        if (!dest.equals(RiffAccessibilityService.lastPackage)) {
                            finishPlan(seq, "The chat changed. Nothing sent.");
                            return;
                        }
                        taskInProgress = false;
                        localAction = false;
                        compactVoice = false;
                        capturedPackage = dest;
                        switchMode("reply");
                        runTask("", true, spec.query);
                    });
            return;
        }
        if (!spec.cart || !searched) {
            if (hold != null) hold.completed = searched;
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
                                choice.setText("Add 1 · 1 credit   ·   " + card);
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
                                                        try (DeviceHold add = new DeviceHold(account)) {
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
                                                                                                            userId));
                                                            add.completed = result.startsWith("Tapped Add once.") || result.startsWith("Blinkit reported");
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

    private boolean waitForSkydivePermission(String reason, int seq) {
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicBoolean approved = new java.util.concurrent.atomic.AtomicBoolean(false);
        final String prompt = (reason == null || reason.trim().isEmpty())
                ? "Allow Riff to complete this action?"
                : reason.trim();
        ui.post(() -> {
            if (seq != requestSeq || !running || panel == null || resultsBox == null) {
                latch.countDown();
                return;
            }
            hideWorkingPill();
            panel.setVisibility(View.VISIBLE);
            clearResultsCompact();
            TextView msg = new TextView(this);
            msg.setText(prompt);
            msg.setTextColor(0xFFFFFFFF);
            msg.setTextSize(13.5f);
            msg.setTypeface(Typeface.DEFAULT_BOLD);
            msg.setPadding(dp(4), dp(4), dp(4), dp(8));
            resultsBox.addView(msg);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView allowBtn = pill("✓ Allow", true);
            actionStyle(allowBtn, false);
            TextView cancelBtn = pill("✕ Cancel", false);
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(42), 1f);
            lp1.rightMargin = dp(8);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, dp(42), 1f);
            allowBtn.setOnClickListener(v -> {
                approved.set(true);
                if (panel != null) panel.setVisibility(View.GONE);
                latch.countDown();
            });
            cancelBtn.setOnClickListener(v -> {
                approved.set(false);
                latch.countDown();
            });
            row.addView(allowBtn, lp1);
            row.addView(cancelBtn, lp2);
            resultsBox.addView(row);
            if (resultsScroll != null) resultsScroll.setVisibility(View.VISIBLE);
            refreshPanelLayout();
        });
        try {
            latch.await(90, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {}
        return approved.get() && seq == requestSeq && running;
    }

    private void runSkydiveLoop(
            RiffAccessibilityService a,
            String who,
            String rawGoal,
            String reqTone,
            boolean reqAutoMemory,
            JSONArray firstActions,
            String firstAnswer,
            int firstCredits,
            boolean firstContinue,
            boolean firstConfirmReq,
            String firstConfirmReason,
            int seq) {
        if (a == null || firstActions == null || firstActions.length() == 0) return;
        ui.post(() -> {
            if (seq != requestSeq || !running) return;
            if (panel != null) panel.setVisibility(View.GONE);
            showWorkingPill(shorten(firstAnswer, 38));
        });
        workers.execute(() -> {
            StringBuilder stepLog = new StringBuilder();
            JSONArray curActions = firstActions;
            String lastAnswer = firstAnswer;
            int lastCredits = firstCredits;
            boolean shouldContinue = firstContinue;
            boolean needConfirm = firstConfirmReq;
            String confirmWhy = firstConfirmReason;
            int step = 1;
            int[] actionStats = new int[2];
            try {
                while (seq == requestSeq && running && who.equals(userId)) {
                    if (needConfirm) {
                        if (!waitForSkydivePermission(confirmWhy, seq)) {
                            lastAnswer = "Cancelled at your request.";
                            break;
                        }
                        final String okPill = shorten(lastAnswer, 38);
                        ui.post(() -> {
                            if (seq == requestSeq && running) showWorkingPill(okPill);
                        });
                    }
                    boolean openedApp = executeActionBatch(a, curActions, seq, stepLog, step, actionStats);
                    if (seq != requestSeq || !running || !who.equals(userId)) break;
                    if (!shouldContinue || step >= 15) break;
                    SystemClock.sleep(openedApp ? 880 : 340);
                    if (seq != requestSeq || !running || !who.equals(userId)) break;

                    step++;
                    final int nextStep = step;

                    String curPkg = RiffAccessibilityService.lastPackage;
                    String curLabels = a.home(curPkg) ? "" : a.visibleLabels();
                    if (!curLabels.isEmpty() && a.checkRestrictedScreen(curLabels, curPkg) != null) {
                        lastAnswer = "Paused on a sensitive screen for your safety.";
                        break;
                    }
                    String curElems = a.dumpInteractiveElements();
                    String curText = curElems != null && !curElems.isEmpty()
                            ? (curLabels.isEmpty() ? "SCREEN_ELEMENTS:\n" + curElems : curLabels + "\nSCREEN_ELEMENTS:\n" + curElems)
                            : curLabels;
                    JSONArray nextImages = new JSONArray();
                    if (Build.VERSION.SDK_INT >= 30) {
                        String shot = a.captureScreenshotDataUrl();
                        if (shot != null) nextImages.put(shot);
                    }

                    JSONObject nextBody =
                            new JSONObject()
                                    .put("mode", "assistant")
                                    .put("replyContext", "chat")
                                    .put("stepNumber", nextStep)
                                    .put("text", shorten(curText, 8800))
                                    .put("platform", a.home(curPkg) ? "Android Home" : curPkg)
                                    .put("language", "Auto")
                                    .put("tone", reqTone)
                                    .put("goal", shorten(rawGoal, 1180))
                                    .put("custom", rawGoal)
                                    .put("autoMemory", reqAutoMemory)
                                    .put("previousSteps", shorten(stepLog.toString(), 1200));
                    if (nextImages.length() > 0) nextBody.put("images", nextImages);

                    JSONObject nextResp = post(nextBody, 90000, seq);
                    if (seq != requestSeq || !running || !who.equals(userId)) break;

                    JSONArray nextSug = nextResp.optJSONArray("suggestions");
                    if (nextSug != null && nextSug.length() > 0) {
                        lastAnswer = nextSug.getJSONObject(0).optString("text", lastAnswer);
                    }
                    if (nextResp.has("creditsRemaining")) {
                        lastCredits = nextResp.optInt("creditsRemaining", lastCredits);
                        syncWallet(lastCredits);
                        getSharedPreferences("riff", 0).edit().putInt("cachedCredits", lastCredits).apply();
                    }
                    curActions = nextResp.optJSONArray("actions");
                    shouldContinue = nextResp.optBoolean("continueLoop", false);
                    needConfirm = nextResp.optBoolean("confirmRequired", false);
                    confirmWhy = nextResp.optString("confirmReason", "");

                    final String pillMsg = shorten(lastAnswer, 38);
                    final boolean showPillNow = !needConfirm;
                    ui.post(() -> {
                        if (seq == requestSeq && running && showPillNow) showWorkingPill(pillMsg);
                    });

                    if (curActions == null || curActions.length() == 0) break;
                }
            } catch (Exception e) {
                if (e instanceof ApiProblem) {
                    lastAnswer = e.getMessage() != null ? e.getMessage() : lastAnswer;
                }
            } finally {
                parkBubble();
                String resolvedAnswer = lastAnswer == null ? "" : lastAnswer.trim();
                boolean looksLikeDone = resolvedAnswer.isEmpty()
                        || resolvedAnswer.matches("(?i)^(done|completed|finished|ok|okay)\\.?$");
                if (actionStats[0] > 0 && actionStats[1] == 0 && looksLikeDone) {
                    resolvedAnswer = "I couldn’t complete that automatically on this screen. Open the app first (make sure it’s added in Riffli → Apps) or try one short step like “open YouTube” or “search …”.";
                    looksLikeDone = false;
                }
                final String finalAnswer = resolvedAnswer;
                final int finalCredits = lastCredits;
                final boolean showDetailedPanel = !looksLikeDone && finalAnswer.length() > 48;
                ui.post(() -> {
                    if (seq != requestSeq || !who.equals(userId)) return;
                    taskInProgress = false;
                    hideWorkingPill();
                    if (panel != null) {
                        if (showDetailedPanel) {
                            panel.setVisibility(View.VISIBLE);
                            try {
                                JSONArray done = new JSONArray()
                                        .put(new JSONObject().put("label", "Riff").put("text", finalAnswer));
                                showAssistantAnswer(done, finalCredits, seq, "");
                            } catch (Exception ignored) {
                                setStatus(finalAnswer);
                            }
                        } else {
                            showQuickToastPill(
                                    !finalAnswer.isEmpty()
                                            ? finalAnswer
                                            : "Done");
                        }
                    }
                });
            }
        });
    }

    private boolean executeActionBatch(
            RiffAccessibilityService a,
            JSONArray actions,
            int seq,
            StringBuilder stepLog,
            int step,
            int[] stats) {
        boolean openedApp = false;
        if (a == null || actions == null) return false;
        for (int i = 0; i < actions.length() && i < 6; i++) {
            if (seq != requestSeq || !running) break;
            JSONObject act = actions.optJSONObject(i);
            if (act == null) continue;
            String type = act.optString("type", "").toLowerCase(Locale.ROOT);
            String txt = act.optString("text", "").trim();
            String dir = act.optString("direction", "down").toLowerCase(Locale.ROOT);
            boolean submit = act.optBoolean("submit", false);
            stepLog.append("S").append(step).append(":").append(type);
            if (!txt.isEmpty()) stepLog.append("(").append(shorten(txt, 28)).append(")");
            boolean ok = false;
            if (stats != null) stats[0]++;
            try {
                switch (type) {
                    case "open_app":
                        if (!txt.isEmpty()) {
                            ok = a.openAppByName(txt) || a.clickNodeByQuery(txt);
                            if (ok) openedApp = true;
                            SystemClock.sleep(ok ? 480 : 120);
                        }
                        break;
                    case "click_text":
                        if (!txt.isEmpty()) {
                            ok = a.clickNodeByQuery(txt);
                            SystemClock.sleep(ok ? 240 : 100);
                        }
                        break;
                    case "tap": {
                        float x = (float) act.optDouble("x", -1);
                        float y = (float) act.optDouble("y", -1);
                        if (x >= 0 && y >= 0) {
                            ok = a.tapNormalized(x, y);
                            SystemClock.sleep(220);
                        }
                        break;
                    }
                    case "double_tap": {
                        float x = (float) act.optDouble("x", -1);
                        float y = (float) act.optDouble("y", -1);
                        if (x >= 0 && y >= 0) {
                            ok = a.doubleTapNormalized(x, y);
                            SystemClock.sleep(240);
                        }
                        break;
                    }
                    case "long_press": {
                        float x = (float) act.optDouble("x", -1);
                        float y = (float) act.optDouble("y", -1);
                        if (x >= 0 && y >= 0) {
                            ok = a.longPressNormalized(x, y);
                            SystemClock.sleep(240);
                        }
                        break;
                    }
                    case "swipe": {
                        float x1 = (float) act.optDouble("x", -1);
                        float y1 = (float) act.optDouble("y", -1);
                        float x2 = (float) act.optDouble("x2", -1);
                        float y2 = (float) act.optDouble("y2", -1);
                        if (x1 >= 0 && y1 >= 0 && x2 >= 0 && y2 >= 0) {
                            ok = a.swipeNormalized(x1, y1, x2, y2);
                            SystemClock.sleep(220);
                        }
                        break;
                    }
                    case "draw_path":
                        if (!txt.isEmpty()) {
                            ok = a.drawPathNormalized(txt);
                            SystemClock.sleep(240);
                        }
                        break;
                    case "scroll":
                        ok = a.performVerticalSwipe(!"up".equals(dir));
                        SystemClock.sleep(160);
                        break;
                    case "swipe_left":
                        ok = a.performHorizontalSwipe(true);
                        SystemClock.sleep(160);
                        break;
                    case "swipe_right":
                        ok = a.performHorizontalSwipe(false);
                        SystemClock.sleep(160);
                        break;
                    case "search_in_app":
                        if (!txt.isEmpty()) {
                            String res = a.search(txt, RiffAccessibilityService.lastPackage, () -> seq == requestSeq && running);
                            ok = res != null && res.matches("^(Entered|Submitted).*");
                            SystemClock.sleep(ok ? 280 : 120);
                        }
                        break;
                    case "web_search":
                        if (!txt.isEmpty()) {
                            ok = a.webSearch(txt);
                            if (ok) openedApp = true;
                        }
                        break;
                    case "youtube_search":
                        if (!txt.isEmpty()) {
                            ok = a.searchYouTube(txt, false);
                            if (ok) openedApp = true;
                        }
                        break;
                    case "play_spotify":
                        if (!txt.isEmpty()) {
                            ok = a.playOnSpotify(txt);
                            if (ok) openedApp = true;
                        }
                        break;
                    case "type":
                        if (!txt.isEmpty()) {
                            ok = a.typeText(txt, submit) || a.typeIntoAnyBox(txt, submit);
                            SystemClock.sleep(200);
                        }
                        break;
                    case "back":
                        ok = a.performBack();
                        SystemClock.sleep(220);
                        break;
                    case "home":
                        ok = a.performHome();
                        if (ok) openedApp = true;
                        SystemClock.sleep(280);
                        break;
                    case "volume_up":
                        ok = a.adjustVolume(true);
                        break;
                    case "volume_down":
                        ok = a.adjustVolume(false);
                        break;
                    case "mute":
                        ok = a.adjustMute(false);
                        break;
                    case "unmute":
                        ok = a.adjustMute(true);
                        break;
                    case "open_dialer":
                        if (!txt.isEmpty()) {
                            ok = a.dialNumber(txt);
                            if (ok) openedApp = true;
                        }
                        break;
                    case "skip_forward":
                        ok = a.doubleTapNormalized(820f, 340f);
                        SystemClock.sleep(160);
                        break;
                    case "skip_back":
                        ok = a.doubleTapNormalized(180f, 340f);
                        SystemClock.sleep(160);
                        break;
                    case "wait":
                        SystemClock.sleep(500);
                        ok = true;
                        break;
                    default:
                        break;
                }
            } catch (Exception ignored) {}
            if (ok && stats != null) stats[1]++;
            stepLog.append(ok ? "=OK; " : "=FAILED; ");
        }
        return openedApp;
    }

    private String perform(
            RiffAccessibilityService a, String pkg, String screen, Commands c, int seq) {
        if (seq != requestSeq || !a.matches(pkg)) return "Task paused.";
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
                            + ". Say “run shortcut "
                            + shortcut.name
                            + "”.";
                }
            case NAVIGATE: {
                String navOut = a.navigate(pkg, q, () -> seq == requestSeq && running);
                if (navOut != null && !navOut.isEmpty()) return navOut;
                ui.post(() -> startSkydiveFromLocal("click " + q));
                return "Looking on screen…";
            }
            case HELP:
                return "Speak while Listening is on, or type. Device tasks cost 1 credit.\n\n"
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
                return a.playMove(pkg, q, () -> seq == requestSeq && running);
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
            case START_TRACKER:
                ui.post(this::startTimeTracker);
                return "Time tracker started.";
            case STOP_TRACKER:
                int tracked = timeTrackerSec;
                ui.post(this::stopTimeTracker);
                return "Tracked " + formatTimer(tracked) + ".";
            case START_STEPS:
                ui.post(this::startStepCounter);
                return "Step counter started.";
            case STOP_STEPS:
                int finalSteps = stepCount;
                ui.post(this::stopStepCounter);
                return "Step counter stopped (" + finalSteps + " steps).";
            case START_COUNT:
                return ReelCounter.feed(pkg, screen)
                        ? "Counting from this video · Tap × to stop"
                        : "Open a Reel or Short with playback controls visible.";
            case AUTO:
                return "Auto-scroll · Up to 40 swipes. Tap Stop anytime.";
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
                    SystemClock.sleep(120);
                    if (seq != requestSeq || !a.matches(pkg)) return "Screen changed after swipe.";
                    if (!a.home(pkg) && !screen.equals(a.visibleLabels())) return "Done.";
                    return "Swipe delivered. I couldn’t verify a screen change.";
                }
            case TIMER: {
                int secs = 0;
                try { secs = Integer.parseInt(q); } catch (Exception ignored) {}
                if (secs > 0) {
                    startFloatingTimer(secs);
                    return "Timer started: " + formatTimer(secs);
                }
                return "Tell me a duration like 2 min timer.";
            }
            case SKIP_FWD:
                return a.doubleTapNormalized(820f, 340f) ? "Skipped 10s forward." : "Couldn’t skip.";
            case SKIP_BACK:
                return a.doubleTapNormalized(180f, 340f) ? "Rewound 10s." : "Couldn’t rewind.";
            case AUTO_LEFT:
            case AUTO_RIGHT: {
                final boolean swipeLeft = c.kind == Commands.Kind.AUTO_LEFT;
                ui.post(() -> {
                    if (panel != null) closePanel();
                    showWorkingPill(swipeLeft ? "Auto left swipe · Tap to stop" : "Auto right swipe · Tap to stop");
                });
                workers.execute(() -> {
                    for (int k = 0; k < 40 && seq == requestSeq && running; k++) {
                        a.performHorizontalSwipe(swipeLeft);
                        SystemClock.sleep(850);
                    }
                    ui.post(() -> {
                        if (seq == requestSeq) hideWorkingPill();
                    });
                });
                return swipeLeft ? "Auto left swipe started." : "Auto right swipe started.";
            }
            case ALARM:
                return a.setAlarm(q)
                        ? "Alarm set for " + q + "."
                        : "Couldn’t open Clock to set alarm.";
            case CALENDAR:
                return a.addCalendarEvent(q)
                        ? "Opened Calendar to save “"
                                + (q.isEmpty() ? "Event" : shorten(q, 45))
                                + "”."
                        : "No calendar app available.";
            case SETTINGS:
                return a.openSettingsPage(q)
                        ? "Opened requested Settings."
                        : "Settings unavailable.";
            case CALL:
                return a.dialNumber(q) ? "Opened dialer for " + q + "." : "Dialer unavailable.";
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
                                () -> requestSeq == seq && running)
                        ? "Selected the video tab."
                        : "Couldn’t verify the video tab. Check the app is enabled.";
            case OPEN:
                {
                    String link = Commands.uniqueUrl(q);
                    if (link != null)
                        return a.openUrlInBrowser(link)
                                ? "Browser requested."
                                : "No browser available.";
                    String res = a.openVerified(q);
                    if (res.startsWith("Couldn’t open") && !a.home(pkg) && a.clickNodeByQuery(q)) {
                        return "Tapped " + q + ".";
                    }
                    return res;
                }
            case VOL_UP:
                return a.adjustVolume(true) ? "Volume increased." : "Couldn’t change volume.";
            case VOL_DOWN:
                return a.adjustVolume(false) ? "Volume decreased." : "Couldn’t change volume.";
            case TYPE:
                return (a.typeText(q, false) || a.typeIntoAnyBox(q, false))
                        ? "Inserted into box. Review before sending."
                        : "Tap the message box once, then retry.";
            case SEARCH:
            case JOBS:
                {
                    String report = a.search(q, pkg, () -> requestSeq == seq && running);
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
                    if (a.clickNodeByQuery("Search")) {
                        SystemClock.sleep(320);
                        if (a.typeIntoAnyBox(q, true)) return "Searched “" + shorten(q, 60) + "”.";
                    }
                    return a.webSearch(q)
                            ? "Opened web search for “" + shorten(q, 60) + "”."
                            : "Tap the search bar once and retry.";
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
                return a.navigate(pkg, q, () -> seq == requestSeq && running);
            case LONG_PRESS:
                return a.namedGesture(pkg, q, null, () -> seq == requestSeq && running);
            case DRAG:
                String[] pair = q.split(" to ", 2);
                return a.namedGesture(
                        pkg, pair[0], pair[1], () -> seq == requestSeq && running);
            case NOTE:
                return a.createNote(q) ? "Opened Notes with your note." : "No Notes app found.";
            case MATH: {
                String ans = evalSimpleMath(q);
                ui.post(() -> {
                    showWorkingPill("🧮 = " + ans);
                    ui.postDelayed(() -> {
                        if (!taskInProgress && !HandsFreeService.active) hideWorkingPill();
                    }, 9000);
                });
                return "= " + ans;
            }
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
            snapBubbleTopCenter();
            computePanelPosition(panelLp.width);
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

    private String evalSimpleMath(String expr) {
        try {
            String s =
                    expr.toLowerCase(Locale.ROOT)
                            .replace("×", "*")
                            .replace("x", "*")
                            .replace("÷", "/")
                            .trim();
            java.util.regex.Matcher pm =
                    java.util.regex.Pattern.compile(
                                    "(\\d+(?:\\.\\d+)?)\\s*(?:%|percent"
                                            + " of)\\s*(?:of\\s+)?(\\d+(?:\\.\\d+)?)")
                            .matcher(s);
            if (pm.matches()) {
                double pct = Double.parseDouble(pm.group(1));
                double base = Double.parseDouble(pm.group(2));
                return formatMathNum((pct / 100.0) * base);
            }
            double ans = new MathParser(s).parse();
            if (Double.isNaN(ans) || Double.isInfinite(ans)) return "Undefined";
            return formatMathNum(ans);
        } catch (Exception ignored) {
        }
        return "Couldn’t calculate that.";
    }

    private static String formatMathNum(double ans) {
        if (Math.abs(ans - Math.rint(ans)) < 1e-9 && Math.abs(ans) < 1e15) {
            return String.valueOf((long) Math.rint(ans));
        }
        return String.format(Locale.US, "%.4f", ans).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private static final class MathParser {
        private final String s;
        private int pos = -1, ch;
        MathParser(String s) { this.s = s; nextChar(); }
        private void nextChar() { ch = (++pos < s.length()) ? s.charAt(pos) : -1; }
        private boolean eat(int c) {
            while (ch == ' ') nextChar();
            if (ch == c) { nextChar(); return true; }
            return false;
        }
        double parse() {
            double x = parseExpression();
            while (ch == ' ') nextChar();
            if (pos < s.length()) throw new IllegalArgumentException();
            return x;
        }
        private double parseExpression() {
            double x = parseTerm();
            for (;;) {
                if (eat('+')) x += parseTerm();
                else if (eat('-')) x -= parseTerm();
                else return x;
            }
        }
        private double parseTerm() {
            double x = parseFactor();
            for (;;) {
                if (eat('*')) x *= parseFactor();
                else if (eat('/')) {
                    double d = parseFactor();
                    x = (d == 0) ? Double.NaN : x / d;
                } else return x;
            }
        }
        private double parseFactor() {
            if (eat('+')) return parseFactor();
            if (eat('-')) return -parseFactor();
            double x;
            int start = pos;
            if (eat('(')) {
                x = parseExpression();
                if (!eat(')')) throw new IllegalArgumentException();
            } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                x = Double.parseDouble(s.substring(start, pos));
            } else {
                throw new IllegalArgumentException();
            }
            if (eat('^')) x = Math.pow(x, parseFactor());
            return x;
        }
    }

    private TextView toolChip(String label, View.OnClickListener action) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextColor(0xFF4E342E);
        chip.setTextSize(12);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        chip.setPadding(dp(10), dp(7), dp(10), dp(7));
        chip.setMinHeight(dp(32));
        chip.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE8F5EBDF);
        bg.setCornerRadius(dp(20));
        chip.setBackground(bg);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMargins(0, dp(5), dp(5), 0);
        chip.setLayoutParams(params);
        chip.setOnClickListener(action);
        return chip;
    }

    private void openPanel() {
        if (panel != null) return;
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable bg = new GradientDrawable();
        bg.setColors(new int[] {0xFCFFFCF7, 0xF5FFF5EA});
        bg.setOrientation(GradientDrawable.Orientation.TL_BR);
        bg.setCornerRadius(dp(24));
        bg.setStroke(dp(1), 0xE0FFFFFF);
        panel.setClipToOutline(true);
        panel.setBackground(bg);
        panel.setElevation(dp(14));

        // Top row: Mascot + Reply/Assistant tabs + Live dot + Close (compact classic layout)
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        panelMascot = new ImageView(this);
        panelMascot.setImageResource(
                "assistant".equals(activeMode) ? R.drawable.riff_arrow : R.drawable.riff_bloom);
        panelMascot.setVisibility(View.GONE);
        top.addView(panelMascot, new LinearLayout.LayoutParams(dp(29), dp(29)));

        LinearLayout modeWrap = new LinearLayout(this);
        modeWrap.setOrientation(LinearLayout.HORIZONTAL);
        modeWrap.setPadding(dp(2), dp(2), dp(2), dp(2));
        GradientDrawable mwBg = new GradientDrawable();
        mwBg.setColor(0xFFF0E9E2);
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
        tabAssistant.setContentDescription("Assistant. Tap again for photo, screen and voice options.");
        tabAssistant.setOnClickListener(v -> {
            if ("assistant".equals(activeMode)) toggleTools();
            else switchMode("assistant");
        });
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
        close.setContentDescription("Minimize panel. Keep current results");
        close.setText("✕");
        close.setTextSize(15);
        close.setTextColor(Color.parseColor("#6B6472"));
        close.setPadding(dp(8), dp(2), dp(4), dp(2));
        close.setOnClickListener(v -> minimizePanel());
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
                        // Choosing a tone must not spend a credit. Generate or Again does.
                        if (recentDrafts != null && cachedCredits != 0)
                            setStatus(tone + " selected · Tap Regenerate for new replies");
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

        quickBar = new HorizontalScrollView(this);
        quickBar.setHorizontalScrollBarEnabled(false);
        LinearLayout tools = new LinearLayout(this);
        photoBtn = toolChip("＋ Photo", v -> choosePhoto());
        tools.addView(toolChip("Speak once", v -> { stopVoice(); ui.postDelayed(this::dictate,320); }));
        tools.addView(photoBtn);
        tools.addView(toolChip("Share screen", v -> shareScreen()));
        quickBar.addView(tools);
        quickBar.setVisibility(View.GONE);
        panel.addView(quickBar, new LinearLayout.LayoutParams(-1, -2));
        still = new ImageView(this);
        still.setVisibility(View.GONE);
        still.setScaleType(ImageView.ScaleType.FIT_CENTER);
        still.setContentDescription("Captured still. Tap to remove.");
        still.setOnClickListener(v -> choosePhoto());
        panel.addView(still, new LinearLayout.LayoutParams(-1, dp(98)));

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
        customInput.setHint("reply".equals(activeMode) ? "Add a hint or paste a message…" : "Ask or command Riff…");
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
                    if (taskInProgress || transcribing) {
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
        moreButton=new TextView(this);
        moreButton.setText("＋");
        moreButton.setTextSize(21);
        moreButton.setGravity(Gravity.CENTER);
        moreButton.setTextColor(0xFF7B4633);
        moreButton.setContentDescription("Screen, photo and voice options");
        moreButton.setOnClickListener(v -> toggleTools());
        moreButton.setVisibility(View.GONE);
        inputRow.addView(moreButton,new LinearLayout.LayoutParams(dp(34),dp(40)));
        inputRow.addView(customInput, ilp);
        micButton=new ImageButton(this);
        micButton.setScaleType(ImageView.ScaleType.FIT_CENTER);
        micButton.setPadding(dp(8),dp(8),dp(6),dp(8));
        micButton.setBackgroundColor(Color.TRANSPARENT);
        micButton.setOnClickListener(v->{
            if (HandsFreeService.active) {
                getSharedPreferences("riff", MODE_PRIVATE).edit().putBoolean("voiceConsent3", false).apply();
                stopVoice();
                voiceBadge("Voice paused");
            } else if (attachment != null) {
                dictate();
            } else {
                getSharedPreferences("riff", MODE_PRIVATE).edit().putBoolean("voiceConsent3", true).apply();
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED
                        && cachedCredits != 0 && running) {
                    try {
                        startForegroundService(new Intent(this, HandsFreeService.class).putExtra("conversation", true));
                        voiceBadge("Listening");
                        return;
                    } catch (RuntimeException ignored) {}
                }
                offerVoice(true);
            }
        });
        micButton.setOnLongClickListener(v->{stopVoice();ui.postDelayed(this::dictate,320);return true;});
        micButton.setImageResource(android.R.drawable.ic_btn_speak_now);
        micButton.setVisibility(View.GONE);
        inputRow.addView(micButton,new LinearLayout.LayoutParams(dp(36),dp(40)));
        voiceBadge(HandsFreeService.state);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(40), dp(38));
        slp.leftMargin = dp(6);
        inputRow.addView(sendBtn, slp);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(7);
        panel.addView(inputRow, rowLp);

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int panelW = Math.min(dp(330), screenW - dp(20));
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

        snapBubbleTopCenter();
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

    private void snapBubbleTopCenter() {
        if (bubble == null || bp == null || wm == null) return;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int size = (bubble.getWidth() > 0) ? bubble.getWidth() : dp(48);
        bp.x = Math.max(dp(8), (screenW - size) / 2);
        bp.y = dp(38);
        try {
            wm.updateViewLayout(bubble, bp);
            repositionWorkingPill();
        } catch (Exception ignored) {}
    }

    private void computePanelPosition(int panelW) {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int bh = (bubble != null && bubble.getHeight() > 0) ? bubble.getHeight() : dp(48);
        int by = bp != null ? bp.y : dp(38);
        int x = Math.max(dp(10), Math.min(screenW - panelW - dp(10), (screenW - panelW) / 2));
        int y = Math.max(dp(44), Math.min(screenH - dp(240), by + Math.max(bh, dp(48)) + dp(6)));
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
        displayPill(label, false);
    }

    private void displayPill(String label, boolean listening) {
        if (!visible || !running) return;
        if (panel != null && panel.getVisibility() == View.VISIBLE) {
            hideWorkingPill();
            return;
        }
        listeningPill = listening;
        if (wm == null || bubble == null || bp == null) return;
        String txt = (label == null || label.trim().isEmpty()) ? "Working…" : label.trim();
        if (workingPill == null) {
            workingPill = new TextView(this);
            workingPill.setTextSize(12);
            workingPill.setSingleLine(true);
            workingPill.setGravity(Gravity.CENTER);
            workingPill.setEllipsize(android.text.TextUtils.TruncateAt.END);
            workingPill.setTypeface(Typeface.DEFAULT_BOLD);
            workingPill.setTextColor(Color.WHITE);
            workingPill.setPadding(dp(13), dp(9), dp(13), dp(9));
            workingPill.setMinHeight(dp(36));
            GradientDrawable bg = new GradientDrawable();
            bg.setColors(new int[] {0xE04A464A, 0xE8232228, 0xEE2E2827});
            bg.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
            bg.setCornerRadius(dp(999));
            bg.setStroke(dp(1), 0x7AFFFFFF);
            workingPill.setBackground(bg);
            workingPill.setElevation(dp(10));
            workingPill.setOnClickListener(
                    v -> {
                        if (listeningPill) {
                            getSharedPreferences("riff", MODE_PRIVATE)
                                    .edit()
                                    .putBoolean("voiceConsent3", false)
                                    .apply();
                            clearSpeech();
                            stopService(new Intent(this, HandsFreeService.class));
                            hideWorkingPill();
                            return;
                        }
                        if (stepCounterActive) {
                            stopStepCounter();
                            return;
                        }
                        if (timeTrackerActive) {
                            int tracked = timeTrackerSec;
                            stopTimeTracker();
                            showQuickToastPill("Tracked " + formatTimer(tracked));
                            return;
                        }
                        ++requestSeq;
                        stopFloatingTimer();
                        parkBubble();
                        if (RiffAccessibilityService.instance != null)
                            RiffAccessibilityService.instance.cancelCue();
                        clearSpeech();
                        taskInProgress = false;
                        localAction = false;
                        compactVoice = false;
                        gestureMode(false);
                        stopAutoScroll(false);
                        showLoading(false, null);
                        hideWorkingPill();
                        if (panel != null) {
                            panel.setVisibility(View.VISIBLE);
                            setStatus("Stopped · Check the current screen");
                        }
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
            android.text.SpannableString capsule = new android.text.SpannableString((listening ? "●  " : "◉  ") + txt + (listening ? "   ■" : "   ×"));
        capsule.setSpan(new android.text.style.ForegroundColorSpan(listening ? 0xFFFF7A59 : 0xFFFFB568),0,1,0);
        workingPill.setText(capsule);
            workingPill.setContentDescription(
                    txt + (listening ? ". Tap to stop voice" : ". Tap to cancel"));
            repositionWorkingPill();
            try {
                wm.addView(workingPill, workingPillLp);
            } catch (Exception ignored) {
                workingPill = null;
                return;
            }
        }
        android.text.SpannableString capsule = new android.text.SpannableString((listening ? "●  " : "◉  ") + txt + (listening ? "   ■" : "   ×"));
        capsule.setSpan(new android.text.style.ForegroundColorSpan(listening ? 0xFFFF7A59 : 0xFFFFB568),0,1,0);
        workingPill.setText(capsule);
        workingPill.setContentDescription(
                txt + (listening ? ". Tap to stop voice" : ". Tap to cancel"));
        if (counter != null) counter.setVisibility(View.INVISIBLE);
        workingPill.setVisibility(View.VISIBLE);
        repositionWorkingPill();
    }

    private void repositionWorkingPill() {
        if (workingPill == null || workingPillLp == null || bp == null || wm == null) return;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int bw = (bubble != null && bubble.getWidth() > 0) ? bubble.getWidth() : dp(48);
        int bh = (bubble != null && bubble.getHeight() > 0) ? bubble.getHeight() : dp(48);
        int inset = dp(6);
        int maxWidth = Math.max(1, screenW - 2 * inset);
        int screenH = getResources().getDisplayMetrics().heightPixels;
        workingPill.measure(
                View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int measured = workingPill.getMeasuredWidth(), height = workingPill.getMeasuredHeight();
        workingPillLp.width = measured;
        workingPillLp.x = BubbleVisibility.alignPill(bp.x, bw, measured, screenW, inset);
        int below = bp.y + bh + dp(4);
        workingPillLp.y =
                below + height > screenH - dp(40) ? Math.max(dp(32), bp.y - height - dp(4)) : below;
        if (!workingPill.isAttachedToWindow()) return;
        try {
            wm.updateViewLayout(workingPill, workingPillLp);
        } catch (Exception ignored) {
        }
    }

    private int timerRemaining = 0;
    private Runnable timerTick;

    private static String formatTimer(int s) {
        int h = s / 3600;
        int m = (s % 3600) / 60;
        int sec = s % 60;
        return h > 0
                ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.US, "%02d:%02d", m, sec);
    }

    private void startFloatingTimer(int totalSeconds) {
        ui.post(() -> {
            stopFloatingTimer();
            timerRemaining = totalSeconds;
            if (panel != null) closePanel();
            timerTick = new Runnable() {
                @Override
                public void run() {
                    if (!running || timerRemaining <= 0) {
                        if (running && timerRemaining == 0) {
                            showWorkingPill("⏱ Timer done!");
                            try {
                                android.os.Vibrator v = getSystemService(android.os.Vibrator.class);
                                if (v != null) {
                                    if (Build.VERSION.SDK_INT >= 26)
                                        v.vibrate(android.os.VibrationEffect.createOneShot(450, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
                                    else v.vibrate(450);
                                }
                            } catch (Exception ignored) {}
                            ui.postDelayed(() -> {
                                if (timerRemaining <= 0) hideWorkingPill();
                            }, 3500);
                        }
                        timerTick = null;
                        return;
                    }
                    showWorkingPill("⏱ " + formatTimer(timerRemaining));
                    timerRemaining--;
                    ui.postDelayed(this, 1000);
                }
            };
            ui.post(timerTick);
        });
    }

    private void stopFloatingTimer() {
        if (timerTick != null) {
            ui.removeCallbacks(timerTick);
            timerTick = null;
        }
        timerRemaining = -1;
    }

    private void startStepCounter() {
        ui.post(() -> {
            stopStepCounter();
            stepCount = 0;
            stepCounterActive = true;
            if (panel != null) closePanel();
            showWorkingPill("👟 0 steps · Tap to stop");
            try {
                stepSensorMgr = (android.hardware.SensorManager) getSystemService(SENSOR_SERVICE);
                if (stepSensorMgr == null) return;
                android.hardware.Sensor detector = stepSensorMgr.getDefaultSensor(android.hardware.Sensor.TYPE_STEP_DETECTOR);
                if (detector != null) {
                    stepListener = new android.hardware.SensorEventListener() {
                        @Override
                        public void onSensorChanged(android.hardware.SensorEvent event) {
                            if (!stepCounterActive || !running) return;
                            stepCount++;
                            ui.post(() -> {
                                if (stepCounterActive && running)
                                    showWorkingPill("👟 " + stepCount + " steps · Tap to stop");
                            });
                        }
                        @Override public void onAccuracyChanged(android.hardware.Sensor s, int acc) {}
                    };
                    stepSensorMgr.registerListener(stepListener, detector, android.hardware.SensorManager.SENSOR_DELAY_UI);
                } else {
                    android.hardware.Sensor accel = stepSensorMgr.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER);
                    if (accel != null) {
                        stepListener = new android.hardware.SensorEventListener() {
                            @Override
                            public void onSensorChanged(android.hardware.SensorEvent event) {
                                if (!stepCounterActive || !running || event.values == null || event.values.length < 3) return;
                                double mag = Math.sqrt(
                                        event.values[0] * event.values[0]
                                                + event.values[1] * event.values[1]
                                                + event.values[2] * event.values[2]);
                                long now = SystemClock.elapsedRealtime();
                                if (mag > 12.2 && (now - lastAccelStepMs) > 380) {
                                    lastAccelStepMs = now;
                                    stepCount++;
                                    ui.post(() -> {
                                        if (stepCounterActive && running)
                                            showWorkingPill("👟 " + stepCount + " steps · Tap to stop");
                                    });
                                }
                            }
                            @Override public void onAccuracyChanged(android.hardware.Sensor s, int acc) {}
                        };
                        stepSensorMgr.registerListener(stepListener, accel, android.hardware.SensorManager.SENSOR_DELAY_NORMAL);
                    }
                }
            } catch (Exception ignored) {
            }
        });
    }

    private void stopStepCounter() {
        stepCounterActive = false;
        if (stepSensorMgr != null && stepListener != null) {
            try {
                stepSensorMgr.unregisterListener(stepListener);
            } catch (Exception ignored) {
            }
        }
        stepListener = null;
        if (timerRemaining <= 0 && !timeTrackerActive) hideWorkingPill();
        syncListenPill(HandsFreeService.state);
    }

    private void startTimeTracker() {
        ui.post(() -> {
            stopTimeTracker();
            timeTrackerSec = 0;
            timeTrackerActive = true;
            if (panel != null) closePanel();
            timeTrackerTick = new Runnable() {
                @Override
                public void run() {
                    if (!running || !timeTrackerActive) return;
                    showWorkingPill("⏳ " + formatTimer(timeTrackerSec) + " · Tap to stop");
                    timeTrackerSec++;
                    ui.postDelayed(this, 1000);
                }
            };
            ui.post(timeTrackerTick);
        });
    }

    private void stopTimeTracker() {
        timeTrackerActive = false;
        if (timeTrackerTick != null) {
            ui.removeCallbacks(timeTrackerTick);
            timeTrackerTick = null;
        }
        if (timerRemaining <= 0 && !stepCounterActive) hideWorkingPill();
        syncListenPill(HandsFreeService.state);
    }

    private void showAssistantQuickTools() {
        if (resultsBox == null) return;
        resultsBox.removeAllViews();
        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(2), dp(4), dp(2), dp(4));
        String[][] tools = new String[][] {
            {HandsFreeService.active ? "🎙 Mic On" : "🎙 Listen", "voice"},
            {"⏱ 1m Timer", "timer"},
            {"⏳ Tracker", "tracker"},
            {"🎬 Reels", "reels"}
        };
        for (String[] t : tools) {
            TextView chip = new TextView(this);
            chip.setText(t[0]);
            chip.setTextSize(12);
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setTextColor(Color.parseColor("#2A221E"));
            chip.setPadding(dp(12), dp(8), dp(12), dp(8));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xF0FFFFFF);
            bg.setCornerRadius(dp(999));
            bg.setStroke(dp(1), 0x26000000);
            chip.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(7);
            final String action = t[1];
            chip.setOnClickListener(v -> {
                if ("voice".equals(action)) {
                    if (HandsFreeService.active) {
                        getSharedPreferences("riff", MODE_PRIVATE).edit().putBoolean("voiceConsent3", false).apply();
                        clearSpeech();
                        stopService(new Intent(this, HandsFreeService.class));
                        hideWorkingPill();
                        showAssistantQuickTools();
                    } else {
                        getSharedPreferences("riff", MODE_PRIVATE).edit().putBoolean("voiceConsent3", true).apply();
                        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                                == android.content.pm.PackageManager.PERMISSION_GRANTED
                                && cachedCredits != 0 && running) {
                            try {
                                startForegroundService(new Intent(this, HandsFreeService.class).putExtra("conversation", true));
                                closePanel();
                                syncListenPill("Listening");
                                return;
                            } catch (RuntimeException ignored) {}
                        }
                        offerVoice(true);
                    }
                } else if ("timer".equals(action)) startFloatingTimer(60);
                else if ("tracker".equals(action)) startTimeTracker();
                else if ("reels".equals(action)) handlePromptSend("start reel counter");
            });
            row.addView(chip, lp);
        }
        hsv.addView(row);
        resultsBox.addView(hsv);
    }

    private void showQuickToastPill(String msg) {
        ui.post(() -> {
            if (!running) return;
            if (panel != null) closePanel();
            parkBubble();
            if (stepCounterActive || timerRemaining > 0) return;
            if (quickPillClear != null) ui.removeCallbacks(quickPillClear);
            String clean = (msg == null || msg.trim().isEmpty()) ? "Done" : msg.trim();
            if (clean.length() > 42) clean = clean.substring(0, 39) + "…";
            showWorkingPill("✓ " + clean);
            quickPillClear = () -> {
                if (!taskInProgress && !stepCounterActive && timerRemaining <= 0) {
                    hideWorkingPill();
                    syncListenPill(HandsFreeService.state);
                }
            };
            ui.postDelayed(quickPillClear, 2500);
        });
    }

    private void hideWorkingPill() {
        listeningPill = false;
        if (workingPill != null && wm != null) {
            try {
                wm.removeView(workingPill);
            } catch (Exception ignored) {
            }
        }
        workingPill = null;
        workingPillLp = null;
        if (counter != null) counter.setVisibility(View.VISIBLE);
    }

    private android.animation.ObjectAnimator rotation;
    private void spin(boolean on) {
        if (rotation != null) {
            rotation.cancel();
            rotation = null;
        }
        if (bubble != null) bubble.setRotation(0);
    }

    private final Runnable loadingWatchdog = () -> {
        if (taskInProgress || transcribing) {
            taskInProgress = false;
            transcribing = false;
            localAction = false;
            gestureMode(false);
            showLoading(false, null);
        }
    };

    private void showLoading(boolean show, String label) {
        ui.removeCallbacks(loadingWatchdog);
        if (show) ui.postDelayed(loadingWatchdog, 20000);
        spin(show && "reply".equals(activeMode));
        if (show && sendBtn != null) {
            sendBtn.setText("■");
            sendBtn.setContentDescription("Cancel request");
        }
        {
            if (bubble != null && !picking && visible && running
                    && RiffAccessibilityService.enabledWindow && !MainActivity.foreground) {
                bubble.animate().cancel();
                bubble.setAlpha(1f);
                bubble.setScaleX(1f);
                bubble.setScaleY(1f);
                if (bubble.getVisibility() != View.VISIBLE) bubble.setVisibility(View.VISIBLE);
            }
            if (show && "assistant".equals(activeMode)) {
                if (!stepCounterActive && !timeTrackerActive && timerRemaining <= 0) hideWorkingPill();
                if (panel != null) panel.setVisibility(View.INVISIBLE);
                return;
            }
            if (!show) {
                hideWorkingPill();
                if (panel != null && !picking && !collapsed) panel.setVisibility(View.VISIBLE);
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
        if ("assistant".equals(activeMode) && s.matches("(?s)^(Listening|Voice stopped|Voice off|Starting voice|Live|Heard the wake|Finishing your|Ask Riff or type).*")) s="";
        if (status != null) {
            status.setText(s);
            status.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private void closePanel() {
        spin(false);
        formReview=false;
        preparingVoice=false;
        collapsed=false;
        lastPrompt = "";
        lastCapturedChat = "";
        lastContext = "chat";
        clearSpeech();
        removePointer();
        transcript = null;
        liveDot = null;
        micButton=null; moreButton=null;
        voiceOpened = false;
        requestSeq++;
        cancelGeneration();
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
            if (visible) applyBubbleTheme(!RiffAccessibilityService.lastDetectedChatMode);
            quickBar = null;
            inputRow = null;
        }
        localAction = false;
        attachment = null;
        clearStill();
        photoBtn = null;
        still = null;
        if (!framePackage.isEmpty()) {
            framePackage = "";
            frameAccount = "";
            if (bubble != null) bubble.setAlpha(1);
            stopService(new Intent(this, FrameService.class));
        }
        picking = false;
        compactVoice = false;
        keepReceiptUntil = 0;
        syncListenPill(HandsFreeService.state);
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
    static String origin(Context context) {
        try (InputStream in = context.getAssets().open("capacitor.config.json");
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

    private final java.util.concurrent.atomic.AtomicReference<HttpURLConnection> generation =
            new java.util.concurrent.atomic.AtomicReference<>();

    private void cancelGeneration() {
        HttpURLConnection connection = generation.getAndSet(null);
        if (connection != null) new Thread(connection::disconnect, "Riff-stop").start();
    }

    private JSONObject post(JSONObject request, int timeout) throws Exception {
        return post(request, timeout, -1);
    }

    // Never interrupt a wallet reservation or its release. Only the current generation
    // owns this connection. A late response cannot change a newer panel.
    private JSONObject post(JSONObject request, int timeout, int generationSeq) throws Exception {
        String who = userId;
        if (who.isEmpty() || accessToken.isEmpty())
            throw new ApiProblem(401, "Sign in to Riffli.", 1);
        if (request.has("mode")) {
            request.put("reference", "android-" + UUID.randomUUID());
        }
        byte[] payload = request.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (int attempt = 0; attempt < 2; attempt++) {
            String token = accessToken;
            if (!who.equals(userId)) throw new IOException();
            HttpURLConnection conn =
                    (HttpURLConnection) new URL(apiBase + "/api/reply").openConnection();
            try {
                if (generationSeq >= 0) {
                    if (requestSeq != generationSeq || !generation.compareAndSet(null, conn)
                            || requestSeq != generationSeq) throw new IOException();
                }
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
                    throw new ApiProblem(
                            409,
                            "Riffli could not read the request. Reopen the app and try again.",
                            1);
                }
                if (!who.equals(userId)) throw new IOException();
                int left = obj.optInt("creditsRemaining", -1);
                if (code == 402
                        && "NO_CREDITS".equals(obj.optString("errorCode"))
                        && left < 0
                        && obj.optInt("requiredCredits", 1) == 1) left = 0;
                if (left >= 0 && !(code == 200 && "device.reserve".equals(request.optString("action")))) {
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
                if (generationSeq >= 0) generation.compareAndSet(conn, null);
                conn.disconnect();
            }
        }
        throw new IOException();
    }

    // Only a verified server reservation can authorize a new device action. The final
    // credit belongs to that command. Do not publish a temporary zero before it finishes.
    private final class DeviceHold implements AutoCloseable {
        final String owner, ticket;
        final int remaining;
        boolean completed;

        DeviceHold(String account) throws Exception {
            owner = account;
            if (!owner.equals(userId) || !running) throw new IOException();
            JSONObject result = post(new JSONObject().put("action", "device.reserve"), 14000);
            ticket = result.getString("ticket");
            remaining = result.getInt("creditsRemaining");
            if (!result.optBoolean("ok") || result.optInt("creditsUsed") != 1
                    || ticket.length() != 36 || remaining < 0) throw new IOException();
        }

        @Override public void close() throws Exception {
            if (!owner.equals(userId)) return;
            if (completed) {
                syncWallet(remaining);
                getSharedPreferences("riff", 0).edit().putInt("cachedCredits", remaining).apply();
                return;
            }
            // Only the cancellation is idempotent. Never retry a reservation or a tap.
            for (int i = 0; i < 2; i++) {
                if (!owner.equals(userId)) return;
                try {
                    post(new JSONObject().put("action", "device.release").put("ticket", ticket), 7000);
                    return;
                } catch (Exception failure) {
                    if (i == 1) throw failure;
                }
            }
        }
    }

    private void verifyBalance() throws Exception {
        if (cachedCredits > 0) return;
        JSONObject result = post(new JSONObject().put("action", "balance"), 12000);
        if (!result.optBoolean("verified") || result.optInt("creditsRemaining", -1) < 1)
            throw new ApiProblem(
                    503, "Unable to verify your credits. Check your connection and reopen Riffli.", 1);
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
            showQuickToastPill(e.getMessage());
        } else
            showQuickToastPill("Connection slow · Speak or tap again");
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
        info.setText("Choose 60, 150, 500 or 1,000 credits on Google Play.");
        info.setTextSize(12);
        info.setTextColor(0xFF624D45);
        info.setPadding(0, dp(5), 0, dp(12));
        card.addView(info);
        TextView packs = pill("Top up credits    →", true);
        actionStyle(packs, true);
        packs.setOnClickListener(v -> launchRiffliApp("/pro"));
        card.addView(packs, new LinearLayout.LayoutParams(-1, dp(46)));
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
                                                else showGenerateReplyButton();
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
        if (friendly.isEmpty()) friendly = "Couldn't finish. Check your connection and retry.";
        if (friendly.toLowerCase(Locale.ROOT).contains("verify a useful"))
            friendly = "The answer was incomplete. Please add a little more context.";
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

    private boolean copyResult(String text) {
        try {
            ClipboardManager clipboard=getSystemService(ClipboardManager.class);
            ClipData clip=ClipData.newPlainText("Riff",text);
            if (Build.VERSION.SDK_INT >= 33) {
                android.os.PersistableBundle flags=new android.os.PersistableBundle();
                flags.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE,true);
                clip.getDescription().setExtras(flags);
            }
            clipboard.setPrimaryClip(clip);
            return true;
        } catch (RuntimeException failure) {
            Toast.makeText(this,"Couldn’t copy. Reopen Riffli and try again.",Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private void saveAnswerToCloud(String text, String label, ImageView saveBtn) {
        if (!saveBtn.isEnabled() || text.trim().isEmpty()) return;
        saveBtn.setEnabled(false);
        final String owner=userId, token=accessToken;
        new Thread(
                        () -> {
                            String base = origin(RiffBubbleService.this);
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
                                c.setRequestProperty("Authorization", "Bearer " + token);
                                JSONObject payload =
                                        new JSONObject()
                                                .put("action", "save")
                                                .put("text", text)
                                                .put("label", label);
                                try (OutputStream out = c.getOutputStream()) {
                                    out.write(payload.toString().getBytes("UTF-8"));
                                }
                                int code = c.getResponseCode();
                                if (code == 401 && owner.equals(userId) && refreshAccessTokenSync() && owner.equals(userId)) {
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
                                            if (!owner.equals(userId)) return;
                                            if (ok) {
                                                saveBtn.setImageDrawable(
                                                        createActionIconDrawable(true, true));
                                                Toast.makeText(
                                                                this,
                                                                "Saved to Riffli!",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                            } else {
                                                saveBtn.setEnabled(true);
                                                Toast.makeText(
                                                                this,
                                                                "Couldn't save right now",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                            }
                                        });
                            } catch (Exception ignored) {
                                ui.post(()->saveBtn.setEnabled(true));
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
        setStatus("");
        boolean isShortActionReceipt =
                (generatedImageUrl == null || generatedImageUrl.isEmpty())
                        && answerText != null
                        && !answerText.trim().isEmpty()
                        && !answerText.contains("\n")
                        && answerText.trim().length() <= 72
                        && answerText.trim().matches(
                                "(?i)^(done\\.?|completed\\.?|finished\\.?|tapped .*|clicked .*|opened .*|opening .*|launch requested .*|launched .*|requested .*|searched .*|youtube search requested.*|spotify request sent.*|.* · (submitted|entered) .*|back requested\\.?|home requested\\.?|recent apps requested\\.?|scrolled .*|swiped .*|skipped .*|rewound .*|alarm set .*|timer started.*|selected the video tab\\.?|auto .* started\\.?|closing .*|closed .*|playing .*|paused .*|resumed .*|muted .*|unmuted .*|volume .*)$");
        if (isShortActionReceipt) {
            showQuickToastPill(answerText.trim());
            return;
        }
        recentAnswer = s;
        answerOwner = userId;
        answerPackage = capturedPackage;
        answerImage = generatedImageUrl;
        answerPrompt = lastPrompt;
        lastResultMode = "assistant";
        voiceBadge(HandsFreeService.state);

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

        String safeAnswerText = (answerText == null || answerText.trim().isEmpty())
                ? "I couldn’t complete that automatically on this screen. Try opening the app first or giving one short step (like “open YouTube” or “scroll down”)."
                : answerText.trim();
        TextView body = new TextView(this);
        body.setText(safeAnswerText);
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
                    if(!copyResult(answerText)) return;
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

        LinearLayout.LayoutParams iconLp1 = new LinearLayout.LayoutParams(dp(36), dp(36));
        LinearLayout.LayoutParams iconLp2 = new LinearLayout.LayoutParams(dp(36), dp(36));
        iconLp2.leftMargin = dp(6);
        TextView clear = pill("Clear", false);
        clear.setTextSize(12);
        clear.setContentDescription("Clear assistant result and context");
        clear.setOnClickListener(v -> clearCurrentResult());
        actionRow.addView(clear, new LinearLayout.LayoutParams(-2, dp(34)));
        actionRow.addView(copyBtn, iconLp1);
        actionRow.addView(saveBtn, iconLp2);

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
        rowLp.topMargin = dp(2);
        card.addView(actionRow, rowLp);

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
        boolean insertable = draftTarget != null && !"post".equals(lastContext);
        setStatus((insertable ? "Tap to insert" : "Tap to copy")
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
                        if(!copyResult(text)) return;
                        Toast.makeText(this, "Copied!", Toast.LENGTH_SHORT).show();
                    });
            final ImageView saveBtn = iconActionButton(true);
            saveBtn.setOnClickListener(
                    v -> {
                        vibrateShort(15);
                        saveAnswerToCloud(text, rawLabel.isEmpty() ? "Reply" : rawLabel, saveBtn);
                    });
            LinearLayout.LayoutParams iconLp1 = new LinearLayout.LayoutParams(dp(36), dp(36));
            LinearLayout.LayoutParams iconLp2 = new LinearLayout.LayoutParams(dp(36), dp(36));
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
        LinearLayout controls = new LinearLayout(this);
        TextView clear = pill("Clear", false);
        clear.setContentDescription("Clear replies and return to Generate");
        clear.setGravity(Gravity.CENTER);
        clear.setTextSize(12);
        clear.setOnClickListener(v -> clearCurrentResult());
        controls.addView(again, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(dp(72), -1);
        cl.leftMargin = dp(6);
        controls.addView(clear, cl);
        al.height = dp(38);
        resultsBox.addView(controls, al);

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
        final String kind = lastContext;
        final RiffAccessibilityService.ReplyTarget target = draftTarget;
        if (target == null || "post".equals(kind)) {
            if (copyResult(text)) setStatus("Copied");
            return;
        }
        String snapshot = lastCapturedChat, owner = userId;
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
                                    && owner.equals(userId)
                                    && a.checkRestrictedScreen(a.visibleLabels(), pkg) == null
                                    && (a.insertReply(target, text) || a.typeText(text, false));
                    ui.post(
                            () -> {
                                if (requestSeq != seq) return;
                                taskInProgress = false;
                                if (inserted) {
                                    Toast.makeText(
                                                    this,
                                                    "Inserted ✓ · Review before sending",
                                                    Toast.LENGTH_SHORT)
                                            .show();
                                    closePanel();
                                    return;
                                }
                                try {
                                    android.content.ClipboardManager cm =
                                            (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                    if (cm != null) {
                                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Riff reply", text));
                                    }
                                } catch (Exception ignored) {}
                                Toast.makeText(
                                                this,
                                                "Copied ✓ · Tap message box to paste",
                                                Toast.LENGTH_SHORT)
                                        .show();
                                closePanel();
                            });
                });
    }

    @Override
    public void onDestroy() {
        running = false;
        RiffWidget.refresh(this);
        activeInstance = null;
        forgetResults();
        if (RiffAccessibilityService.instance != null)
            RiffAccessibilityService.instance.cancelCue();
        ui.removeCallbacks(pendingHide);
        stopService(new Intent(this, HandsFreeService.class));
        stopCounter();
        stopStepCounter();
        stopTimeTracker();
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
