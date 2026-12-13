package com.example.androidmessageapp.ui.conversations;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.UiState;
import com.example.androidmessageapp.domain.ConversationType;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Conversation;
import com.example.androidmessageapp.domain.repository.ConversationRepositoryPort;
import com.example.androidmessageapp.domain.usecase.GetConversations;

import org.junit.Rule;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** ViewModel behaviour: loading keeps rows, a failure keeps them only after a first success. */
public final class ConversationsViewModelTest {

    @Rule
    public final InstantTaskExecutorRule mainThread = new InstantTaskExecutorRule();

    @Test
    public void successfulLoadPublishesRows() {
        FakeConversations repository = new FakeConversations();
        repository.result = ok(Arrays.asList(row("a", "Alpha"), row("b", "Beta")));
        ConversationsViewModel viewModel = viewModel(repository);

        viewModel.start("user");

        UiState<List<Conversation>> state = viewModel.state().getValue();
        assertTrue(state.isSuccess());
        assertEquals(2, state.data().size());
        assertEquals("Alpha", state.data().get(0).title());
    }

    @Test
    public void failedFirstLoadPublishesErrorWithNoRows() {
        FakeConversations repository = new FakeConversations();
        repository.result = com.example.androidmessageapp.common.Result.failure(ErrorCode.STORAGE);
        ConversationsViewModel viewModel = viewModel(repository);

        viewModel.start("user");

        UiState<List<Conversation>> state = viewModel.state().getValue();
        assertTrue(state.isError());
        assertEquals(ErrorCode.STORAGE, state.error());
        assertTrue(state.data().isEmpty());
        // The screen gets the cause once, so rotation cannot replay the Toast.
        assertEquals(ErrorCode.STORAGE,
                viewModel.errors().getValue().contentIfNotHandled());
        assertEquals(null, viewModel.errors().getValue().contentIfNotHandled());
    }

    @Test
    public void failedRefreshKeepsTheRowsAlreadyOnScreen() {
        FakeConversations repository = new FakeConversations();
        repository.result = ok(Collections.singletonList(row("a", "Alpha")));
        ConversationsViewModel viewModel = viewModel(repository);
        viewModel.start("user");

        repository.result = com.example.androidmessageapp.common.Result.failure(ErrorCode.STORAGE);
        viewModel.refresh();

        UiState<List<Conversation>> state = viewModel.state().getValue();
        assertTrue(state.isError());
        assertEquals(1, state.data().size());
        assertEquals("Alpha", state.data().get(0).title());
    }

    @Test
    public void refreshBeforeStartIsIgnored() {
        FakeConversations repository = new FakeConversations();
        ConversationsViewModel viewModel = viewModel(repository);

        viewModel.refresh();

        assertEquals(0, repository.queries);
    }

    private static ConversationsViewModel viewModel(FakeConversations repository) {
        return new ConversationsViewModel(new GetConversations(repository), Runnable::run);
    }

    private static com.example.androidmessageapp.common.Result<List<Conversation>> ok(
            List<Conversation> rows) {
        return com.example.androidmessageapp.common.Result.success(rows);
    }

    private static Conversation row(String id, String title) {
        return new Conversation(id, title, ConversationType.DIRECT, "last " + id);
    }

    private static final class FakeConversations implements ConversationRepositoryPort {
        private int queries;
        private com.example.androidmessageapp.common.Result<List<Conversation>> result =
                com.example.androidmessageapp.common.Result.success(new ArrayList<Conversation>());

        @Override
        public void conversationsOf(String userId, Callback<List<Conversation>> callback) {
            queries++;
            callback.onResult(result);
        }

        @Override
        public void createDirect(String userId, String otherUserId,
                Callback<Conversation> callback) {
            callback.onResult(com.example.androidmessageapp.common.Result.success(
                    row("new", "New")));
        }
    }
}
