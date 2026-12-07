package cn.yzfy.glimmer.data;

import android.os.Handler;
import android.os.Looper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import cn.yzfy.glimmer.core.SessionStore;
import cn.yzfy.glimmer.model.Models;
import cn.yzfy.glimmer.net.ApiClient;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * 业务编排：认证 / 会话同步（Room 游标）/ 流式对话转发。
 * 线程模型：DB 在单线程 executor；网络回调回 main。
 */
public class ChatRepository {

    public interface AuthCallback {
        void onOk(Models.TokenPair pair);

        void onFail(int code, String msg);
    }

    public interface SimpleCallback {
        void onOk();

        void onFail(int code, String msg);
    }

    public interface MessagesCallback {
        void onOk(List<LocalMessage> messages);

        void onFail(int code, String msg);
    }

    public interface UploadCallback {
        /** @param url 服务端相对 URL（/uploads/...） */
        void onOk(String url);

        void onFail(int code, String msg);
    }

    private final SessionStore store;
    private final GlimmerDb db;
    private final ExecutorService bg = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public ChatRepository(android.content.Context ctx, SessionStore store) {
        this.store = store;
        this.db = GlimmerDb.get(ctx);
    }

    // ---------- 认证 ----------

    public void sendCode(String email, String scene, SimpleCallback cb) {
        Map<String, String> body = new HashMap<>();
        body.put("email", email);
        body.put("scene", scene);
        ApiClient.api().sendCode(body).enqueue(plainCb(cb));
    }

    public void login(String email, String password, AuthCallback cb) {
        Map<String, String> body = new HashMap<>();
        body.put("email", email);
        body.put("password", password);
        ApiClient.api().login(body).enqueue(authCb(cb));
    }

    public void register(String email, String code, String password, String nickname, AuthCallback cb) {
        Map<String, String> body = new HashMap<>();
        body.put("email", email);
        body.put("code", code);
        body.put("password", password);
        if (nickname != null && !nickname.isEmpty()) {
            body.put("nickname", nickname);
        }
        ApiClient.api().register(body).enqueue(authCb(cb));
    }

    public void logout() {
        store.clear();
        bg.execute(() -> {
            db.getOpenHelper().getWritableDatabase().delete("message", null, null);
            db.getOpenHelper().getWritableDatabase().delete("conversation", null, null);
        });
    }

    // ---------- 图片上传 ----------

    /** 压缩后的本地 JPEG → /api/uploads → 相对 URL */
    public void uploadImage(java.io.File file, UploadCallback cb) {
        okhttp3.RequestBody body = okhttp3.RequestBody.create(file,
                okhttp3.MediaType.parse("image/jpeg"));
        okhttp3.MultipartBody.Part part = okhttp3.MultipartBody.Part.createFormData(
                "file", file.getName(), body);
        ApiClient.api().upload(part).enqueue(new Callback<Models.ApiResponse<Models.UploadResult>>() {
            @Override
            public void onResponse(retrofit2.Call<Models.ApiResponse<Models.UploadResult>> call,
                                   Response<Models.ApiResponse<Models.UploadResult>> resp) {
                Models.ApiResponse<Models.UploadResult> r = resp.body();
                if (resp.isSuccessful() && r != null && r.ok() && r.data != null) {
                    main.post(() -> cb.onOk(r.data.url));
                } else {
                    int code = r != null ? r.code : resp.code();
                    String msg = r != null ? r.msg : "上传失败";
                    main.post(() -> cb.onFail(code, msg));
                }
            }

            @Override
            public void onFailure(retrofit2.Call<Models.ApiResponse<Models.UploadResult>> call, Throwable t) {
                main.post(() -> cb.onFail(-1, "网络不可达"));
            }
        });
    }

    // ---------- 会话 / 消息同步 ----------

    /** 游标感知版：本地游标在 bg 线程读取，避免主线程触库 */
    public void syncMessages(long convId, int limit, MessagesCallback cb) {
        bg.execute(() -> {
            long cursor = cursorOf(convId);
            main.post(() -> syncMessages(convId, cursor, limit, cb));
        });
    }

