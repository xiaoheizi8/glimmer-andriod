package cn.yzfy.glimmer.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 端侧压图：目标长边 ≤1280、JPEG ≤500KB（省流量 + 服务端 multipart 5MB 硬限 + 视觉 token 成本）。
 */
public final class ImageShrink {

    private ImageShrink() {
    }

    /** @return 压缩后的缓存文件；解码失败返回 null */
    public static File shrink(Context ctx, Uri source) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = ctx.getContentResolver().openInputStream(source)) {
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0) {
                return null;
            }
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / sample > 1280) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bmp;
            try (InputStream is = ctx.getContentResolver().openInputStream(source)) {
                bmp = BitmapFactory.decodeStream(is, null, opts);
            }
            if (bmp == null) {
                return null;
            }
            File dir = new File(ctx.getCacheDir(), "img");
            dir.mkdirs();
            File out = new File(dir, "send_" + System.currentTimeMillis() + ".jpg");
            int quality = 82;
            for (int i = 0; i < 4; i++) {
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    bmp.compress(Bitmap.CompressFormat.JPEG, quality, fos);
                }
                if (out.length() <= 500 * 1024 || i == 3) {
                    break;
                }
                quality -= 20;
            }
            bmp.recycle();
            return out;
        } catch (Exception e) {
            return null;
        }
    }
}
