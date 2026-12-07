package cn.yzfy.glimmer.data;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

/**
 * 全部同步方法（无 Rx/协程），由 ChatRepository 的单线程 executor 调用。
 */
@Dao
public interface MessageDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insert(LocalMessage m);

    @Query("SELECT * FROM message WHERE convId = :convId ORDER BY serverId ASC LIMIT :limit")
    List<LocalMessage> recent(long convId, int limit);

    @Query("SELECT COUNT(*) FROM message WHERE convId = :convId")
    int count(long convId);
}
