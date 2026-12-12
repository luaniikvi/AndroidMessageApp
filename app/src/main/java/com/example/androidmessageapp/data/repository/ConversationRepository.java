package com.example.androidmessageapp.data.repository;

import androidx.annotation.NonNull;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.data.local.dao.ConversationDao;
import com.example.androidmessageapp.data.local.dao.MessageDao;
import com.example.androidmessageapp.data.local.entity.ConversationEntity;
import com.example.androidmessageapp.data.local.entity.ConversationMemberEntity;
import com.example.androidmessageapp.data.mapper.ConversationMapper;
import com.example.androidmessageapp.domain.ConversationType;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Conversation;
import com.example.androidmessageapp.domain.repository.ConversationRepositoryPort;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Conversation storage plus its title/last-message projection. The projection used to be a loop in
 * the Activity; it now runs once, off the main thread, inside a transaction-free read pass.
 */
public final class ConversationRepository implements ConversationRepositoryPort {

    private final ConversationDao conversationDao;
    private final MessageDao messageDao;
    private final Executor io;

    public ConversationRepository(@NonNull ConversationDao conversationDao,
            @NonNull MessageDao messageDao, @NonNull Executor io) {
        this.conversationDao = conversationDao;
        this.messageDao = messageDao;
        this.io = io;
    }

    @Override
    public void conversationsOf(String userId, Callback<List<Conversation>> callback) {
        io.execute(() -> {
            try {
                callback.onResult(Result.success(project(userId)));
            } catch (RuntimeException failure) {
                callback.onResult(Result.failure(ErrorCode.STORAGE));
            }
        });
    }

    @Override
    public void createDirect(String userId, String otherUserId, Callback<Conversation> callback) {
        io.execute(() -> {
            try {
                ConversationEntity conversation = new ConversationEntity();
                conversation.setType(ConversationType.DIRECT.value());
                conversationDao.insertConversation(conversation);
                conversationDao.insertMember(new ConversationMemberEntity(conversation.getId(), userId));
                conversationDao.insertMember(new ConversationMemberEntity(conversation.getId(), otherUserId));
                String title = conversationDao.getOtherMemberName(conversation.getId(), userId);
                callback.onResult(Result.success(
                        ConversationMapper.toDomain(conversation, title, null)));
            } catch (RuntimeException failure) {
                callback.onResult(Result.failure(ErrorCode.STORAGE));
            }
        });
    }

    /** Resolves a display title and the last message preview for every row of one account. */
    @NonNull
    private List<Conversation> project(@NonNull String userId) {
        List<ConversationEntity> entities = conversationDao.getConversationsByUserId(userId);
        List<Conversation> conversations = new ArrayList<>();
        if (entities == null) return conversations;
        for (ConversationEntity entity : entities) {
            String title;
            if (ConversationType.fromValue(entity.getType()) == ConversationType.DIRECT) {
                String other = conversationDao.getOtherMemberName(entity.getId(), userId);
                title = other != null && !other.trim().isEmpty() ? other : entity.getConversationName();
            } else {
                title = entity.getConversationName();
            }
            String lastMessage = messageDao.getLastMessageByConversationId(entity.getId());
            conversations.add(ConversationMapper.toDomain(entity, title, lastMessage));
        }
        return conversations;
    }
}
