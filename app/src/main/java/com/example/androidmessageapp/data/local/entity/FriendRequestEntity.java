package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import com.example.androidmessageapp.common.TimeFormatter;

import java.util.UUID;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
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
}
