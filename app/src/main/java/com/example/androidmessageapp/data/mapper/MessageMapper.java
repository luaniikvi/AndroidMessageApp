package com.example.androidmessageapp.data.mapper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.androidmessageapp.data.local.entity.MessageEntity;
import com.example.androidmessageapp.domain.model.Message;

import java.util.ArrayList;
import java.util.List;

/** Entity to domain conversion. Time formatting is a View concern and is not done here. */
public final class MessageMapper {

    private MessageMapper() {}

    @NonNull
    public static Message toDomain(@NonNull MessageEntity entity) {
        return new Message(entity.getId(), entity.getSenderId(), entity.getContent(),
                entity.getSentAt());
    }

    @NonNull
    public static List<Message> toDomainList(@Nullable List<MessageEntity> entities) {
        List<Message> messages = new ArrayList<>();
        if (entities == null) return messages;
        for (MessageEntity entity : entities) messages.add(toDomain(entity));
        return messages;
    }
}

