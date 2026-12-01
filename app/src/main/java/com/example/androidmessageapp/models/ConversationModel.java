package com.example.androidmessageapp.models;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ConversationModel {
    private String id;
    private String conversationName;
    private String type;
    private String lastMessage;

}
