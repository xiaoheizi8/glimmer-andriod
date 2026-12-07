package cn.yzfy.glimmer.net;

import android.text.TextUtils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.sse.EventSource;
import okhttp3.sse.EventSourceListener;
import okhttp3.sse.EventSources;

/**
 * SSE 流式对话客户端。事件协议（dev-plan §3）：meta -> delta* -> (memory_ref)? -> done / error。
 */
public final class ChatStreamClient {

    public interface Callback {
        void onMeta(long conversationId, long userMessageId);

        void onDelta(String text);

        /** 记忆命中条数（服务端只发 count，记忆原文不出服务端） */
        void onMemoryRef(int count);

        void onDone(long conversationId, long messageId, long totalMs);

        void onError(int code, String msg);
    }

    private ChatStreamClient() {
    }

    /**
     * @param conversationId 传 0 表示新会话（服务端创建后经 meta 回传）
     * @param personaCode    人格 code；仅新会话生效（一人格一活跃线程）
     * @param imageUrl       图片附件相对 URL（/uploads/...），可空；非空走视觉模型
     */
    public static EventSource stream(Long conversationId, String personaCode, String content,
                                     String imageUrl, Callback cb) {
        return stream(conversationId, personaCode, content, imageUrl, false, cb);
    }

    /** forceNew=true：服务端跳过人格会话复用，开新线程（会话列表「＋」后首条消息） */
    public static EventSource stream(Long conversationId, String personaCode, String content,
                                     String imageUrl, boolean forceNew, Callback cb) {
        JsonObject body = new JsonObject();
        if (conversationId != null && conversationId > 0) {
            body.addProperty("conversationId", conversationId);
        }
        if (!TextUtils.isEmpty(personaCode)) {
            body.addProperty("personaCode", personaCode);
        }
        if (forceNew) {
            body.addProperty("forceNew", true);
        }
        if (!TextUtils.isEmpty(imageUrl)) {
            body.addProperty("imageUrl", imageUrl);
        }
        body.addProperty("content", content);
        body.addProperty("clientMsgId", UUID.randomUUID().toString());

        Request req = new Request.Builder()
                .url(ApiClient.baseUrl() + "api/chat/stream")
                .header("Accept", "text/event-stream")
                .post(RequestBody.create(ApiClient.GSON.toJson(body),
                        MediaType.parse("application/json; charset=utf-8")))
                .build();

        return EventSources.createFactory(ApiClient.http()).newEventSource(req, new EventSourceListener() {
            @Override
            public void onEvent(EventSource es, String id, String type, String data) {
                try {
                    switch (type == null ? "message" : type) {
                        case "meta": {
                            JsonObject o = JsonParser.parseString(data).getAsJsonObject();
                            cb.onMeta(o.get("conversationId").getAsLong(),
                                    o.get("userMessageId").getAsLong());
                            break;
                        }
                        case "delta": {
                            JsonObject o = JsonParser.parseString(data).getAsJsonObject();
                            String t = o.has("t") ? o.get("t").getAsString() : "";
                            if (!TextUtils.isEmpty(t)) {
                                cb.onDelta(t);
                            }
                            break;
                        }
                        case "memory_ref": {
                            // 载荷 {"count":N}；兼容旧版数组载荷
                            com.google.gson.JsonElement el = JsonParser.parseString(data);
                            int n = el.isJsonArray() ? el.getAsJsonArray().size()
                                    : el.getAsJsonObject().has("count")
                                    ? el.getAsJsonObject().get("count").getAsInt() : 0;
                            cb.onMemoryRef(n);
                            break;
                        }
                        case "done": {
                            JsonObject o = JsonParser.parseString(data).getAsJsonObject();
                            cb.onDone(o.has("conversationId") ? o.get("conversationId").getAsLong() : 0L,
                                    o.has("messageId") ? o.get("messageId").getAsLong() : 0L,
                                    o.has("totalMs") ? o.get("totalMs").getAsLong() : 0L);
                            break;
                        }
                        case "error": {
                            JsonObject o = JsonParser.parseString(data).getAsJsonObject();
                            cb.onError(o.has("code") ? o.get("code").getAsInt() : 5000,
                                    o.has("msg") ? o.get("msg").getAsString() : "服务异常");
                            break;
                        }
                        default:
                            break;
                    }
                } catch (Exception e) {
                    // 错误文案不带 data 原文：载荷可能含用户内容，UI 与日志都不该二次外泄
                    cb.onError(-1, "消息格式异常，已忽略");
                }
            }

            @Override
            public void onFailure(EventSource es, Throwable t, Response response) {
                int code = response == null ? -1 : response.code();
                cb.onError(code == 401 ? 1000 : -1, "连接中断");
            }
        });
    }

    /** 供其他模块复用的轻量 JSON -> Map（无第三方映射开销）。 */
    public static Map<String, Object> parseMeta(String json) {
        return ApiClient.GSON.fromJson(json, Map.class);
    }
}
