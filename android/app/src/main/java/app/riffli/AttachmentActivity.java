package app.riffli;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.*;

import java.io.InputStream;

public final class AttachmentActivity extends Activity {
    int sequence;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        sequence = getIntent().getIntExtra("seq", -1);
        if (saved != null) return;
        try {
            startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("image/*"),
                    1);
        } catch (RuntimeException error) {
            deliver(null);
        }
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK
                || data == null
                || data.getData() == null
                || !"content".equals(data.getData().getScheme())) {
            deliver(null);
            return;
        }
        Uri uri = data.getData();
        new Thread(
                        () -> {
                            try {
                                Bitmap bitmap;
                                if (Build.VERSION.SDK_INT >= 28) {
                                    bitmap =
                                            ImageDecoder.decodeBitmap(
                                                    ImageDecoder.createSource(
                                                            getContentResolver(), uri),
                                                    (decoder, info, src) -> {
                                                        int dimension =
                                                                Math.max(
                                                                        info.getSize().getWidth(),
                                                                        info.getSize().getHeight());
                                                        decoder.setTargetSampleSize(
                                                                Math.max(1, dimension / 1440));
                                                        decoder.setAllocator(
                                                                ImageDecoder.ALLOCATOR_SOFTWARE);
                                                    });
                                } else {
                                    BitmapFactory.Options opt = new BitmapFactory.Options();
                                    opt.inJustDecodeBounds = true;
                                    try (InputStream f =
                                            getContentResolver().openInputStream(uri)) {
                                        BitmapFactory.decodeStream(f, null, opt);
                                    }
                                    opt.inJustDecodeBounds = false;
                                    opt.inSampleSize = 1;
                                    while (Math.max(opt.outHeight, opt.outWidth) / opt.inSampleSize
                                            > 2048) opt.inSampleSize *= 2;
                                    try (InputStream f =
                                            getContentResolver().openInputStream(uri)) {
                                        bitmap = BitmapFactory.decodeStream(f, null, opt);
                                    }
                                }
                                String jpg = RiffAccessibilityService.encodePhoto(bitmap);
                                bitmap.recycle();
                                runOnUiThread(() -> deliver(jpg));
                            } catch (Exception e) {
                                runOnUiThread(() -> deliver(null));
                            }
                        },
                        "photo-import")
                .start();
    }

    private void deliver(String jpg) {
        RiffBubbleService.selectedPhoto(sequence, jpg);
        finish();
    }
}
