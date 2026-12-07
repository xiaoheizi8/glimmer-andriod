package cn.yzfy.glimmer.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 本地消息缓存。服务端 message.id（BIGSERIAL 单调游标）为唯一键，重放幂等。
 * 注意：正文明文存端侧（用户设备），服务端才是密文存储——与 DBA §5 边界一致。
 */
@Entity(tableName = "message", indices = {
        @Index(value = {"serverId"}, unique = true),
        @Index(value = {"convId", "serverId"})
})
public class LocalMessage {

    @PrimaryKey(autoGenerate = true)
    public long seq;

    @NonNull
    public long serverId;

    public long convId;

    /** user / assistant */
    public String role;

    public String kind;

    public String content;

    /** 图片消息的相对 URL（/uploads/...）；文本消息为 null */
    public String imageUrl;

    /** 服务端 createdAt 原样 ISO 串（展示排序用 serverId 即可，这里留审计） */
    public String createdAt;

    public long tsLocal;
}
