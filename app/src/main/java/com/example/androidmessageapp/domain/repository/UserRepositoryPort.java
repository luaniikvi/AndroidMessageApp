package com.example.androidmessageapp.domain.repository;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.domain.model.User;

/** Local user directory; implementations must never run SQL on the caller's thread. */
public interface UserRepositoryPort {

    void findByEmail(String email, Callback<User> callback);

    void findById(String userId, Callback<User> callback);
}
