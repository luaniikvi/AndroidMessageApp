package com.example.androidmessageapp.data.mapper;

import com.example.androidmessageapp.common.TimeFormatter;
import com.example.androidmessageapp.data.entities.ConversationEntity;
import com.example.androidmessageapp.data.entities.FriendEntity;
import com.example.androidmessageapp.models.ConversationModel;
import com.example.androidmessageapp.models.FriendModel;

import java.util.ArrayList;
import java.util.List;

public class FriendMapper {
    private FriendMapper() {}

    public static FriendModel toModel(FriendEntity entity) {
        if (entity == null) return null;
        FriendModel model = new FriendModel();

        model.setUserId(entity.getUserId());
        model.setFriendId(entity.getFriendId());
        model.setCreatedAt(TimeFormatter.format(entity.getCreatedAt()));

        return model;
    }

    public static List<FriendModel> toModelList(List<FriendEntity> entities) {
        List<FriendModel> models = new ArrayList<>();
        if (entities != null) {
            for (FriendEntity entity : entities) {
                models.add(toModel(entity));
            }
        }
        return models;
    }
}
