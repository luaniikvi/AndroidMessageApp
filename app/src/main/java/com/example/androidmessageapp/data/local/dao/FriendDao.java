package com.example.androidmessageapp.data.local.dao;


import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.androidmessageapp.data.local.entity.FriendEntity;
import com.example.androidmessageapp.data.local.entity.UserEntity;

import java.util.List;

@Dao
public interface FriendDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    public void insertFriend(FriendEntity friendEntity);

    @Query("SELECT users.* FROM friends INNER JOIN users ON friends.friend_id=users.id WHERE friends.user_id=:userId")
    public List<UserEntity> getFriendListOf(String userId);
}
