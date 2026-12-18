package app.riffli;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;

import java.util.concurrent.atomic.AtomicBoolean;

/** One projection, one virtual display, one still. No storage, upload or playback capture. */
public final class FrameService extends Service {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean finished = new AtomicBoolean();
    private HandlerThread worker;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private int seq = -1;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent in, int flags, int id) {
        if (in == null || "STOP".equals(in.getAction()) || seq != -1) {
            end(null, null);
            return START_NOT_STICKY;
        }
        seq = in.getIntExtra("seq", -1);
        try {
            String ch = "riffli_screen_once";
            getSystemService(NotificationManager.class)
                    .createNotificationChannel(
                            new NotificationChannel(
                                    ch,
                                    "Single screen sharing",
                                    NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop =
                    PendingIntent.getService(
                            this,
                            901,
                            new Intent(this, FrameService.class).setAction("STOP"),
                            PendingIntent.FLAG_IMMUTABLE);
            Notification n =
                    new Notification.Builder(this, ch)
                            .setSmallIcon(R.drawable.ic_stat_riff)
                            .setContentTitle("Riffli · Sharing one screen")
                            .setContentText("Capturing one still for your review")
                            .setOngoing(true)
                            .setContentIntent(stop)
                            .addAction(
                                    new Notification.Action.Builder(
                                                    (android.graphics.drawable.Icon) null,
                                                    "Stop",
                                                    stop)
                                            .build())
                            .build();
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(748, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else startForeground(748, n);
            if (!RiffBubbleService.framePending(seq)) {
                end(null, null);
                return START_NOT_STICKY;
            }
            Intent grant = in.getParcelableExtra("grant");
            projection =
                    getSystemService(MediaProjectionManager.class)
                            .getMediaProjection(Activity.RESULT_OK, grant);
            projection.registerCallback(
                    new MediaProjection.Callback() {
                        @Override
                        public void onStop() {
                            end(null, null);
                        }
                    },
                    main);
            worker = new HandlerThread("RiffStill");
            worker.start();
            main.postDelayed(() -> end(null, null), 6500);
            main.postDelayed(() -> startReader(0), 550);
        } catch (RuntimeException failure) {
            end(null, null);
        }
        return START_NOT_STICKY;
    }

    private void startReader(int attempt) {
        if (finished.get()) return;
        try {
            if (!RiffBubbleService.frameAllowed(seq)) {
                if (attempt < 5 && RiffBubbleService.framePending(seq))
                    main.postDelayed(() -> startReader(attempt + 1), 175);
                else end(null, null);
                return;
            }
            DisplayMetrics metrics = getResources().getDisplayMetrics();
            int w = metrics.widthPixels, h = metrics.heightPixels;
            float scale = Math.min(1f, 1280f / Math.max(w, h));
            w = Math.max(1, Math.round(w * scale));
            h = Math.max(1, Math.round(h * scale));
            reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2);
            reader.setOnImageAvailableListener(this::consume, new Handler(worker.getLooper()));
            display =
                    projection.createVirtualDisplay(
                            "Riffli still",
                            w,
                            h,
                            metrics.densityDpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                            reader.getSurface(),
                            null,
                            null);
            if (display == null) end(null, null);
        } catch (RuntimeException failed) {
            end(null, null);
        }
    }

    private void consume(ImageReader source) {
        if (finished.get()) return;
        Bitmap wide = null, crop = null;
        try (Image image = source.acquireLatestImage()) {
            if (image == null) return;
            if (!RiffBubbleService.frameAllowed(seq)) {
                end(null, null);
                return;
            }
            Image.Plane plane = image.getPlanes()[0];
            int w = image.getWidth(), h = image.getHeight();
            int stride = plane.getRowStride();
            if (plane.getPixelStride() != 4 || stride < w * 4 || stride > 4 * (w + 512)) {
                end(null, null);
                return;
            }
            wide = Bitmap.createBitmap(stride / 4, h, Bitmap.Config.ARGB_8888);
            java.nio.ByteBuffer buf = plane.getBuffer();
            if (buf.remaining() < wide.getByteCount()) {
                java.nio.ByteBuffer padded = java.nio.ByteBuffer.allocate(wide.getByteCount());
                padded.put(buf);
                padded.rewind();
                buf = padded;
            }
            wide.copyPixelsFromBuffer(buf);
            crop = Bitmap.createBitmap(wide, 0, 0, w, h);
            int samples = 0;
            for (int y = h / 10; y < h * 9 / 10; y += 12)
                for (int x = w / 10; x < w * 9 / 10; x += 12)
                    if ((crop.getPixel(x, y) & 0x00f0f0f0) != 0) samples++;
            if (samples < 24) return;
            source.setOnImageAvailableListener(null, null);
            String jpeg = RiffAccessibilityService.encodePhoto(crop);
            if (jpeg == null || !RiffBubbleService.frameAllowed(seq)) {
                end(null, null);
                return;
            }
            Bitmap small =
                    Bitmap.createScaledBitmap(
                            crop,
                            Math.max(1, 240 * w / Math.max(w, h)),
                            Math.max(1, 240 * h / Math.max(w, h)),
                            true);
            end(jpeg, small);
        } catch (RuntimeException failed) {
            end(null, null);
        } finally {
            if (wide != null) wide.recycle();
            if (crop != null && crop != wide) crop.recycle();
        }
    }

    private void end(String jpeg, Bitmap thumb) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(() -> end(jpeg, thumb));
            return;
        }
        if (!finished.compareAndSet(false, true)) return;
        release();
        RiffBubbleService.frameReady(seq, jpeg, thumb);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void release() {
        main.removeCallbacksAndMessages(null);
        try {
            if (display != null) display.release();
        } catch (RuntimeException ignored) {
        }
        try {
            if (reader != null) reader.close();
        } catch (RuntimeException ignored) {
        }
        try {
            if (projection != null) projection.stop();
        } catch (RuntimeException ignored) {
        }
        if (worker != null) worker.quitSafely();
    }

    @Override
    public void onDestroy() {
        if (finished.compareAndSet(false, true)) {
            release();
            RiffBubbleService.frameReady(seq, null, null);
        }
        super.onDestroy();
    }
}
