package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(tableName = "people_cache", primaryKeys = {"serverId", "userId", "kind", "peerId"},
        indices = @Index({"serverId", "userId", "kind", "position"}),
        foreignKeys = @ForeignKey(entity = PeopleListEntity.class,
                parentColumns = {"serverId", "userId", "kind"},
                childColumns = {"serverId", "userId", "kind"}, onDelete = ForeignKey.CASCADE))
public final class CachedPersonEntity {
    @NonNull public final String serverId;
    @NonNull public final String userId;
    @NonNull public final String kind;
    @NonNull public final String peerId;
    public final long position;
    public final String requestId;
    @NonNull public final String displayName;
    public final String username;
    public final String bio;
    public final String avatarAttachmentId;

    public CachedPersonEntity(@NonNull String serverId, @NonNull String userId, @NonNull String kind,
            @NonNull String peerId, long position, String requestId, @NonNull String displayName,
            String username, String bio, String avatarAttachmentId) {
        this.serverId = serverId;
        this.userId = userId;
        this.kind = kind;
        this.peerId = peerId;
        this.position = position;
        this.requestId = requestId;
        this.displayName = displayName;
        this.username = username;
        this.bio = bio;
        this.avatarAttachmentId = avatarAttachmentId;
    }
}
