package com.example.androidmessageapp.models;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class FriendModel {
    private String userId;
    private String friendId;
    private String createdAt;
}
