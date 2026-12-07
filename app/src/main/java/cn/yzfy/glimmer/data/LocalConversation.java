package cn.yzfy.glimmer.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "conversation")
public class LocalConversation {

    @PrimaryKey
    @NonNull
    public long id;               // 服务端 id

    public String title;
    public String personaCode;
    public int messageCount;
    public String lastMessageAt;

    /** 已同步到的最大服务端消息 id（Room 同步游标） */
    public long cursor;
}
