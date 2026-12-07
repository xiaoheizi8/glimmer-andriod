package cn.yzfy.glimmer.net;

import java.util.List;
import java.util.Map;

import cn.yzfy.glimmer.model.Models;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Multipart;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Part;
import retrofit2.http.Path;
import retrofit2.http.Query;

/**
 * glimmer-server REST 契约（选型 §3.5 / dev-plan §3）。
 */
public interface GlimmerApi {

    @POST("api/auth/code/send")
    Call<Object> sendCode(@Body Map<String, String> body);

    @POST("api/auth/register")
    Call<Models.ApiResponse<Models.TokenPair>> register(@Body Map<String, String> body);

    @POST("api/auth/login")
    Call<Models.ApiResponse<Models.TokenPair>> login(@Body Map<String, String> body);

    @POST("api/auth/refresh")
    Call<Models.ApiResponse<Models.TokenPair>> refresh(@Body Map<String, String> body);

    @GET("api/user/me")
    Call<Models.ApiResponse<Models.UserInfo>> me();

    @GET("api/personas")
    Call<Models.ApiResponse<List<Models.PersonaItem>>> personas();

    @GET("api/personas/templates")
    Call<Models.ApiResponse<List<Models.PersonaTemplate>>> personaTemplates();

    /** 新建自定义人格（端上保存成功后刷新列表即可，不取回实体） */
    @POST("api/personas")
    Call<Models.ApiResponse<Object>> createPersona(@Body Map<String, String> body);

    /** 详情：本人 ugc 带 prompt（编辑回显） */
    @GET("api/personas/{code}")
    Call<Models.ApiResponse<Models.PersonaItem>> personaDetail(@Path("code") String code);

    @PUT("api/personas/{code}")
    Call<Models.ApiResponse<Object>> updatePersona(@Path("code") String code, @Body Map<String, String> body);

    @retrofit2.http.DELETE("api/personas/{code}")
    Call<Models.ApiResponse<Object>> deletePersona(@Path("code") String code);

    @GET("api/conversations")
    Call<Models.Page<Models.ConversationItem>> conversations(@Query("current") int current,
                                                             @Query("size") int size);

    /** 新建空会话（会话列表「＋」）→ R<ConversationItem> */
    @POST("api/conversations")
    Call<Models.ApiResponse<Models.ConversationItem>> createConversation(@Body Map<String, String> body);

    /** Room 增量同步：返回 id > cursor 的消息（服务端已解密） */
    @GET("api/conversations/{id}/messages")
    Call<List<Models.MessageItem>> syncMessages(@Path("id") long conversationId,
                                                @Query("cursor") long cursor,
                                                @Query("limit") int limit);

    /** 聊天图片上传（multipart，file 字段）→ R<UploadVO> */
    @Multipart
    @POST("api/uploads")
    Call<Models.ApiResponse<Models.UploadResult>> upload(@Part MultipartBody.Part file);

    // ---------- 账号收尾（M2/M3） ----------

    /** 验证码重置密码（scene=reset） */
    @POST("api/auth/password/reset")
    Call<Models.ApiResponse<Object>> resetPassword(@Body Map<String, String> body);

    /** 登出：服务端吊销 access(jti)+refresh */
    @POST("api/auth/logout")
    Call<Models.ApiResponse<Object>> logout(@Body Map<String, String> body);

    // ---------- 记忆管理 ----------

    @GET("api/memories")
    Call<Models.ApiResponse<List<Models.MemoryItem>>> memories(@Query("limit") int limit);

    @GET("api/memories/search")
    Call<Models.ApiResponse<List<Models.MemoryItem>>> searchMemories(@Query("q") String q,
                                                                     @Query("topK") int topK);

    @POST("api/memories/{id}/pin")
    Call<Models.ApiResponse<Object>> pinMemory(@Path("id") long id, @Body Map<String, Boolean> body);

    @retrofit2.http.DELETE("api/memories/{id}")
    Call<Models.ApiResponse<Object>> deleteMemory(@Path("id") long id);

    // ---------- 设置 / 账单 ----------

    @GET("api/settings")
    Call<Models.ApiResponse<Models.SettingInfo>> settings();

    @PUT("api/settings")
    Call<Models.ApiResponse<Models.SettingInfo>> updateSettings(@Body Models.SettingInfo body);

    @GET("api/billing/summary")
    Call<Models.ApiResponse<Models.BillingSummary>> billing(@Query("from") String from,
                                                            @Query("to") String to);
}
