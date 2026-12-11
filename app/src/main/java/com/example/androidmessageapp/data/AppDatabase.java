package com.example.androidmessageapp.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.example.androidmessageapp.data.dao.ConversationDao;
import com.example.androidmessageapp.data.dao.FriendDao;
import com.example.androidmessageapp.data.dao.FriendRequestDao;
import com.example.androidmessageapp.data.dao.MessageDao;
import com.example.androidmessageapp.data.dao.UserDao;
import com.example.androidmessageapp.data.entities.ConversationEntity;
import com.example.androidmessageapp.data.entities.ConversationMemberEntity;
import com.example.androidmessageapp.data.entities.FriendEntity;
import com.example.androidmessageapp.data.entities.FriendRequestEntity;
import com.example.androidmessageapp.data.entities.MessageEntity;
import com.example.androidmessageapp.data.entities.UserEntity;

@Database(
        entities = {
                MessageEntity.class,
                UserEntity.class,
                ConversationEntity.class,
                ConversationMemberEntity.class,
                FriendEntity.class,
                FriendRequestEntity.class
        },
        version = 2
)
public abstract class AppDatabase extends RoomDatabase {
    private static final String DATABASE_NAME = "app.db";
    private static AppDatabase instance;

    public static synchronized AppDatabase getInstance(Context context){
        if (instance == null) {
            instance = Room.databaseBuilder(
                    context.getApplicationContext(),
                    AppDatabase.class,
                    DATABASE_NAME
            ).addMigrations(LegacyCredentialMigration.FROM_1_TO_2).allowMainThreadQueries().build();
        }
        return instance;
    }

    /** Runs before session restore, including upgrades that never open a legacy screen. */
    public static void retireCredentials(Context context) {
        if (context.getDatabasePath(DATABASE_NAME).exists()) {
            LegacyCredentialMigration.truncateJournal(
                    getInstance(context).getOpenHelper().getWritableDatabase());
        }
    }

    public abstract MessageDao messageDao();
    public abstract UserDao userDao();
    public abstract ConversationDao conversationDao();
    public abstract FriendDao friendDao();
    public abstract FriendRequestDao friendRequestDao();
}
