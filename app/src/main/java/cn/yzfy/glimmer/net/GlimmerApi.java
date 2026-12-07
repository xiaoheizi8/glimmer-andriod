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
}
