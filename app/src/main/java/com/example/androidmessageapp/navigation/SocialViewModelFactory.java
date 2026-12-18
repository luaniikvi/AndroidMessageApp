package com.example.androidmessageapp.navigation;

import androidx.annotation.NonNull;
import androidx.lifecycle.*;
import androidx.savedstate.SavedStateRegistryOwner;
import androidx.lifecycle.viewmodel.CreationExtras;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.di.SocialGraph;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsViewModel;
import com.example.androidmessageapp.feature.conversations.groups.ui.*;
import com.example.androidmessageapp.feature.conversations.polls.ui.*;
import com.example.androidmessageapp.feature.calls.ui.*;

public final class SocialViewModelFactory implements ViewModelProvider.Factory {
    private final SocialGraph graph;
    private final Route route;
    public SocialViewModelFactory(SavedStateRegistryOwner owner, SocialGraph graph, Route route) { this.graph = graph; this.route = route; }
    @NonNull @Override public <T extends ViewModel> T create(@NonNull Class<T> type, @NonNull CreationExtras extras) {
        SavedStateHandle saved = SavedStateHandleSupport.createSavedStateHandle(extras);
        String sessionId = graph.session.observeSession().getValue().sessionId;
        if (!sessionId.equals(saved.get("socialSessionOwner"))) {
            // A restored Activity must never display drafts belonging to another session.
            for (String key : new java.util.HashSet<>(saved.keys())) saved.remove(key);
            saved.set("socialSessionOwner", sessionId);
        }
        ViewModel value;
        if (type == ConversationsViewModel.class) value = new ConversationsViewModel(graph.conversations, graph.events, graph.realtime, graph.navigator, graph.actorId);
        else if (type == PeopleViewModel.class) value = new PeopleViewModel(graph.people, saved, graph.actorId);
        else if (type == CreateGroupViewModel.class) value = new CreateGroupViewModel(graph.groups, saved);
        else if (type == GroupViewModel.class) value = new GroupViewModel(route.id, graph.actorId, graph.groups, graph.conversations, graph.events);
        else if (type == CreatePollViewModel.class) value = new CreatePollViewModel(route.id, graph.actorId, graph.polls, graph.conversations, graph.events, saved);
        else if (type == PollViewModel.class) value = new PollViewModel(route.id, graph.actorId, graph.polls, graph.conversations, graph.events);
        else if (type == CallStartViewModel.class) value = new CallStartViewModel(graph.calls, saved);
        else if (type == CallHistoryViewModel.class) value = new CallHistoryViewModel(route.id, graph.callRepository, graph.conversations, graph.events, graph.callHistoryCache);
        else throw new IllegalArgumentException("Unknown Social ViewModel");
        return type.cast(value);
    }
}
