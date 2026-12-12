package com.example.androidmessageapp.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import com.example.androidmessageapp.data.local.entity.MessageEntity;

import java.util.List;

@Dao
public interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversation_id = :conversationId")
    public List<MessageEntity> getAllById(String conversationId);

    @Query("SELECT * FROM messages")
    public List<MessageEntity> getAll();

    @Insert
    public void insert(MessageEntity messageEntity);

    @Update
    public void update(MessageEntity messageEntity);

    @Query("SELECT messages.content FROM messages "+
            "WHERE messages.conversation_id=:conversationId "+
            "ORDER BY messages.sent_at DESC " +
            "LIMIT 1"
    )
    public String getLastMessageByConversationId(String conversationId);
}
