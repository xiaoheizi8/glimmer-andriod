package cn.yzfy.glimmer.net;

import android.os.Handler;
import android.os.Looper;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.concurrent.TimeUnit;

import cn.yzfy.glimmer.core.SessionStore;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * 语音 WS 客户端（协议 v1）。
 * 上行：{"type":"say","content":...} / {"type":"cancel"}
 * 下行：JSON 帧 meta/delta/sentence/audio_begin/done/error + 二进制帧 PCM16 mono 24000。
 */
public class VoiceWsClient {

    public interface Listener {
        /** 二进制 PCM 块（okhttp 后台线程回调，直接喂 AudioTrack） */
        void onAudio(byte[] pcm);

        /** JSON 事件（main 线程） */
        void onEvent(String type, JsonObject payload);

        void onOpen();

        void onClosed(String reason);
    }

    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile WebSocket ws;
    private volatile boolean open;

    public VoiceWsClient(Listener l) {
        this.listener = l;
    }

    public void connect(SessionStore store) {
        String token = store.access();
        String base = ApiClient.baseUrl();               // http(s)://host/
        String url = base.replace("http", "ws") + "ws/voice?token=" + token;

        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)   // 长连接不断读
                .pingInterval(20, TimeUnit.SECONDS)
                .build();
        Request req = new Request.Builder().url(url).build();
        ws = client.newWebSocket(req, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                open = true;
                main.post(listener::onOpen);
            }

            @Override
            public void onMessage(WebSocket webSocket, okio.ByteString bytes) {
                listener.onAudio(bytes.toByteArray());
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                try {
                    JsonObject ev = JsonParser.parseString(text).getAsJsonObject();
                    String type = ev.has("type") ? ev.get("type").getAsString() : "";
                    main.post(() -> listener.onEvent(type, ev));
                } catch (Exception ignore) {
                }
            }

            @Override
            public void onClosing(WebSocket webSocket, int code, String reason) {
                webSocket.close(1000, null);
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                open = false;
                main.post(() -> listener.onClosed("连接结束"));
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                open = false;
                main.post(() -> listener.onClosed("网络中断"));
            }
        });
    }

    public boolean isOpen() {
        return open;
    }

    public void say(String content) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "say");
        o.addProperty("content", content);
        WebSocket w = ws;
        if (open && w != null) {
            w.send(o.toString());
        }
    }

    public void cancel() {
        WebSocket w = ws;
        if (open && w != null) {
            JsonObject o = new JsonObject();
            o.addProperty("type", "cancel");
            w.send(o.toString());
        }
    }

    public void close() {
        open = false;
        WebSocket w = ws;
        ws = null;
        if (w != null) {
            w.close(1000, "bye");
        }
    }
}
