package com.example.androidmessageapp.data.repository;

import android.content.Context;


import com.example.androidmessageapp.data.AppDatabase;
import com.example.androidmessageapp.data.dao.FriendRequestDao;
import com.example.androidmessageapp.data.entities.FriendRequestEntity;
import com.example.androidmessageapp.data.mapper.FriendRequestMapper;
import com.example.androidmessageapp.models.FriendRequestModel;

import java.util.List;

public class FriendRequestRepository {
    private final FriendRequestDao friendRequestDao;

    public FriendRequestRepository(Context context){
        this.friendRequestDao = AppDatabase.getInstance(context).friendRequestDao();
    }

    public void insert(FriendRequestEntity friendRequestEntity){
        friendRequestDao.insert(friendRequestEntity);
    }

    public void update(FriendRequestEntity friendRequestEntity) {
        friendRequestDao.update(friendRequestEntity);
    }

    public List<FriendRequestModel> getRequestsSendBy(String userId){
        return FriendRequestMapper.toModelList(friendRequestDao.getRequestsSendBy(userId));
    }


    public List<FriendRequestModel> getRequestsSendTo(String userId){
        return FriendRequestMapper.toModelList(friendRequestDao.getRequestsSendTo(userId));
    }
}
