package com.example.androidmessageapp.feature.calls;

import android.content.Context;
import android.content.Intent;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.savedstate.SavedStateRegistryOwner;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.calls.core.CallController;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.platform.CallNotifications;
import com.example.androidmessageapp.feature.social.data.ConversationLookup;
import com.example.androidmessageapp.feature.social.data.SocialEvents;

/** Calls depends on injected ports, never the conversation feature or app-shell classes. */
public interface CallsHost {
    String actorId();
    boolean demo();
    SessionProvider session();
    Navigator navigator();
    AttachmentGateway attachments();
    CallRepository callRepository();
    CallController calls();
    CallNotifications notifications();
    ConversationLookup conversations();
    SocialEvents events();
    LiveData<Boolean> valid();
    boolean isClosed();
    void hostVisible(boolean visible);
    ViewModelProvider.Factory factory(SavedStateRegistryOwner owner, Route route);
    Intent routeIntent(Context context, Route route);
}
