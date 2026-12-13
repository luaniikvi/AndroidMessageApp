package com.example.androidmessageapp.data.mapper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.androidmessageapp.data.local.entity.UserEntity;
import com.example.androidmessageapp.domain.model.User;

import java.util.ArrayList;
import java.util.List;

/** Entity to domain conversion for the local user directory. */
public final class UserMapper {

    private UserMapper() {}

    @NonNull
    public static User toDomain(@NonNull UserEntity entity) {
        return new User(entity.getId(), entity.getEmail(), entity.getName());
    }

    @NonNull
    public static List<User> toDomainList(@Nullable List<UserEntity> entities) {
        List<User> users = new ArrayList<>();
        if (entities == null) return users;
        for (UserEntity entity : entities) users.add(toDomain(entity));
        return users;
    }
}

