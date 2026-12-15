package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.example.androidmessageapp.common.TimeFormatter;

import java.util.Objects;
import java.util.UUID;

@Entity (
        tableName = "friend_requests",
        foreignKeys = {
                @ForeignKey(
                        entity = UserEntity.class,
                        parentColumns = "id",
                        childColumns = "sender_id",
                        onDelete = ForeignKey.CASCADE
                ),
                @ForeignKey(
                        entity = UserEntity.class,
                        parentColumns = "id",
                        childColumns = "receiver_id",
                        onDelete = ForeignKey.CASCADE
                )
        },
        indices = {
                @Index("sender_id"),
                @Index("receiver_id")
        }
)
public class FriendRequestEntity {
    @PrimaryKey
    @NonNull
    private String id;

    @NonNull
    @ColumnInfo (name = "sender_id")
    private String senderId;

    @NonNull
    @ColumnInfo (name = "receiver_id")
    private String receiverId;

    private String status; //  ("PENDING", "ACCEPTED", "DECLINED")

    @ColumnInfo (name = "created_at")
    private long createdAt;

    public FriendRequestEntity() {
        this.createdAt = TimeFormatter.getCurrentLongTimeStamp();
    }

    @Ignore
    public FriendRequestEntity(
            @NonNull String senderId,
            @NonNull String receiverId,
            String status)
    {
        this.id = UUID.randomUUID().toString();
        this.senderId = senderId;
        this.receiverId = receiverId;
        this.status = status;
        this.createdAt = TimeFormatter.getCurrentLongTimeStamp();
    }

    @NonNull
    public String getId() {
        return id;
    }

    public void setId(@NonNull String id) {
        this.id = Objects.requireNonNull(id, "id is marked non-null but is null");
    }

    @NonNull
    public String getSenderId() {
        return senderId;
    }

    public void setSenderId(@NonNull String senderId) {
        this.senderId = Objects.requireNonNull(senderId, "senderId is marked non-null but is null");
    }

    @NonNull
    public String getReceiverId() {
        return receiverId;
    }

    public void setReceiverId(@NonNull String receiverId) {
        this.receiverId = Objects.requireNonNull(receiverId, "receiverId is marked non-null but is null");
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }
}
