package cn.yzfy.glimmer.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {LocalMessage.class, LocalConversation.class}, version = 2, exportSchema = false)
public abstract class GlimmerDb extends RoomDatabase {

    private static volatile GlimmerDb instance;

    public abstract MessageDao messageDao();

    public abstract ConversationDao conversationDao();

    public static GlimmerDb get(Context ctx) {
        if (instance == null) {
            synchronized (GlimmerDb.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(ctx.getApplicationContext(), GlimmerDb.class, "glimmer.db")
                            .fallbackToDestructiveMigration()   // M1 阶段 schema 未稳定
                            .build();
                }
            }
        }
        return instance;
    }
}
