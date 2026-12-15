package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;

/** An empty synced list is distinct from a list that has never been loaded. */
@Entity(tableName = "people_lists", primaryKeys = {"serverId", "userId", "kind"})
public final class PeopleListEntity {
    @NonNull public final String serverId;
    @NonNull public final String userId;
    @NonNull public final String kind;
    public final String nextCursor;
    public final long savedAt;

    public PeopleListEntity(@NonNull String serverId, @NonNull String userId, @NonNull String kind,
            String nextCursor, long savedAt) {
        this.serverId = serverId;
        this.userId = userId;
        this.kind = kind;
        this.nextCursor = nextCursor;
        this.savedAt = savedAt;
    }
}
