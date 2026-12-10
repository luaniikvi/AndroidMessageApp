package com.example.androidmessageapp.feature.n4.ui;

import androidx.annotation.NonNull;
import androidx.lifecycle.*;
import androidx.savedstate.SavedStateRegistryOwner;
import androidx.lifecycle.viewmodel.CreationExtras;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.feature.n4.N4Graph;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsViewModel;
import com.example.androidmessageapp.feature.groups.ui.*;
import com.example.androidmessageapp.feature.polls.ui.*;
import com.example.androidmessageapp.feature.calls.ui.*;

public final class N4ViewModelFactory implements ViewModelProvider.Factory {
    private final N4Graph graph;
    private final Route route;
    public N4ViewModelFactory(SavedStateRegistryOwner owner, N4Graph graph, Route route) { this.graph = graph; this.route = route; }
    @NonNull @Override public <T extends ViewModel> T create(@NonNull Class<T> type, @NonNull CreationExtras extras) {
        SavedStateHandle saved = SavedStateHandleSupport.createSavedStateHandle(extras);
        String sessionId = graph.session.observeSession().getValue().sessionId;
        if (!sessionId.equals(saved.get("n4SessionOwner"))) {
            // A restored Activity must never display drafts belonging to another session.
            for (String key : new java.util.HashSet<>(saved.keys())) saved.remove(key);
            saved.set("n4SessionOwner", sessionId);
        }
        ViewModel value;
        if (type == ConversationsViewModel.class) value = new ConversationsViewModel(graph.conversations, graph.events, graph.realtime, graph.navigator, graph.actorId);
        else if (type == PeopleViewModel.class) value = new PeopleViewModel(graph.people, saved, graph.actorId);
        else if (type == CreateGroupViewModel.class) value = new CreateGroupViewModel(graph.groups, saved);
        else if (type == GroupViewModel.class) value = new GroupViewModel(route.id, graph.actorId, graph.groups, graph.conversations, graph.events);
        else if (type == CreatePollViewModel.class) value = new CreatePollViewModel(route.id, graph.actorId, graph.polls, graph.conversations, graph.events, saved);
        else if (type == PollViewModel.class) value = new PollViewModel(route.id, graph.actorId, graph.polls, graph.conversations, graph.events);
        else if (type == CallStartViewModel.class) value = new CallStartViewModel(graph.calls, saved);
        else if (type == CallHistoryViewModel.class) value = new CallHistoryViewModel(route.id, graph.callRepository, graph.conversations, graph.events);
        else throw new IllegalArgumentException("Unknown N4 ViewModel");
        return type.cast(value);
    }
}
