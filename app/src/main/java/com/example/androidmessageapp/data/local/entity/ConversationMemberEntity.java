package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;

import java.util.Objects;

@Entity (
        tableName = "conversation_members",
        primaryKeys = {"conversation_id", "user_id"},
        foreignKeys = {
                @ForeignKey(
                        entity = ConversationEntity.class,
                        parentColumns = "id",
                        childColumns = "conversation_id",
                        onDelete = ForeignKey.CASCADE
                ),
                @ForeignKey(
                        entity = UserEntity.class,
                        parentColumns = "id",
                        childColumns = "user_id",
                        onDelete = ForeignKey.CASCADE
                )
        },
        indices = {
                @Index("conversation_id"),
                @Index("user_id")
        }
)
public class ConversationMemberEntity {
    @NonNull
    @ColumnInfo(name = "conversation_id")
    private String conversationId;

    @NonNull
    @ColumnInfo(name = "user_id")
    private String userId;

    public ConversationMemberEntity() {}

    @Ignore
    public ConversationMemberEntity(@NonNull String conversationId, @NonNull String userId) {
        this.conversationId = conversationId;
        this.userId = userId;
    }

    @NonNull
    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(@NonNull String conversationId) {
        this.conversationId = Objects.requireNonNull(conversationId, "conversationId is marked non-null but is null");
    }

    @NonNull
    public String getUserId() {
        return userId;
    }

    public void setUserId(@NonNull String userId) {
        this.userId = Objects.requireNonNull(userId, "userId is marked non-null but is null");
    }
}
