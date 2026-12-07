package cn.yzfy.glimmer.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.yzfy.glimmer.net.ApiClient;

/**
 * 极简图片加载（不引 Glide）：LruCache + 单线程池 + tag 校验防复用错位。
 * 支持 /uploads/...（相对服务端）与本地文件绝对路径（发送时即时回显）。
 */
public final class NetImage {

    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>(12 * 1024 * 1024) {
                @Override
                protected int sizeOf(String k, Bitmap b) {
                    return b.getByteCount();
                }
            };
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private NetImage() {
    }

    public static void load(ImageView view, String ref) {
        if (ref == null || ref.isEmpty()) {
            view.setVisibility(ImageView.GONE);
            return;
        }
        view.setVisibility(ImageView.VISIBLE);
        view.setTag(ref);
        String key = keyOf(ref);
        Bitmap hit = CACHE.get(key);
        if (hit != null) {
            view.setImageBitmap(hit);
            return;
        }
        POOL.execute(() -> {
            Bitmap bmp = decode(ref);
            if (bmp != null) {
                CACHE.put(key, bmp);
            }
            MAIN.post(() -> {
                if (ref.equals(view.getTag()) && bmp != null) {
                    view.setImageBitmap(bmp);
                }
            });
        });
    }

    private static String keyOf(String ref) {
        return ref.startsWith("/uploads/") ? ApiClient.baseUrl() + ref.substring(1) : ref;
    }

    private static Bitmap decode(String ref) {
        try {
            if (ref.startsWith("/uploads/")) {
                HttpURLConnection c = (HttpURLConnection) new URL(keyOf(ref)).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(15000);
                if (c.getResponseCode() != 200) {
                    return null;
                }
                Bitmap b = BitmapFactory.decodeStream(c.getInputStream());
                c.disconnect();
                return b;
            }
            return BitmapFactory.decodeFile(new File(ref).getAbsolutePath());
        } catch (Exception e) {
            return null;
        }
    }
}
