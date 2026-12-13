package com.example.androidmessageapp.feature.social.data;

import com.example.androidmessageapp.foundation.contracts.Callback;
import com.example.androidmessageapp.foundation.contracts.Subscription;
import com.example.androidmessageapp.feature.social.model.Conversation;

/** Read port shared with calls; the app shell supplies the conversation implementation. */
public interface ConversationLookup {
    Subscription get(String conversationId, Callback<Conversation> callback);
}