    /** 游标增量拉取并落 Room，回调返回本地最近 limit 条 */
    public void syncMessages(long convId, long cursor, int limit, MessagesCallback cb) {
        ApiClient.api().syncMessages(convId, cursor, 100).enqueue(new Callback<>() {
            @Override
            public void onResponse(retrofit2.Call<List<Models.MessageItem>> call,
                                   Response<List<Models.MessageItem>> resp) {
                if (!resp.isSuccessful() || resp.body() == null) {
                    main.post(() -> cb.onFail(resp.code(), "同步失败"));
                    return;
                }
                List<Models.MessageItem> items = resp.body();
                bg.execute(() -> {
                    long max = cursor;
                    for (Models.MessageItem it : items) {
                        LocalMessage lm = new LocalMessage();
                        lm.serverId = it.id;
                        lm.convId = convId;
                        lm.role = it.role;
                        lm.kind = it.kind;
                        lm.content = it.content;
                        if (it.meta != null && it.meta.get("image") != null) {
                            lm.imageUrl = String.valueOf(it.meta.get("image"));
                        }
                        lm.createdAt = it.createdAt;
                        lm.tsLocal = System.currentTimeMillis();
                        db.messageDao().insert(lm);
                        max = Math.max(max, it.id);
                    }
                    LocalConversation lc = db.conversationDao().byId(convId);
                    if (lc == null) {
                        lc = new LocalConversation();
                        lc.id = convId;
                    }
                    lc.cursor = max;
                    lc.messageCount = db.messageDao().count(convId);
                    if (lc.lastMessageAt == null) {
                        lc.lastMessageAt = String.valueOf(System.currentTimeMillis());
                    }
                    db.conversationDao().upsert(lc);
                    List<LocalMessage> recent = db.messageDao().recent(convId, limit);
                    main.post(() -> cb.onOk(recent));
                });
            }

            @Override
            public void onFailure(retrofit2.Call<List<Models.MessageItem>> call, Throwable t) {
                main.post(() -> cb.onFail(-1, "网络不可达"));
            }
        });
    }

    /** meta 事件到达时登记会话占位行 */
    public void touchConversation(long convId) {
        bg.execute(() -> {
            if (db.conversationDao().byId(convId) == null) {
                LocalConversation lc = new LocalConversation();
                lc.id = convId;
                lc.cursor = 0;
                lc.messageCount = 0;
                lc.lastMessageAt = String.valueOf(System.currentTimeMillis());
                db.conversationDao().upsert(lc);
            }
        });
    }

    public long cursorOf(long convId) {
        LocalConversation lc = db.conversationDao().byId(convId);
        return lc == null ? 0 : lc.cursor;
    }

    /** UI 直接读本地（main 线程禁用；由调用方在 bg 后回调） */
    public void localMessages(long convId, int limit, MessagesCallback cb) {
        bg.execute(() -> {
            List<LocalMessage> list = db.messageDao().recent(convId, limit);
            main.post(() -> cb.onOk(list));
        });
    }

    // ---------- 人格目录 / 会话列表 ----------

    public interface PersonasCallback {
        void onOk(List<Models.PersonaItem> list);

        void onFail(int code, String msg);
    }

    public interface ConvListCallback {
        void onOk(List<Models.ConversationItem> list);

        void onFail(int code, String msg);
    }

    public interface ConvCreatedCallback {
        void onOk(Models.ConversationItem conv);

        void onFail(int code, String msg);
    }

