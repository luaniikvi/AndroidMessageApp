package com.example.androidmessageapp.data.mapper;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.androidmessageapp.data.local.entity.ConversationEntity;
import com.example.androidmessageapp.domain.ConversationType;
import com.example.androidmessageapp.domain.model.Conversation;

import java.util.ArrayList;
import java.util.List;

/** Entity to domain conversion only; title/last-message resolution stays in the repository. */
public final class ConversationMapper {

    private ConversationMapper() {}

    @NonNull
    public static Conversation toDomain(@NonNull ConversationEntity entity, @Nullable String title,
            @Nullable String lastMessage) {
        String resolvedTitle = TextUtils.isEmpty(title) ? "" : title;
        return new Conversation(entity.getId(), resolvedTitle,
                ConversationType.fromValue(entity.getType()),
                lastMessage == null ? "" : lastMessage);
    }

    @NonNull
    public static List<Conversation> toDomainList(@Nullable List<ConversationEntity> entities) {
        List<Conversation> conversations = new ArrayList<>();
        if (entities == null) return conversations;
        for (ConversationEntity entity : entities) {
            conversations.add(toDomain(entity, entity.getConversationName(), null));
        }
        return conversations;
    }
}

