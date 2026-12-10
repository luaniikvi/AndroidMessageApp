package com.example.androidmessageapp.feature.n4.data;

import com.example.androidmessageapp.foundation.contracts.Callback;
import com.example.androidmessageapp.foundation.contracts.Subscription;
import com.example.androidmessageapp.feature.n4.model.Conversation;

/** Read port shared with calls; the app shell supplies the conversation implementation. */
public interface ConversationLookup {
    Subscription get(String conversationId, Callback<Conversation> callback);
}
