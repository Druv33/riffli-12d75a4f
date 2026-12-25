package app.riffli;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.*;

import org.json.*;
import org.vosk.*;

import java.io.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;

/** One foreground microphone owner. A visible Assistant session ends on Stop, lock, loss of access, or empty balance. */
public final class HandsFreeService extends Service {
    private static final String CHANNEL = "riff_voice_2";
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    static volatile boolean active;
    static volatile String state = "Type a question or choose a shortcut";
    private volatile boolean ending;
    private volatile boolean conversation;
    private String sessionOwner = "";
    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable checkWallet = new Runnable() {
        @Override public void run() {
            if (ending || !active) return;
            if (!unlocked()) {
                timer.postDelayed(this, 10000);
                return;
            }
            if (!sessionOwner.equals(RiffBubbleService.userId) || !RiffBubbleService.running
                    || RiffBubbleService.cachedCredits == 0) {
                shutdown("Voice stopped");
                return;
            }
            RiffBubbleService.checkVoiceBalance();
            timer.postDelayed(this, 30000);
        }
    };
    private final BroadcastReceiver locked =
            new BroadcastReceiver() {
                public void onReceive(Context c, Intent i) {
                    if (Intent.ACTION_USER_PRESENT.equals(i.getAction())) {
                        RiffAccessibilityService reader = RiffAccessibilityService.instance;
                        if (reader != null) reader.refreshActiveApp();
                        return;
                    }
                    status("Paused · Unlock to resume");
                    stopRecorder();
                    RiffBubbleService.locked();
                }
            };

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        IntentFilter changes = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        changes.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(locked, changes);
        getSystemService(NotificationManager.class)
                .createNotificationChannel(
                        new NotificationChannel(
                                CHANNEL,
                                "Hands-free commands",
                                NotificationManager.IMPORTANCE_LOW));
    }

    private Notification note(String text) {
        PendingIntent stop =
                PendingIntent.getService(
                        this,
                        33,
                        new Intent(this, HandsFreeService.class).setAction("STOP"),
                        PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_riff)
                .setContentTitle("Riffli voice")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(new Notification.Action.Builder(null, "Stop listening", stop).build())
                .build();
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && "STOP".equals(i.getAction())) {
            getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", false).apply();
            shutdown("Voice off · Type “enable voice” to start");
            return START_NOT_STICKY;
        }
        boolean micPerm = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        if (micPerm && !getSharedPreferences("riff", 0).getBoolean("voiceConsent3", false)) {
            getSharedPreferences("riff", 0).edit().putBoolean("voiceConsent3", true).apply();
        }
        if (!RiffBubbleService.running || RiffBubbleService.cachedCredits == 0 || !micPerm) {
            shutdown("Voice paused");
            return START_NOT_STICKY;
        }
        if (!active) {
            try {
                state = "Starting voice…";
                if (Build.VERSION.SDK_INT >= 30)
                    startForeground(
                            33, note(state), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
                else startForeground(33, note(state));
                conversation = i != null && i.getBooleanExtra("conversation", false);
                sessionOwner = RiffBubbleService.userId;
                timer.postDelayed(checkWallet, 30000);
                active = true;
                RiffBubbleService.voiceState(state);
                worker.execute(this::listen);
            } catch (RuntimeException ex) {
                shutdown("Android blocked voice. Check microphone access.");
            }
        }
        VoiceCaptureActivity.started();
        return START_STICKY;
    }

    private synchronized void status(String s) {
        if (ending || state.equals(s)) return;
        state = s;
        try {
            getSystemService(NotificationManager.class).notify(33, note(s));
        } catch (SecurityException denied) {
            /* The system still lists the foreground service. */
        }
        RiffBubbleService.voiceState(s);
    }

    private synchronized void shutdown(String s) {
        if (ending) return;
        ending = true;
        state = s;
        RiffBubbleService.voiceState(s);
        stopRecorder();
        stopSelf();
    }

    @Override
    public void onDestroy() {
        ending = true;
        timer.removeCallbacks(checkWallet);
        active = false;
        RiffBubbleService.voiceState("Voice stopped");
        stopRecorder();
        unregisterReceiver(locked);
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    private void install(String path, File target) throws IOException {
        String[] files = getAssets().list(path);
        if (files != null && files.length > 0) {
            if (!target.isDirectory() && !target.mkdirs()) throw new IOException();
            for (String name : files) install(path + "/" + name, new File(target, name));
        } else if (path.endsWith(".rfl")) {
            File decoded = new File(target.getParentFile(), target.getName().replace(".rfl", ""));
            try (InputStream in =
                    getAssets().open(path, android.content.res.AssetManager.ACCESS_STREAMING)) {
                VoiceAsset.unpack(in, decoded);
            }
        } else {
            try (InputStream in = getAssets().open(path);
                    OutputStream out = new FileOutputStream(target)) {
                byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
        }
    }

    private volatile AudioRecord recording;

    private void stopRecorder() {
        AudioRecord mic = recording;
        if (mic != null)
            try {
                mic.stop();
            } catch (RuntimeException ignored) {
            }
    }

    private boolean unlocked() {
        return getSystemService(PowerManager.class).isInteractive()
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private boolean currentTurn() {
        return !ending && unlocked() && sessionOwner.equals(RiffBubbleService.userId)
                && RiffBubbleService.voiceAllowed();
    }

    /** Local grammar speeds up short commands. Ambiguous speech goes through the
     * normal multilingual path. While busy, only Stop can interrupt a task. */
    private Model localModel;
    private volatile Recognizer shortWords;
    private final Object modelLock = new Object();
    private void loadShortWords() { synchronized (modelLock) {
        if (ending) return;
        try {
            File path = new File(getNoBackupFilesDir(), "riff-us-015"), marker = new File(path, ".ready");
            if (!marker.isFile()) {
                install("voice-model", path);
                marker.createNewFile();
            }
            if (ending) return;
            localModel = new Model(path.getAbsolutePath());
            shortWords = new Recognizer(localModel, 16000f, VoiceRules.GRAMMAR);
            shortWords.setWords(true);
        } catch (Exception unavailable) { releaseShortWords(); }
    }}

    private void releaseShortWords() { synchronized (modelLock) {
        if (shortWords != null) shortWords.close();
        if (localModel != null) localModel.close();
        shortWords = null;
        localModel = null;
    }}

    private String fastCommand(byte[] bytes) {
        Recognizer r = shortWords;
        if (r == null || bytes.length > 105600) return null;
        try {
            r.reset();
            r.acceptWaveForm(bytes, bytes.length);
            JSONObject result = new JSONObject(r.getFinalResult());
            String words = VoiceRules.strip(VoiceRules.fromGrammar(result.optString("text", "").trim()));
            JSONArray tokens = result.optJSONArray("result");
            if (tokens == null || tokens.length() == 0) return null;
            double confidence = 1;
            for (int k=0; k<tokens.length(); k++) confidence = Math.min(confidence,
                    tokens.getJSONObject(k).optDouble("conf", 0));
            if (words.matches("stop( listening| scrolling| counting)?") && confidence >= .78) return words;
            AudioManager audio = getSystemService(AudioManager.class);
            return confidence >= .95 && VoiceRules.direct(words, audio != null && audio.isMusicActive(), confidence)
                    ? words : null;
        } catch (Exception unavailable) { return null; }
    }

    private void converse() {
        AudioRecord mic=null;
        AcousticEchoCanceler echo=null;
        NoiseSuppressor noise=null;
        byte[] frame=new byte[3200], lead=new byte[3200];
        new Thread(this::loadShortWords, "Riff-short-commands").start();
        try {
            while (!ending && RiffBubbleService.running) {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                        != PackageManager.PERMISSION_GRANTED) {
                    shutdown("Mic permission needed");
                    return;
                }
                if (!currentTurn()) {
                    status(unlocked() ? "Paused · Waiting for bubble" : "Paused · Unlock to resume");
                    Thread.sleep(unlocked() ? 350 : 1200);
                    continue;
                }
                mic = null;
                echo = null;
                noise = null;
                try {
                    if (!currentTurn()) {
                        status("Mic paused · Resuming automatically");
                        Thread.sleep(350);
                        continue;
                    }
                    int size = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                    mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(size * 2, 32768));
                    if (mic.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException();
                    recording = mic;
                    try {
                        if (AcousticEchoCanceler.isAvailable()) echo = AcousticEchoCanceler.create(mic.getAudioSessionId());
                        if (echo != null) echo.setEnabled(true);
                        if (NoiseSuppressor.isAvailable()) noise = NoiseSuppressor.create(mic.getAudioSessionId());
                        if (noise != null) noise.setEnabled(true);
                    } catch (RuntimeException unsupported) {}
                    mic.startRecording();
                    if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException();
                    status("Listening");
                    VoiceRules.Turn turn = new VoiceRules.Turn();
                    ByteArrayOutputStream clip = new ByteArrayOutputStream();
                    int leadSize = 0;
                    String clipPackage = "";
                    boolean interruptOnly = false;
                    while (currentTurn()) {
                        int n = mic.read(frame, 0, frame.length);
                        if (n <= 0) throw new IOException();
                        if (!currentTurn()) break;
                        String activePkg = RiffAccessibilityService.lastPackage;
                        if (activePkg == null) activePkg = "";
                        if (!activePkg.equals(clipPackage)) {
                            clip.reset(); leadSize = 0; turn = new VoiceRules.Turn(); clipPackage = activePkg;
                            continue;
                        }
                        if (clip.size() == 0) interruptOnly = !RiffBubbleService.readyForUtterance();
                        if (!RiffBubbleService.readyForUtterance()) interruptOnly = true;
                        int rms = VoiceRules.volume(frame, n);
                        if (clip.size() == 0 && rms < 380) {
                            System.arraycopy(frame, 0, lead, 0, n); leadSize = n; continue;
                        }
                        if (clip.size() == 0 && leadSize > 0) clip.write(lead, 0, leadSize);
                        clip.write(frame, 0, n);
                        boolean done = turn.completed(rms);
                        if (done || turn.tooLong() || (!turn.speaking() && rms < 380)) {
                            if (done && currentTurn()) {
                                byte[] bytes = clip.toByteArray();
                                try {
                                    String direct = fastCommand(bytes);
                                    if (direct != null && direct.startsWith("stop"))
                                        RiffBubbleService.heard(activePkg, direct, null);
                                    else if (!interruptOnly && RiffBubbleService.readyForUtterance())
                                        RiffBubbleService.heard(activePkg, direct, direct == null ? VoiceRules.wav(bytes, 0) : null);
                                } finally { java.util.Arrays.fill(bytes, (byte) 0); }
                            } else if (turn.tooLong()) status("Use a shorter voice command");
                            clip.reset(); turn = new VoiceRules.Turn(); leadSize = 0;
                        }
                    }
                } catch (Exception transientErr) {
                    if (ending || !RiffBubbleService.running) break;
                    status("Mic busy · Retrying automatically");
                    try { Thread.sleep(650); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                } finally {
                    recording = null;
                    if (echo != null) try { echo.release(); } catch (Exception ignored) {}
                    if (noise != null) try { noise.release(); } catch (Exception ignored) {}
                    if (mic != null) try { mic.release(); } catch (Exception ignored) {}
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } finally {
            java.util.Arrays.fill(frame, (byte) 0);
            java.util.Arrays.fill(lead, (byte) 0);
            shutdown("Voice stopped");
            releaseShortWords();
        }
    }

    private void listen() {
        try {
            if (conversation) { converse(); return; }
            File path = new File(getNoBackupFilesDir(), "riff-us-015"),
                    marker = new File(path, ".ready");
            if (!marker.isFile()) {
                install("voice-model", path);
                marker.createNewFile();
            }
            if (ending) return;
            try (Model m = new Model(path.getAbsolutePath())) {
                int failures = 0;
                while (!ending && RiffBubbleService.running) {
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                            != PackageManager.PERMISSION_GRANTED) throw new SecurityException();
                    boolean awake = unlocked();
                    if (!awake || !RiffBubbleService.voiceAllowed()) {
                        status(
                                awake
                                        ? "Paused · Return to an enabled app"
                                        : "Paused · Unlock to resume");
                        Thread.sleep(awake ? 280 : 1300);
                        continue;
                    }
                    long start = SystemClock.elapsedRealtime();
                    try {
                        int src =
                                (failures % 2 == 0)
                                        ? MediaRecorder.AudioSource.VOICE_RECOGNITION
                                        : MediaRecorder.AudioSource.MIC;
                        AudioRecord mic =
                                new AudioRecord(
                                        src,
                                        16000,
                                        AudioFormat.CHANNEL_IN_MONO,
                                        AudioFormat.ENCODING_PCM_16BIT,
                                        Math.max(
                                                32768,
                                                AudioRecord.getMinBufferSize(
                                                                16000,
                                                                AudioFormat.CHANNEL_IN_MONO,
                                                                AudioFormat.ENCODING_PCM_16BIT)
                                                        * 2));
                        recording = mic;
                        AcousticEchoCanceler aec = null;
                        NoiseSuppressor ns = null;
                        try (Recognizer r = new Recognizer(m, 16000f, VoiceRules.GRAMMAR)) {
                            if (ending || !unlocked() || !RiffBubbleService.voiceAllowed())
                                continue;
                            if (mic.getState() != AudioRecord.STATE_INITIALIZED)
                                throw new IOException();
                            try {
                                if (AcousticEchoCanceler.isAvailable()) {
                                    aec = AcousticEchoCanceler.create(mic.getAudioSessionId());
                                    if (aec != null) aec.setEnabled(true);
                                }
                                if (NoiseSuppressor.isAvailable()) {
                                    ns = NoiseSuppressor.create(mic.getAudioSessionId());
                                    if (ns != null) ns.setEnabled(true);
                                }
                            } catch (Exception ignored) {
                            }
                            r.setWords(true);
                            mic.startRecording();
                            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                                throw new IOException();
                            capture(m, r, mic);
                            failures = 0;
                        } finally {
                            try {
                                if (aec != null) aec.release();
                            } catch (Exception ignored) {
                            }
                            try {
                                if (ns != null) ns.release();
                            } catch (Exception ignored) {
                            }
                            recording = null;
                            mic.release();
                        }
                    } catch (SecurityException e) {
                        throw e;
                    } catch (IOException
                            | IllegalStateException
                            | IllegalArgumentException transientError) {
                        if (ending) break;
                        if (!unlocked() || !RiffBubbleService.voiceAllowed()) continue;
                        if (SystemClock.elapsedRealtime() - start > 30000) failures = 0;
                        status("Mic busy or muted · Retrying automatically");
                        Thread.sleep(VoiceRules.backoff(failures++));
                    }
                }
            }
            shutdown("Voice stopped · Tap Assistant to resume");
        } catch (Exception | LinkageError error) {
            android.util.Log.w(
                    "RiffVoice", "Voice unavailable: " + error.getClass().getSimpleName());
            shutdown("Voice unavailable · Check mic access or storage, then type “enable voice”");
        }
    }

    private void capture(Model model, Recognizer r, AudioRecord mic) throws Exception {
        ByteArrayOutputStream clip = new ByteArrayOutputStream();
        byte[] bytes = new byte[3200];
        long armedUntil = 0, previousSamples = 0;
        int zeros = 0, floor = 80;
        String pkg = RiffAccessibilityService.lastPackage;
        r.reset();
        boolean partial = false;
        while (!ending && unlocked() && RiffBubbleService.voiceAllowed()) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) throw new SecurityException();
            String currentPkg = RiffAccessibilityService.lastPackage;
            if (currentPkg != null && !currentPkg.isEmpty() && !currentPkg.equals(pkg)) {
                pkg = currentPkg;
                // Discard an unfinished command on every app transition, including
                // the time between a wake phrase and the follow-up.
                previousSamples += clip.size() / 2;
                r.reset();
                clip.reset();
                partial = false;
                armedUntil = 0;
                floor = 80;
                zeros = 0;
            }
            int n = mic.read(bytes, 0, bytes.length);
            if (n <= 0) throw new IOException();
            if (ending || !unlocked() || !RiffBubbleService.voiceAllowed()) return;
            if (RiffAccessibilityService.lastPackage != null && !RiffAccessibilityService.lastPackage.isEmpty()) {
                pkg = RiffAccessibilityService.lastPackage;
            }
            boolean signal = false;
            for (int k = 0; k < n; k++)
                if (bytes[k] != 0) {
                    signal = true;
                    break;
                }
            zeros = signal ? 0 : zeros + 1;
            int rms = VoiceRules.volume(bytes, n);
            if (signal && armedUntil == 0 && !partial)
                floor = Math.min(1200, rms < floor ? (floor * 2 + rms) / 3 : floor + 4);
            if (zeros >= 240) throw new IOException();
            if (zeros >= 45) {
                status("Mic muted or in use · Waiting for audio");
                if (clip.size() != 0) {
                    previousSamples += clip.size() / 2;
                    r.reset();
                    clip.reset();
                }
                armedUntil = 0;
                partial = false;
                continue;
            }
            if (signal && armedUntil == 0 && !partial) status("Listening · Say “Hey Riff”");
            if (armedUntil != 0 && SystemClock.elapsedRealtime() > armedUntil) {
                armedUntil = 0;
                partial = false;
                previousSamples += clip.size() / 2;
                r.reset();
                clip.reset();
            }
            clip.write(bytes, 0, n);
            boolean done = r.acceptWaveForm(bytes, n);
            if (!done && clip.size() < 448000) {
                if (!partial && clip.size() % 6400 == 0) {
                    String candidate =
                            new JSONObject(r.getPartialResult()).optString("partial", "");
                    if (VoiceRules.WAKE.matcher(candidate).find()) {
                        partial = true;
                        status("Live");
                    }
                }
                continue;
            }
            partial = false;
            JSONObject result = new JSONObject(done ? r.getResult() : r.getFinalResult());
            int recognizedBytes = clip.size();
            String words = VoiceRules.fromGrammar(result.optString("text", "").trim());
            boolean follow = armedUntil != 0 && SystemClock.elapsedRealtime() <= armedUntil;
            Matcher wake = VoiceRules.WAKE.matcher(words);
            boolean heard = wake.find();
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            boolean mediaPlaying = am != null && am.isMusicActive();
            JSONArray tokens = result.optJSONArray("result");
            double confidence = 0;
            if (tokens != null && tokens.length() > 0) {
                for (int k = 0; k < tokens.length(); k++)
                    confidence += tokens.getJSONObject(k).optDouble("conf", 0);
                confidence /= tokens.length();
            }
            boolean directFast = VoiceRules.direct(words, mediaPlaying, confidence);
            if (follow && words.isEmpty() && !heard) {
                previousSamples += clip.size() / 2;
                r.reset();
                clip.reset();
                continue;
            }
            if ((heard || (!mediaPlaying && (follow || directFast)))
                    && !ending
                    && RiffBubbleService.voiceAllowed()
                    && pkg.equals(RiffAccessibilityService.lastPackage)) {
                String task = heard ? words.substring(wake.end()).trim() : words;
                armedUntil = 0;
                if (task.isEmpty() && heard) {
                    armedUntil = SystemClock.elapsedRealtime() + 12000;
                    status("Live");
                } else if (!task.isEmpty()) {
                    if (VoiceRules.fast(task)) RiffBubbleService.heard(pkg, task, null);
                    else {
                        JSONArray timings = result.optJSONArray("result");
                        int first = 0;
                        if (heard)
                            first =
                                    timings != null && timings.length() > 1
                                            ? VoiceRules.cutAtWake(
                                                    timings.getJSONObject(1).optDouble("end", -1),
                                                    previousSamples,
                                                    clip.size())
                                            : -1;
                        if (first < 0 || clip.size() - first < 4800) {
                            status("Heard the wake phrase · Repeat your command");
                            armedUntil = SystemClock.elapsedRealtime() + 12000;
                        } else {
                            // Vosk can end a grammar utterance on an unknown word mid-sentence.
                            // Only a verified wake phrase arms these bounded extra audio frames.
                            status("Finishing your command…");
                            VoiceRules.Tail tail = new VoiceRules.Tail(floor);
                            while (tail.more(rms, clip.size() - first)) {
                                if (ending
                                        || !unlocked()
                                        || !RiffBubbleService.voiceAllowed()
                                        || !pkg.equals(RiffAccessibilityService.lastPackage))
                                    return;
                                int count = mic.read(bytes, 0, bytes.length);
                                if (count <= 0) throw new IOException();
                                clip.write(bytes, 0, count);
                                rms = VoiceRules.volume(bytes, count);
                            }
                            if (ending
                                    || !unlocked()
                                    || !RiffBubbleService.voiceAllowed()
                                    || !pkg.equals(RiffAccessibilityService.lastPackage)) return;
                            byte[] buf = clip.toByteArray();
                            try {
                                RiffBubbleService.heard(pkg, null, VoiceRules.wav(buf, first));
                            } finally {
                                java.util.Arrays.fill(buf, (byte) 0);
                            }
                        }
                    }
                }
            }
            previousSamples += recognizedBytes / 2;
            r.reset();
            clip.reset();
        }
    }
}