    /** 新建空会话（personaCode 空走服务端默认人格） */
    public void createConversation(String personaCode, ConvCreatedCallback cb) {
        Map<String, String> body = new HashMap<>();
        if (personaCode != null && !personaCode.isEmpty()) {
            body.put("personaCode", personaCode);
        }
        ApiClient.api().createConversation(body).enqueue(
                new Callback<Models.ApiResponse<Models.ConversationItem>>() {
                    @Override
                    public void onResponse(retrofit2.Call<Models.ApiResponse<Models.ConversationItem>> call,
                                           Response<Models.ApiResponse<Models.ConversationItem>> resp) {
                        Models.ApiResponse<Models.ConversationItem> r = resp.body();
                        if (r != null && r.ok() && r.data != null) {
                            main.post(() -> cb.onOk(r.data));
                        } else {
                            main.post(() -> cb.onFail(r == null ? resp.code() : r.code,
                                    r == null ? "服务异常" : r.msg));
                        }
                    }

                    @Override
                    public void onFailure(retrofit2.Call<Models.ApiResponse<Models.ConversationItem>> call, Throwable t) {
                        main.post(() -> cb.onFail(-1, "网络不可达"));
                    }
                });
    }

    public void listPersonas(PersonasCallback cb) {
        ApiClient.api().personas().enqueue(new Callback<Models.ApiResponse<List<Models.PersonaItem>>>() {
            @Override
            public void onResponse(retrofit2.Call<Models.ApiResponse<List<Models.PersonaItem>>> call,
                                   Response<Models.ApiResponse<List<Models.PersonaItem>>> resp) {
                Models.ApiResponse<List<Models.PersonaItem>> r = resp.body();
                if (r != null && r.ok() && r.data != null && !r.data.isEmpty()) {
                    main.post(() -> cb.onOk(r.data));
                } else {
                    main.post(() -> cb.onFail(r == null ? resp.code() : r.code, "人格列表为空"));
                }
            }

            @Override
            public void onFailure(retrofit2.Call<Models.ApiResponse<List<Models.PersonaItem>>> call, Throwable t) {
                main.post(() -> cb.onFail(-1, "网络不可达"));
            }
        });
    }

    public void listConversations(ConvListCallback cb) {
        ApiClient.api().conversations(1, 50).enqueue(new Callback<Models.Page<Models.ConversationItem>>() {
            @Override
            public void onResponse(retrofit2.Call<Models.Page<Models.ConversationItem>> call,
                                   Response<Models.Page<Models.ConversationItem>> resp) {
                Models.Page<Models.ConversationItem> p = resp.body();
                main.post(() -> cb.onOk(p == null || p.records == null
                        ? java.util.Collections.emptyList() : p.records));
            }

            @Override
            public void onFailure(retrofit2.Call<Models.Page<Models.ConversationItem>> call, Throwable t) {
                main.post(() -> cb.onFail(-1, "网络不可达"));
            }
        });
    }

    // ---------- 内部 ----------

    private retrofit2.Callback<Models.ApiResponse<Models.TokenPair>> authCb(AuthCallback cb) {
        return new Callback<>() {
            @Override
            public void onResponse(retrofit2.Call<Models.ApiResponse<Models.TokenPair>> call,
                                   Response<Models.ApiResponse<Models.TokenPair>> resp) {
                Models.ApiResponse<Models.TokenPair> r = resp.body();
                if (r != null && r.ok() && r.data != null) {
                    store.saveTokens(r.data.accessToken, r.data.refreshToken);
                    if (r.data.user != null) {
                        store.saveUser(r.data.user.id, r.data.user.email, r.data.user.nickname);
                    }
                    main.post(() -> cb.onOk(r.data));
                } else {
                    main.post(() -> cb.onFail(r == null ? resp.code() : r.code,
                            r == null ? "服务异常" : r.msg));
                }
            }

            @Override
            public void onFailure(retrofit2.Call<Models.ApiResponse<Models.TokenPair>> call, Throwable t) {
                main.post(() -> cb.onFail(-1, "网络不可达"));
            }
        };
    }

    private Callback<Object> plainCb(SimpleCallback cb) {
        return new Callback<>() {
            @Override
            public void onResponse(retrofit2.Call<Object> call, Response<Object> resp) {
                // sendCode 返回 R<Void>，HTTP 200 即成功（429 等业务码走 msg）
                main.post(() -> cb.onOk());
            }

            @Override
            public void onFailure(retrofit2.Call<Object> call, Throwable t) {
                main.post(() -> cb.onFail(-1, "网络不可达"));
            }
        };
    }
}
