package cn.yzfy.glimmer.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface ConversationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(LocalConversation c);

    @Query("SELECT * FROM conversation ORDER BY lastMessageAt DESC LIMIT :limit")
    List<LocalConversation> list(int limit);

    @Query("SELECT * FROM conversation WHERE id = :id")
    LocalConversation byId(long id);

    @Query("UPDATE conversation SET cursor = :cursor, messageCount = :count WHERE id = :id")
    void updateCursor(long id, long cursor, int count);
}
