package com.example.androidmessageapp.data.local.dao;

import androidx.room.Dao;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Upsert;
import com.example.androidmessageapp.data.local.entity.ChatCacheEntity;

@Dao
public interface ChatCacheDao {
    @Query("SELECT substr(payload, :start, 65536) FROM chat_cache WHERE serverId = :server AND userId = :user AND cacheKey = :key")
    String loadChunk(String server, String user, String key, int start);

    @Transaction
    default String load(String server, String user, String key) {
        // Keep large histories below the Android cursor window's per-row limit.
        StringBuilder payload = new StringBuilder();
        for (int start = 1; ; start += 65536) {
            String chunk = loadChunk(server, user, key, start);
            if (chunk == null) return null;
            payload.append(chunk);
            if (chunk.length() < 65536) return payload.toString();
        }
    }

    @Query("SELECT payload FROM chat_cache WHERE serverId = :server AND userId = :user AND cacheKey IN (:keys)")
    java.util.List<String> loadSmallEntries(String server, String user, java.util.List<String> keys);

    @Query("DELETE FROM chat_cache WHERE serverId = :server AND userId = :user AND cacheKey LIKE 'calls:%'")
    void clearCalls(String server, String user);

    @Upsert void save(ChatCacheEntity row);

    @Query("DELETE FROM chat_cache WHERE serverId = :server AND userId = :user AND cacheKey = :key")
    void remove(String server, String user, String key);

    @Query("DELETE FROM chat_cache WHERE serverId = :server AND userId = :user")
    void clearChats(String server, String user);

    @Query("DELETE FROM people_lists WHERE serverId = :server AND userId = :user")
    void clearPeople(String server, String user);

    @Transaction
    default void clearAccount(String server, String user) {
        clearPeople(server, user);
        clearChats(server, user);
    }
}
