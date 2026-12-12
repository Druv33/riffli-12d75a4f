package app.riffli;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.Process;
import com.getcapacitor.JSObject;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Opt-in, pinned public Apache-2.0 model. No credentials and no background screen data. */
final class ModelPack {
    static final long SIZE = 343490560L;
    private static final String SOURCE = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm";
    private static final String HASH = "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0";
    private static final AtomicBoolean busy = new AtomicBoolean();
    private static volatile int progress;
    static File file(Context c) { return new File(c.getNoBackupFilesDir(),"riff-v1-qwen.litertlm"); }
    static boolean supported() {
        return Process.is64Bit() && (Build.SUPPORTED_ABIS[0].equals("arm64-v8a") || Build.SUPPORTED_ABIS[0].equals("x86_64"));
    }
    static boolean ready(Context c) { return supported() && file(c).length() == SIZE; }
    static boolean preferred(Context c) { return ready(c) && c.getSharedPreferences("riff",0).getBoolean("preferDevice", false); }
    static boolean memoryAvailable(Context c) {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(info);
        return !info.lowMemory && info.availMem > 1150L * 1024 * 1024;
    }
    static JSObject status(Context c) {
        JSObject obj = new JSObject();
        obj.put("supported", supported());
        obj.put("ready", ready(c));
        obj.put("preferred", preferred(c));
        obj.put("busy", busy.get());
        obj.put("progress", progress);
        return obj;
    }
    static void change(Context c, String action) throws Exception {
        if (!busy.compareAndSet(false,true)) throw new IOException("A download is already running.");
        try {
            if ("remove".equals(action)) {
                DeviceText.release();
                if (file(c).exists() && !file(c).delete()) throw new IOException("Couldn't remove model.");
                c.getSharedPreferences("riff",0).edit().remove("preferDevice").apply();
            } else if ("download".equals(action) && !ready(c)) {
                if (!supported()) throw new IOException("This phone needs a 64-bit system.");
                download(c);
            } else if (ready(c) && ("device".equals(action) || "auto".equals(action))) {
                c.getSharedPreferences("riff",0).edit().putBoolean("preferDevice","device".equals(action)).apply();
            }
        } finally { progress = 0; busy.set(false); }
    }
    private static void download(Context ctx) throws Exception {
        File target = file(ctx), tmp = new File(ctx.getNoBackupFilesDir(), "riff-qwen.part");
        if (tmp.exists()) tmp.delete();
        if (ctx.getNoBackupFilesDir().getUsableSpace() < SIZE + 160_000_000L) throw new IOException("Free at least 520 MB and retry.");
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        HttpURLConnection c = (HttpURLConnection) new URL(SOURCE).openConnection();
        c.setConnectTimeout(18000);
        c.setReadTimeout(45000);
        c.setInstanceFollowRedirects(true);
        try {
            if (c.getResponseCode() != 200 || !"https".equals(c.getURL().getProtocol())) throw new IOException("Model download unavailable.");
            long total = 0;
            try (InputStream in = new BufferedInputStream(c.getInputStream()); FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buffer = new byte[65536]; int n;
                while ((n = in.read(buffer)) != -1) {
                    total += n;
                    if (total > SIZE) throw new IOException("Unexpected model size.");
                    sha.update(buffer,0,n);
                    out.write(buffer,0,n);
                    progress = (int)(100 * total / SIZE);
                }
                out.getFD().sync();
            }
            StringBuilder hash = new StringBuilder();
            for (byte b : sha.digest()) hash.append(String.format(Locale.ROOT,"%02x",b & 255));
            if (total != SIZE || !HASH.contentEquals(hash) || !tmp.renameTo(target)) throw new IOException("Model verification failed. Retry.");
        } finally { c.disconnect(); tmp.delete(); }
    }
}
