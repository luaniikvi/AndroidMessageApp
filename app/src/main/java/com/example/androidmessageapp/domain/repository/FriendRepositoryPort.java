package com.example.androidmessageapp.domain.repository;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.domain.model.User;

import java.util.List;

public interface FriendRepositoryPort {

    void friendsOf(String userId, Callback<List<User>> callback);

    /** Creates the friendship in both directions so each side sees the other. */
    void link(String userId, String friendId, Callback<Void> callback);
}
