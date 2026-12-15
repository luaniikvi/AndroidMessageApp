package com.example.androidmessageapp.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import com.example.androidmessageapp.domain.ConversationType;

import java.util.Objects;
import java.util.UUID;

@Entity (
        tableName = "conversations"
)
public class ConversationEntity {

    private static final String TYPE_DIRECT = ConversationType.DIRECT.value();
    private static final String TYPE_GROUP = ConversationType.GROUP.value();

    @PrimaryKey
    @NonNull
    private String id;

    @ColumnInfo(name = "conversation_name")
    private String conversationName;

    @NonNull
    @ColumnInfo(name = "type")
    private String type;

    public ConversationEntity(){
        this.id = UUID.randomUUID().toString();
        this.conversationName = "";
        this.type = TYPE_DIRECT;
    }

    @Ignore
    public ConversationEntity(String conversationName) {
        this.id = UUID.randomUUID().toString();
        this.conversationName = conversationName;
        this.type = TYPE_DIRECT;
    }

    @Ignore
    public ConversationEntity(String conversationName,@NonNull String type) {
        this.id = UUID.randomUUID().toString();
        this.conversationName = conversationName;
        this.type = type;
    }

    @Ignore
    public ConversationEntity(String conversationName,ConversationType type) {
        this.id = UUID.randomUUID().toString();
        this.conversationName = conversationName;
        this.type = type  == null ? TYPE_DIRECT : type.value();
    }

    @NonNull
    public String getId() {
        return id;
    }

    public void setId(@NonNull String id) {
        this.id = Objects.requireNonNull(id, "id is marked non-null but is null");
    }

    public String getConversationName() {
        return conversationName;
    }

    public void setConversationName(String conversationName) {
        this.conversationName = conversationName;
    }

    @NonNull
    public String getType() {
        return type;
    }

    public void setType(@NonNull String type) {
        this.type = Objects.requireNonNull(type, "type is marked non-null but is null");
    }
}
