package com.example.androidmessageapp.data.local.dao;

import androidx.room.Dao;
import androidx.room.Query;
import androidx.room.Upsert;
import com.example.androidmessageapp.data.local.entity.CachedPersonEntity;
import com.example.androidmessageapp.data.local.entity.PeopleListEntity;
import java.util.List;

@Dao
public interface PeopleCacheDao {
    @Query("SELECT cacheKey FROM chat_cache WHERE serverId=:server AND userId=:user "
            + "AND cacheKey IN ('friends', 'requests:incoming', 'requests:outgoing')")
    List<String> legacyLists(String server, String user);

    @Query("SELECT * FROM people_lists WHERE serverId=:server AND userId=:user AND kind=:kind")
    PeopleListEntity list(String server, String user, String kind);

    @Query("SELECT * FROM people_cache WHERE serverId=:server AND userId=:user AND kind=:kind ORDER BY position")
    List<CachedPersonEntity> people(String server, String user, String kind);

    @Query("SELECT * FROM people_cache WHERE serverId=:server AND userId=:user AND peerId=:peer "
            + "ORDER BY kind LIMIT 1")
    CachedPersonEntity profile(String server, String user, String peer);

    @Query("SELECT * FROM people_cache WHERE serverId=:server AND userId=:user "
            + "AND peerId NOT IN (SELECT peerId FROM people_cache WHERE serverId=:server AND userId=:user AND kind='blocks') "
            + "AND instr(lower(username), lower(:username)) > 0 ORDER BY displayName, peerId")
    List<CachedPersonEntity> search(String server, String user, String username);

    @Query("SELECT COALESCE(MIN(position), 0) - 1 FROM people_cache "
            + "WHERE serverId=:server AND userId=:user AND kind=:kind")
    long beforeFirst(String server, String user, String kind);

    @Upsert void saveList(PeopleListEntity list);
    @Upsert void savePeople(List<CachedPersonEntity> people);

    @Query("DELETE FROM people_lists WHERE serverId=:server AND userId=:user AND kind=:kind")
    void removeList(String server, String user, String kind);

    @Query("DELETE FROM people_cache WHERE serverId=:server AND userId=:user AND kind=:kind AND peerId=:peer")
    void remove(String server, String user, String kind, String peer);

    @Query("UPDATE people_cache SET bio=NULL WHERE serverId=:server AND userId=:user AND peerId=:peer")
    void clearBio(String server, String user, String peer);

    @Query("UPDATE people_cache SET displayName=:name, username=:username, bio=:bio, avatarAttachmentId=:avatar "
            + "WHERE serverId=:server AND userId=:user AND peerId=:peer")
    void updateProfile(String server, String user, String peer, String name, String username, String bio, String avatar);

    @Query("DELETE FROM people_cache WHERE serverId=:server AND userId=:user AND peerId=:peer")
    void removeProfile(String server, String user, String peer);
}
