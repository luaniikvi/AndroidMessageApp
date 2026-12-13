package com.example.androidmessageapp.di;

import android.content.Context;

import androidx.annotation.NonNull;

import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.data.repository.ConversationRepository;
import com.example.androidmessageapp.data.repository.FriendRepository;
import com.example.androidmessageapp.data.repository.MessageRepository;
import com.example.androidmessageapp.data.repository.UserRepository;
import com.example.androidmessageapp.domain.repository.ConversationRepositoryPort;
import com.example.androidmessageapp.domain.repository.FriendRepositoryPort;
import com.example.androidmessageapp.domain.repository.MessageRepositoryPort;
import com.example.androidmessageapp.domain.repository.UserRepositoryPort;
import com.example.androidmessageapp.domain.usecase.AddFriend;
import com.example.androidmessageapp.domain.usecase.GetConversations;
import com.example.androidmessageapp.domain.usecase.GetMessages;
import com.example.androidmessageapp.domain.usecase.SendMessage;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single composition root for the local data stack. Views get their ViewModel from here instead of
 * constructing repositories with a {@link Context}; the graph is built once per process and every
 * SQL call is dispatched to {@link #io()}.
 */
public final class AppContainer {

    private final ExecutorService io;
    private final UserRepositoryPort users;
    private final ConversationRepositoryPort conversations;
    private final MessageRepositoryPort messages;
    private final FriendRepositoryPort friends;
    private final GetConversations getConversations;
    private final GetMessages getMessages;
    private final SendMessage sendMessage;
    private final AddFriend addFriend;

    private AppContainer(@NonNull Context applicationContext) {
        AppDatabase database = AppDatabase.getInstance(applicationContext);
        io = Executors.newFixedThreadPool(2);
        users = new UserRepository(database.userDao(), io);
        conversations = new ConversationRepository(database.conversationDao(),
                database.messageDao(), io);
        messages = new MessageRepository(database.messageDao(), io);
        friends = new FriendRepository(database.friendDao(), io);
        getConversations = new GetConversations(conversations);
        getMessages = new GetMessages(messages);
        sendMessage = new SendMessage(messages);
        addFriend = new AddFriend(users, friends, conversations);
    }

    @NonNull
    public static AppContainer create(@NonNull Context context) {
        return new AppContainer(context.getApplicationContext());
    }

    @NonNull
    public Executor io() {
        return io;
    }

    @NonNull
    public GetConversations getConversations() {
        return getConversations;
    }

    @NonNull
    public GetMessages getMessages() {
        return getMessages;
    }

    @NonNull
    public SendMessage sendMessage() {
        return sendMessage;
    }

    @NonNull
    public AddFriend addFriend() {
        return addFriend;
    }

    /** Closes the worker pool; called when the owning Application process ends. */
    public void close() {
        io.shutdownNow();
    }
}
