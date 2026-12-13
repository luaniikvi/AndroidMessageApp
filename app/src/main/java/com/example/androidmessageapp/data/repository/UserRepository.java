package com.example.androidmessageapp.data.repository;

import androidx.annotation.NonNull;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.data.local.dao.UserDao;
import com.example.androidmessageapp.data.local.entity.UserEntity;
import com.example.androidmessageapp.data.mapper.UserMapper;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.User;
import com.example.androidmessageapp.domain.repository.UserRepositoryPort;

import java.util.concurrent.Executor;

/** Room-backed user directory. Every query runs on the injected executor. */
public final class UserRepository implements UserRepositoryPort {

    private final UserDao userDao;
    private final Executor io;

    public UserRepository(@NonNull UserDao userDao, @NonNull Executor io) {
        this.userDao = userDao;
        this.io = io;
    }

    @Override
    public void findByEmail(String email, Callback<User> callback) {
        io.execute(() -> {
            try {
                UserEntity entity = userDao.getByEmail(email);
                callback.onResult(entity == null
                        ? Result.failure(ErrorCode.NOT_FOUND)
                        : Result.success(UserMapper.toDomain(entity)));
            } catch (RuntimeException failure) {
                callback.onResult(Result.failure(ErrorCode.STORAGE));
            }
        });
    }

    @Override
    public void findById(String userId, Callback<User> callback) {
        io.execute(() -> {
            try {
                UserEntity entity = userDao.getById(userId);
                callback.onResult(entity == null
                        ? Result.failure(ErrorCode.NOT_FOUND)
                        : Result.success(UserMapper.toDomain(entity)));
            } catch (RuntimeException failure) {
                callback.onResult(Result.failure(ErrorCode.STORAGE));
            }
        });
    }
}
