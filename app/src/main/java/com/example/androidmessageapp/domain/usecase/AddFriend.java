package com.example.androidmessageapp.domain.usecase;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.User;
import com.example.androidmessageapp.domain.repository.ConversationRepositoryPort;
import com.example.androidmessageapp.domain.repository.FriendRepositoryPort;
import com.example.androidmessageapp.domain.repository.UserRepositoryPort;

import java.util.List;

/**
 * Creates a direct friendship plus its conversation. Every guard that used to live inside
 * {@code AddFriendActivity}'s click listener is a rule here, so it is testable without a View.
 */
public final class AddFriend {

    private final UserRepositoryPort users;
    private final FriendRepositoryPort friends;
    private final ConversationRepositoryPort conversations;

    public AddFriend(UserRepositoryPort users, FriendRepositoryPort friends,
            ConversationRepositoryPort conversations) {
        this.users = users;
        this.friends = friends;
        this.conversations = conversations;
    }

    public void execute(String currentUserId, String email, Callback<User> callback) {
        if (GetMessages.isBlank(currentUserId)) {
            callback.onResult(Result.failure(ErrorCode.INVALID_INPUT));
            return;
        }
        String target = email == null ? "" : email.trim();
        if (target.isEmpty()) {
            callback.onResult(Result.failure(ErrorCode.INVALID_INPUT));
            return;
        }
        users.findByEmail(target, found -> {
            if (!found.isSuccess()) {
                callback.onResult(Result.failure(ErrorCode.NOT_FOUND));
                return;
            }
            User candidate = found.value();
            if (candidate == null) {
                callback.onResult(Result.failure(ErrorCode.NOT_FOUND));
                return;
            }
            if (currentUserId.equals(candidate.getId())) {
                callback.onResult(Result.failure(ErrorCode.SELF_ACTION));
                return;
            }
            friends.friendsOf(currentUserId, existing -> {
                if (existing.isSuccess() && contains(existing.value(), candidate.getId())) {
                    callback.onResult(Result.failure(ErrorCode.ALREADY_EXISTS));
                    return;
                }
                // Friendship is written first: a conversation without the friend link would be
                // invisible to both accounts. A failure here must not create the conversation.
                friends.link(currentUserId, candidate.getId(), linked -> {
                    if (!linked.isSuccess()) {
                        callback.onResult(Result.failure(linked.error()));
                        return;
                    }
                    conversations.createDirect(currentUserId, candidate.getId(), created ->
                            callback.onResult(created.isSuccess()
                                    ? Result.success(candidate)
                                    : Result.failure(created.error())));
                });
            });
        });
    }

    private static boolean contains(List<User> friends, String userId) {
        if (friends == null || userId == null) return false;
        for (User friend : friends) {
            if (userId.equals(friend.getId())) return true;
        }
        return false;
    }
}
