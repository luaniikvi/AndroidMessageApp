package com.example.androidmessageapp.models;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor

public class FriendRequestModel {
    private String id;
    private String senderId;
    private String receiverId;
    private String status; //  ("PENDING", "ACCEPTED", "DECLINED")
    private String formatCreatedAt;

}
