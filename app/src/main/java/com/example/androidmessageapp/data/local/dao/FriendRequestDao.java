package com.example.androidmessageapp.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import com.example.androidmessageapp.data.local.entity.FriendRequestEntity;

import java.util.List;

@Dao
public interface FriendRequestDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public void insert(FriendRequestEntity friendRequestEntity);

    @Update
    public void update(FriendRequestEntity friendRequestEntity);

    @Query("SELECT * FROM friend_requests WHERE friend_requests.sender_id=:userId")
    public List<FriendRequestEntity> getRequestsSendBy(String userId);


    @Query("SELECT * FROM friend_requests WHERE friend_requests.receiver_id=:userId")
    public List<FriendRequestEntity> getRequestsSendTo(String userId);
}
