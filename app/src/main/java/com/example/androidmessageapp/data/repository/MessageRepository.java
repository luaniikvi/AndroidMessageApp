package com.example.androidmessageapp.data.repository;

import androidx.annotation.NonNull;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.data.local.dao.MessageDao;
import com.example.androidmessageapp.data.local.entity.MessageEntity;
import com.example.androidmessageapp.data.mapper.MessageMapper;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Message;
import com.example.androidmessageapp.domain.repository.MessageRepositoryPort;

import java.util.List;
import java.util.concurrent.Executor;

/** Room-backed message store used by the chat screen. */
public final class MessageRepository implements MessageRepositoryPort {

    private final MessageDao messageDao;
    private final Executor io;

    public MessageRepository(@NonNull MessageDao messageDao, @NonNull Executor io) {
        this.messageDao = messageDao;
        this.io = io;
    }

    @Override
    public void messagesOf(String conversationId, Callback<List<Message>> callback) {
        io.execute(() -> {
            try {
                List<MessageEntity> entities = messageDao.getAllById(conversationId);
                callback.onResult(Result.success(MessageMapper.toDomainList(entities)));
            } catch (RuntimeException failure) {
                callback.onResult(Result.failure(ErrorCode.STORAGE));
            }
        });
    }

    @Override
    public void send(String senderId, String conversationId, String content,
            Callback<Message> callback) {
        io.execute(() -> {
            try {
                MessageEntity entity = new MessageEntity(senderId, conversationId, content);
                messageDao.insert(entity);
                callback.onResult(Result.success(MessageMapper.toDomain(entity)));
            } catch (RuntimeException failure) {
                callback.onResult(Result.failure(ErrorCode.STORAGE));
            }
        });
    }
}
