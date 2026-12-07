package cn.yzfy.glimmer.model;

import java.util.List;
import java.util.Map;

/**
 * 与服务端 VO/DTO 对齐的客户端模型（camelCase，Gson 直映）。
 * 字段名以 weiguang-dev-plan.md §3 API 契约为准。
 */
public final class Models {

    private Models() {
    }

    /** R<T> */
    public static class ApiResponse<T> {
        public int code;
        public String msg;
        public T data;

        public boolean ok() {
            return code == 0;
        }
    }

    /** PageResult<T>（注意：分页接口不套 R） */
    public static class Page<T> {
        public List<T> records;
        public long total;
        public long current;
        public long size;
    }

    public static class TokenPair {
        public String accessToken;
        public String refreshToken;
        public String tokenType;
        public long expiresIn;
        public UserInfo user;
    }

    public static class UserInfo {
        public long id;
        public String email;
        public String nickname;
        public String personaCode;
    }

    /** 人格卡片（/api/personas） */
    public static class PersonaItem {
        public String code;
        public String name;
        public String tagline;
        public String avatarKey;
        public Boolean isDefault;
        public boolean custom;
        /** 仅详情接口且本人 ugc 时返回（编辑回显） */
        public String prompt;
    }

    /** 创建模板（/api/personas/templates） */
    public static class PersonaTemplate {
        public String name;
        public String tagline;
        public String avatarKey;
        public String prompt;
    }

    public static class ConversationItem {
        public long id;
        public String personaCode;
        public String channel;
        public String title;
        public int messageCount;
        public String lastMessageAt;
    }

    public static class MessageItem {
        public long id;
        public String role;
        public String kind;
        public String content;
        public boolean degraded;
        public Map<String, Object> meta;
        public String createdAt;
    }

    /** POST /api/uploads 返回 */
    public static class UploadResult {
        public String url;
        public long size;
    }

    /** 记忆条目（GET /api/memories | /api/memories/search） */
    public static class MemoryItem {
        public long id;
        public String modality;
        public String summary;
        public List<String> keywords;
        public List<String> tags;
        public Double heat;
        public Boolean pinned;
        public String occurredAt;
        public String createdAt;
        public Double score;      // 仅搜索返回
        public Boolean degraded;  // 解密失败
    }

    /** 用户设置（GET/PUT /api/settings） */
    public static class SettingInfo {
        public String personaCode;
        public Boolean careEnabled;
        public String quietStart;   // HH:mm
        public String quietEnd;
        public Integer maxCarePerDay;
    }

    /** 账单（GET /api/billing/summary） */
    public static class BillingDay {
        public String day;
        public String provider;
        public String kind;
        public long calls;
        public long promptTokens;
        public long completionTokens;
        public Double cost;
    }

    public static class BillingSummary {
        public String from;
        public String to;
        public long totalCalls;
        public long totalPromptTokens;
        public long totalCompletionTokens;
        public Double totalCost;
        public List<BillingDay> days;
    }
}
