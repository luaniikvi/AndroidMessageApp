package com.example.androidmessageapp.data.mapper;

import com.example.androidmessageapp.common.TimeFormatter;
import com.example.androidmessageapp.data.entities.FriendEntity;
import com.example.androidmessageapp.data.entities.FriendRequestEntity;
import com.example.androidmessageapp.models.FriendModel;
import com.example.androidmessageapp.models.FriendRequestModel;

import java.util.ArrayList;
import java.util.List;

public class FriendRequestMapper {
    private FriendRequestMapper() {}

    public static FriendRequestModel toModel(FriendRequestEntity entity){
        if(entity == null) return null;
        FriendRequestModel model = new FriendRequestModel();

        model.setId(entity.getId());
        model.setReceiverId(entity.getReceiverId());
        model.setSenderId(entity.getSenderId());
        model.setStatus(entity.getStatus());
        model.setFormatCreatedAt(TimeFormatter.format(entity.getCreatedAt()));

        return model;
    }

    public static List<FriendRequestModel> toModelList(List<FriendRequestEntity> entities){
        List<FriendRequestModel> models = new ArrayList<>();
        if (entities != null) {
            for (FriendRequestEntity entity : entities) {
                models.add(toModel(entity));
            }
        }
        return models;
    }
}
