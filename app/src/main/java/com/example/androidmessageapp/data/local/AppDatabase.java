package com.example.androidmessageapp.data.local;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.AutoMigration;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.example.androidmessageapp.data.local.dao.ConversationDao;
import com.example.androidmessageapp.data.local.dao.ChatCacheDao;
import com.example.androidmessageapp.data.local.entity.ChatCacheEntity;
import com.example.androidmessageapp.data.local.dao.FriendDao;
import com.example.androidmessageapp.data.local.dao.FriendRequestDao;
import com.example.androidmessageapp.data.local.dao.MessageDao;
import com.example.androidmessageapp.data.local.dao.PeopleCacheDao;
import com.example.androidmessageapp.data.local.dao.UserDao;
import com.example.androidmessageapp.data.local.entity.CachedPersonEntity;
import com.example.androidmessageapp.data.local.entity.ConversationEntity;
import com.example.androidmessageapp.data.local.entity.ConversationMemberEntity;
import com.example.androidmessageapp.data.local.entity.FriendEntity;
import com.example.androidmessageapp.data.local.entity.FriendRequestEntity;
import com.example.androidmessageapp.data.local.entity.MessageEntity;
import com.example.androidmessageapp.data.local.entity.PeopleListEntity;
import com.example.androidmessageapp.data.local.entity.UserEntity;

@Database(
        entities = {
                MessageEntity.class,
                UserEntity.class,
                ConversationEntity.class,
                ConversationMemberEntity.class,
                FriendEntity.class,
                FriendRequestEntity.class,
                ChatCacheEntity.class,
                PeopleListEntity.class,
                CachedPersonEntity.class
        },
        autoMigrations = @AutoMigration(from = 3, to = 4),
        version = 4
)
public abstract class AppDatabase extends RoomDatabase {
    private static final String DATABASE_NAME = "app.db";
    private static volatile AppDatabase instance;

    /**
     * One connection per process. Main-thread queries stay disabled: every read and write runs on
     * a background executor owned by the process composition, so a synchronous DAO call is a programming error
     * rather than a frame drop.
     */
    @NonNull
    public static AppDatabase getInstance(@NonNull Context context) {
        AppDatabase local = instance;
        if (local == null) {
            synchronized (AppDatabase.class) {
                local = instance;
                if (local == null) {
                    local = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            DATABASE_NAME
                    ).addMigrations(LegacyCredentialMigration.FROM_1_TO_2,
                            LegacyCredentialMigration.FROM_2_TO_3).build();
                    instance = local;
                }
            }
        }
        return local;
    }

    /** Runs before session restore, including upgrades that never open a legacy screen. */
    public static void retireCredentials(Context context) {
        if (context.getDatabasePath(DATABASE_NAME).exists()) {
            LegacyCredentialMigration.truncateJournal(
                    getInstance(context).getOpenHelper().getWritableDatabase());
        }
    }

    public abstract MessageDao messageDao();
    public abstract ChatCacheDao chatCacheDao();
    public abstract PeopleCacheDao peopleCacheDao();
    public abstract UserDao userDao();
    public abstract ConversationDao conversationDao();
    public abstract FriendDao friendDao();
    public abstract FriendRequestDao friendRequestDao();
}

