package cn.yzfy.glimmer.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.yzfy.glimmer.net.ApiClient;

/**
 * 极简图片加载（不引 Glide）：LruCache + 单线程池 + tag 校验防复用错位。
 * 支持 /uploads/...（相对服务端）、本地文件绝对路径（发送即时回显）、
 * http(s) 完整 URL（表情包 jsdelivr CDN）；GIF 走 ImageDecoder 动图渲染（API 28+）。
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
            if (isAnimated(key)) {
                byte[] data = fetchBytes(key);
                MAIN.post(() -> {
                    if (!ref.equals(view.getTag()) || data == null) {
                        return;
                    }
                    try {
                        Drawable d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(data));
                        view.setImageDrawable(d);
                        if (d instanceof AnimatedImageDrawable) {
                            ((AnimatedImageDrawable) d).start();
                        }
                    } catch (Exception ignored) {
                    }
                });
                return;
            }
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

    private static boolean isAnimated(String url) {
        String p = url.toLowerCase(Locale.ROOT);
        int q = p.indexOf('?');
        return (q > 0 ? p.substring(0, q) : p).endsWith(".gif");
    }

    private static byte[] fetchBytes(String url) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            if (c.getResponseCode() != 200) {
                return null;
            }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            long cap = 8L * 1024 * 1024;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > cap) {
                    c.disconnect();
                    return null;
                }
            }
            c.disconnect();
            return bo.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static String keyOf(String ref) {
        if (ref.startsWith("/uploads/")) {
            return ApiClient.baseUrl() + ref.substring(1);
        }
        return ref;
    }

    private static Bitmap decode(String ref) {
        try {
            if (ref.startsWith("/uploads/") || ref.startsWith("http")) {
                byte[] data = fetchBytes(keyOf(ref));
                return data == null ? null : BitmapFactory.decodeByteArray(data, 0, data.length);
            }
            return BitmapFactory.decodeFile(new File(ref).getAbsolutePath());
        } catch (Exception e) {
            return null;
        }
    }
}
