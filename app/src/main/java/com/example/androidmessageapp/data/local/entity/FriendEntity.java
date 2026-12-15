package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;

import com.example.androidmessageapp.common.TimeFormatter;

import java.util.Objects;

@Entity(
        tableName = "friends",
        primaryKeys = {"user_id", "friend_id"},
        foreignKeys = {
                @ForeignKey(
                        entity = UserEntity.class,
                        parentColumns = "id",
                        childColumns = "user_id",
                        onDelete = ForeignKey.CASCADE
                ),
                @ForeignKey(
                        entity = UserEntity.class,
                        parentColumns = "id",
                        childColumns = "friend_id",
                        onDelete = ForeignKey.CASCADE
                )
        },
        indices = {
                @Index("user_id"),
                @Index("friend_id")
        }
)
public class FriendEntity {
    @NonNull
    @ColumnInfo(name = "user_id")
    private String userId;

    @NonNull
    @ColumnInfo(name = "friend_id")
    private String friendId;

    @ColumnInfo(name = "created_at")
    private long createdAt;

    public FriendEntity() {
        this.createdAt = TimeFormatter.getCurrentLongTimeStamp();
    }

    @Ignore
    public FriendEntity (@NonNull String userId, @NonNull String friendId) {
        this.userId = userId;
        this.friendId = friendId;
        this.createdAt = TimeFormatter.getCurrentLongTimeStamp();
    }

    @Ignore
    private FriendEntity(@NonNull String userId, @NonNull String friendId, long createdAt) {
        this.userId = userId;
        this.friendId = friendId;
        this.createdAt = createdAt;
    }

    public FriendEntity getReverse() {
        return new FriendEntity(this.friendId, this.userId, this.createdAt);
    }

    @NonNull
    public String getUserId() {
        return userId;
    }

    public void setUserId(@NonNull String userId) {
        this.userId = Objects.requireNonNull(userId, "userId is marked non-null but is null");
    }

    @NonNull
    public String getFriendId() {
        return friendId;
    }

    public void setFriendId(@NonNull String friendId) {
        this.friendId = Objects.requireNonNull(friendId, "friendId is marked non-null but is null");
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
