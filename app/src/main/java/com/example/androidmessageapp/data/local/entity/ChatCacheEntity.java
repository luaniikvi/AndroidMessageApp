package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;

@Entity(tableName = "chat_cache", primaryKeys = {"serverId", "userId", "cacheKey"})
public final class ChatCacheEntity {
    @NonNull public final String serverId;
    @NonNull public final String userId;
    @NonNull public final String cacheKey;
    @NonNull public final String payload;

    public ChatCacheEntity(@NonNull String serverId, @NonNull String userId,
            @NonNull String cacheKey, @NonNull String payload) {
        this.serverId = serverId;
        this.userId = userId;
        this.cacheKey = cacheKey;
        this.payload = payload;
    }
}
