package com.example.androidmessageapp.data.repository;

import androidx.annotation.NonNull;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.data.local.dao.FriendDao;
import com.example.androidmessageapp.data.local.entity.FriendEntity;
import com.example.androidmessageapp.data.mapper.UserMapper;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.User;
import com.example.androidmessageapp.domain.repository.FriendRepositoryPort;

import java.util.List;
import java.util.concurrent.Executor;

/** Room-backed friendships: list one account's friends and create a two-way link. */
public final class FriendRepository implements FriendRepositoryPort {

    private final FriendDao friendDao;
    private final Executor io;

    public FriendRepository(@NonNull FriendDao friendDao, @NonNull Executor io) {
        this.friendDao = friendDao;
        this.io = io;
    }

    @Override
    public void friendsOf(String userId, Callback<List<User>> callback) {
        io.execute(() -> {
            try {
                callback.onResult(Result.success(
                        UserMapper.toDomainList(friendDao.getFriendListOf(userId))));
            } catch (RuntimeException failure) {
                callback.onResult(Result.failure(ErrorCode.STORAGE));
            }
        });
    }

    @Override
    public void link(String userId, String friendId, Callback<Void> callback) {
        io.execute(() -> {
            try {
                FriendEntity link = new FriendEntity(userId, friendId);
                friendDao.insertFriend(link);
                friendDao.insertFriend(link.getReverse());
                callback.onResult(Result.success(null));
            } catch (RuntimeException failure) {
                callback.onResult(Result.failure(ErrorCode.STORAGE));
            }
        });
    }
}

