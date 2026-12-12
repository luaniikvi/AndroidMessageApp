package com.example.androidmessageapp.ui.conversations;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.androidmessageapp.R;
import com.example.androidmessageapp.ui.chat.ChatActivity;
import com.example.androidmessageapp.ui.common.BaseActivity;
import com.example.androidmessageapp.ui.common.ViewModelFactory;
import com.example.androidmessageapp.ui.addfriend.AddFriendActivity;
import com.example.androidmessageapp.common.UiState;
import com.example.androidmessageapp.databinding.ActivityMainBinding;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Conversation;

import java.util.Collections;
import java.util.List;

/**
 * Conversation list screen. It only does three things: bind views, forward user intents to
 * {@link ConversationsViewModel}, and navigate. All data access and rules live below it.
 */
public final class ConversationsActivity extends BaseActivity {

    private static final String EXTRA_USER_ID = "userId";

    private ActivityMainBinding binding;
    private ConversationsViewModel viewModel;
    private ConversationAdapter adapter;

    /** Entry point used by the sibling screens that already know the acting account. */
    @NonNull
    public static Intent intent(@NonNull Context context, @NonNull String userId) {
        return new Intent(context, ConversationsActivity.class)
                .putExtra(EXTRA_USER_ID, userId);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        viewModel = new ViewModelProvider(this, new ViewModelFactory<>(() ->
                new ConversationsViewModel(container().getConversations(), this::runOnUiThread)))
                .get(ConversationsViewModel.class);

        adapter = new ConversationAdapter(this::openChat);
        binding.rvConversation.setLayoutManager(new LinearLayoutManager(this));
        binding.rvConversation.setAdapter(adapter);

        binding.btnAddfriend.setOnClickListener(view ->
                startActivity(AddFriendActivity.intent(this, currentUserId())));
        binding.btnAddfriend.setEnabled(currentUserId() != null);

        viewModel.state().observe(this, this::render);
        viewModel.errors().observe(this, event -> {
            ErrorCode error = event.contentIfNotHandled();
            if (error != null) Toast.makeText(this, message(error), Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        String userId = currentUserId();
        if (userId == null) {
            Toast.makeText(this, R.string.error_missing_user, Toast.LENGTH_SHORT).show();
            return;
        }
        viewModel.start(userId);
    }

    private void render(@NonNull UiState<List<Conversation>> state) {
        List<Conversation> rows = state.data();
        adapter.submitList(rows == null ? Collections.<Conversation>emptyList() : rows);
        binding.rvConversation.setVisibility(
                rows == null || rows.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void openChat(@NonNull Conversation conversation) {
        String userId = currentUserId();
        if (userId == null) return;
        startActivity(ChatActivity.intent(this, userId, conversation.id()));
    }

    @Nullable
    private String currentUserId() {
        String userId = getIntent().getStringExtra(EXTRA_USER_ID);
        return userId == null || userId.trim().isEmpty() ? null : userId;
    }

    /** Failure codes are a domain concept; the strings that name them belong to resources. */
    private int message(@NonNull ErrorCode error) {
        switch (error) {
            case NOT_FOUND: return R.string.error_not_found;
            case INVALID_INPUT: return R.string.error_invalid_input;
            case STORAGE: return R.string.error_storage;
            case SELF_ACTION: return R.string.error_self_action;
            case ALREADY_EXISTS: return R.string.error_already_exists;
            default: return R.string.error_unknown;
        }
    }
}
