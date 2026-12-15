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

@Entity(
        tableName = "messages",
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
                        childColumns = "sender_id",
                        onDelete = ForeignKey.CASCADE
                )
        },
        indices = {
                @Index("sender_id"),
                @Index("conversation_id")
        }
)
public class MessageEntity {

    @PrimaryKey
    @NonNull
    private String id;
    @NonNull
    @ColumnInfo(name = "sender_id")
    private String senderId;
    @NonNull
    @ColumnInfo(name = "conversation_id")
    private String conversationId;
    @NonNull
    @ColumnInfo(name = "content")
    private String content;
    @ColumnInfo(name = "sent_at")
    private long sentAt;

    public MessageEntity() {}

    @Ignore
    public MessageEntity(@NonNull String senderId,
                         @NonNull String conversationId,
                         @NonNull String content,
                         long sentAt) {
        this.senderId = senderId;
        this.id = UUID.randomUUID().toString();
        this.content = content;
        this.sentAt = sentAt;
        this.conversationId = conversationId;
    }

    @Ignore
    public MessageEntity(@NonNull String senderId, @NonNull String conversationId, @NonNull String content) {
        this(
                senderId,
                conversationId,
                content,
                TimeFormatter.getCurrentLongTimeStamp()
        );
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
    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(@NonNull String conversationId) {
        this.conversationId = Objects.requireNonNull(conversationId, "conversationId is marked non-null but is null");
    }

    @NonNull
    public String getContent() {
        return content;
    }

    public void setContent(@NonNull String content) {
        this.content = Objects.requireNonNull(content, "content is marked non-null but is null");
    }

    public long getSentAt() {
        return sentAt;
    }

    public void setSentAt(long sentAt) {
        this.sentAt = sentAt;
    }
}
