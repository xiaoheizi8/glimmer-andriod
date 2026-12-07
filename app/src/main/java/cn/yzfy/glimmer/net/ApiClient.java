package cn.yzfy.glimmer.net;

import android.text.TextUtils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import cn.yzfy.glimmer.BuildConfig;
import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.model.Models;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.RequestBody;
import okhttp3.Request;
import okhttp3.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * 单例网络层：auth header 注入 + 超时预算（SSE read 120s）。
 */
public final class ApiClient {

    public static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static volatile OkHttpClient http;
    private static volatile GlimmerApi api;
    private static SessionStore store;

    private ApiClient() {
    }

    public static synchronized void init(SessionStore sessionStore) {
        store = sessionStore;
        http = null;
        api = null;
    }

    public static OkHttpClient http() {
        OkHttpClient c = http;
        if (c == null) {
            synchronized (ApiClient.class) {
                c = http;
                if (c == null) {
                    c = new OkHttpClient.Builder()
                            .connectTimeout(15, TimeUnit.SECONDS)
                            .readTimeout(120, TimeUnit.SECONDS)   // SSE 长流
                            .writeTimeout(20, TimeUnit.SECONDS)
                            .retryOnConnectionFailure(true)
                            .addInterceptor(authHeader())
                            .authenticator(new RefreshAuthenticator())
                            .build();
                    http = c;
                }
            }
        }
        return c;
    }

    public static GlimmerApi api() {
        GlimmerApi a = api;
        if (a == null) {
            synchronized (ApiClient.class) {
                a = api;
                if (a == null) {
                    a = new Retrofit.Builder()
                            .baseUrl(BuildConfig.API_BASE)
                            .client(http())
                            .addConverterFactory(GsonConverterFactory.create(GSON))
                            .build()
                            .create(GlimmerApi.class);
                    api = a;
                }
            }
        }
        return a;
    }

    /** TODO M1 后半：401 -> 静默 refresh -> 重放（TokenAuthenticator）。 */
    private static Interceptor authHeader() {
        return chain -> {
            Request.Builder b = chain.request().newBuilder();
            String token = store == null ? null : store.access();
            if (!TextUtils.isEmpty(token)) {
                b.header("Authorization", "Bearer " + token);
            }
            return chain.proceed(b.build());
        };
    }

    /**
     * access 过期时用 refresh 静默续期并重放一次；auth 域请求本身不重试（防环）。
     * 单实例内存锁即可（多设备并发刷新冲突留待 refresh rotation 检测，M4）。
     */
    static class RefreshAuthenticator implements okhttp3.Authenticator {
        @Override
        public Request authenticate(okhttp3.Route route, Response response) throws IOException {
            String path = response.request().url().encodedPath();
            if (path.startsWith("/api/auth/")) {
                return null;
            }
            if (response.request().header("X-Retried") != null) {
                return null;   // 已重放过，放弃
            }
            String rt = store == null ? null : store.refresh();
            if (rt == null) {
                return null;
            }
            try {
                Request req = new Request.Builder()
                        .url(baseUrl() + "api/auth/refresh")
                        .header("Content-Type", "application/json")
                        .post(RequestBody.create("{\"refreshToken\":\"" + rt + "\"}",
                                MediaType.parse("application/json")))
                        .build();
                // 用无 authenticator 的裸客户端，避免递归
                try (Response r = new OkHttpClient.Builder().build().newCall(req).execute()) {
                    if (!r.isSuccessful() || r.body() == null) {
                        return null;
                    }
                    Models.ApiResponse<Models.TokenPair> parsed = GSON.fromJson(r.body().string(),
                            new TypeToken<Models.ApiResponse<Models.TokenPair>>() {
                            }.getType());
                    if (parsed == null || !parsed.ok() || parsed.data == null) {
                        return null;
                    }
                    store.saveTokens(parsed.data.accessToken, parsed.data.refreshToken);
                    return response.request().newBuilder()
                            .header("Authorization", "Bearer " + parsed.data.accessToken)
                            .header("X-Retried", "1")
                            .build();
                }
            } catch (Exception e) {
                return null;
            }
        }
    }

    public static String baseUrl() {
        return BuildConfig.API_BASE;
    }

    static String json(Object o) {
        return GSON.toJson(o);
    }
}
