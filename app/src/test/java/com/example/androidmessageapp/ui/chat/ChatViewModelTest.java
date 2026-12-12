package com.example.androidmessageapp.ui.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Event;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.common.UiState;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Message;
import com.example.androidmessageapp.domain.repository.MessageRepositoryPort;
import com.example.androidmessageapp.domain.usecase.GetMessages;
import com.example.androidmessageapp.domain.usecase.SendMessage;

import org.junit.Rule;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Chat state machine: load, successful send, rejected send, and stale-result protection. */
public final class ChatViewModelTest {

    @Rule
    public final InstantTaskExecutorRule mainThread = new InstantTaskExecutorRule();

    @Test
    public void startLoadsHistory() {
        FakeMessages messages = new FakeMessages();
        messages.rows.add(new Message("m1", "me", "hello", 1L));
        ChatViewModel viewModel = viewModel(messages);

        viewModel.start("me", "conversation");

        UiState<List<Message>> state = viewModel.state().getValue();
        assertTrue(state.isSuccess());
        assertEquals(1, state.data().size());
        assertEquals("hello", state.data().get(0).content());
    }

    @Test
    public void successfulSendSignalsTheComposerAndReloads() {
        FakeMessages messages = new FakeMessages();
        ChatViewModel viewModel = viewModel(messages);
        viewModel.start("me", "conversation");

        viewModel.send("draft text");

        Event<Integer> sent = viewModel.sent().getValue();
        assertEquals(Integer.valueOf(0), sent.contentIfNotHandled());
        assertTrue(messages.sent.contains("draft text"));
    }

    @Test
    public void rejectedSendKeepsTheDraftAndReportsTheError() {
        FakeMessages messages = new FakeMessages();
        ChatViewModel viewModel = viewModel(messages);
        viewModel.start("me", "conversation");

        viewModel.send("   ");

        // The use case rejected the input, so storage never saw it and no success event fired.
        assertTrue(messages.sent.isEmpty());
        assertNull(viewModel.sent().getValue());
        ErrorCode error = viewModel.errors().getValue().contentIfNotHandled();
        assertEquals(ErrorCode.INVALID_INPUT, error);
    }

    @Test
    public void sendBeforeStartIsIgnored() {
        FakeMessages messages = new FakeMessages();
        ChatViewModel viewModel = viewModel(messages);

        viewModel.send("text");

        assertTrue(messages.sent.isEmpty());
    }

    @Test
    public void restartDiscardsALateResultFromThePreviousConversation() {
        FakeMessages messages = new FakeMessages();
        ChatViewModel viewModel = viewModel(messages);

        // First conversation's query is held open, simulating a slow read.
        messages.deferHistory = true;
        viewModel.start("me", "first");

        // Switching conversation bumps the generation and loads the new (empty) history.
        messages.deferHistory = false;
        viewModel.start("me", "second");

        // The held-open first query now completes late and must be ignored.
        messages.completeDeferred(Collections.singletonList(
                new Message("stale", "me", "from first", 1L)));

        UiState<List<Message>> state = viewModel.state().getValue();
        assertTrue("Late result from the previous conversation leaked into the screen",
                state.data() == null || state.data().isEmpty());
    }

    private static ChatViewModel viewModel(FakeMessages messages) {
        return new ChatViewModel(new GetMessages(messages), new SendMessage(messages),
                Runnable::run);
    }

    private static final class FakeMessages implements MessageRepositoryPort {
        private final List<Message> rows = new ArrayList<>();
        private final List<String> sent = new ArrayList<>();
        private Callback<List<Message>> deferred;
        private boolean deferHistory;

        @Override
        public void messagesOf(String conversationId, Callback<List<Message>> callback) {
            if (deferHistory) {
                deferred = callback;
                return;
            }
            callback.onResult(Result.success(new ArrayList<>(rows)));
        }

        @Override
        public void send(String senderId, String conversationId, String content,
                Callback<Message> callback) {
            sent.add(content);
            Message message = new Message("id-" + sent.size(), senderId, content, sent.size());
            rows.add(message);
            callback.onResult(Result.success(message));
        }

        void completeDeferred(List<Message> late) {
            if (deferred != null) deferred.onResult(Result.success(late));
        }
    }
}
