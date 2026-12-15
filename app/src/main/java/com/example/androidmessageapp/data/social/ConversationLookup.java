package com.example.androidmessageapp.data.social;

import com.example.androidmessageapp.core.contracts.Callback;
import com.example.androidmessageapp.core.contracts.Subscription;
import com.example.androidmessageapp.data.social.model.Conversation;

/** Read port shared with calls; the app shell supplies the conversation implementation. */
public interface ConversationLookup {
    Subscription get(String conversationId, Callback<Conversation> callback);
}
