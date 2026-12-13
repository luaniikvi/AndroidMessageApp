package com.example.androidmessageapp.feature.conversations;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.savedstate.SavedStateRegistryOwner;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.feature.conversations.groups.data.GroupRepository;
import com.example.androidmessageapp.feature.conversations.groups.data.PeopleSource;
import com.example.androidmessageapp.feature.conversations.polls.data.PollRepository;
import com.example.androidmessageapp.data.social.SocialEvents;

/** Feature-facing dependencies. The app shell owns the implementation and composition. */
public interface ConversationsHost {
    String actorId();
    boolean demo();
    SessionProvider session();
    Navigator navigator();
    AttachmentGateway attachments();
    PeopleSource people();
    RealtimeClient realtime();
    ConversationRepository conversations();
    GroupRepository groups();
    PollRepository polls();
    SocialEvents events();
    LiveData<Boolean> valid();
    boolean isClosed();
    void hostVisible(boolean visible);
    ViewModelProvider.Factory factory(SavedStateRegistryOwner owner, Route route);
    void deliverPicker(String requestId, String conversationIdOrNull);
}
