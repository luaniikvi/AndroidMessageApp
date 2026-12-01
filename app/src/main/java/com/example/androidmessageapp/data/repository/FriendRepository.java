package com.example.androidmessageapp.data.repository;

import android.content.Context;

import com.example.androidmessageapp.data.AppDatabase;
import com.example.androidmessageapp.data.dao.FriendDao;
import com.example.androidmessageapp.data.entities.FriendEntity;
import com.example.androidmessageapp.data.mapper.UserMapper;
import com.example.androidmessageapp.models.UserModel;

import java.util.List;

public class FriendRepository {
    private final FriendDao friendDao;

    public FriendRepository(Context context) {
        this.friendDao = AppDatabase.getInstance(context).friendDao();
    }

    public void insertFriend(FriendEntity friendEntity){
        friendDao.insertFriend(friendEntity);
    }

    public List<UserModel> getFriendListOf(String userId){
        return UserMapper.toModel(friendDao.getFriendListOf(userId));
    }
}
