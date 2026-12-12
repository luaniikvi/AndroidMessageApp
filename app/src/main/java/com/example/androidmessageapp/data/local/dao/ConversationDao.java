package com.example.androidmessageapp.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.androidmessageapp.data.local.entity.ConversationEntity;
import com.example.androidmessageapp.data.local.entity.ConversationMemberEntity;
import com.example.androidmessageapp.data.local.entity.MessageEntity;

import java.util.List;

@Dao
public interface ConversationDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public void insertConversation(ConversationEntity conversationEntity);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public void insertMember(ConversationMemberEntity conversationMember);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public void insertMembers(List<ConversationMemberEntity> members);

    @Query("SELECT c.* FROM conversations c " +
            "INNER JOIN conversation_members cm ON c.id = cm.conversation_id " +
            "WHERE cm.user_id = :userId")
    public List<ConversationEntity> getConversationsByUserId(String userId);

    @Query("SELECT conversations.* FROM conversations " +
            "INNER JOIN conversation_members ON conversations.id=conversation_members.conversation_id " +
            "INNER JOIN users ON conversation_members.user_id=users.id "+
            "WHERE users.email=:email")
    public List<ConversationEntity> getConversationsByEmail(String email);

    @Query("SELECT u.name FROM users u " +
            "INNER JOIN conversation_members cm ON u.id = cm.user_id " +
            "WHERE cm.conversation_id = :conversationId AND cm.user_id != :currentUserId " +
            "LIMIT 1")
    String getOtherMemberName(String conversationId, String currentUserId);
}
