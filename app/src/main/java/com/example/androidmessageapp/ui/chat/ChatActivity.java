package com.example.androidmessageapp.ui.chat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.androidmessageapp.R;
import com.example.androidmessageapp.common.UiState;
import com.example.androidmessageapp.databinding.MessageActivityBinding;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Message;
import com.example.androidmessageapp.ui.common.BaseActivity;
import com.example.androidmessageapp.ui.common.ViewModelFactory;

import java.util.Collections;
import java.util.List;

/** Chat screen: binds the list and composer, forwards text to the ViewModel, renders state. */
public final class ChatActivity extends BaseActivity {

    private static final String EXTRA_USER_ID = "userId";
    private static final String EXTRA_CONVERSATION_ID = "conversationId";

    private MessageActivityBinding binding;
    private ChatViewModel viewModel;
    private MessageAdapter adapter;
    private String userId;
    private String conversationId;

    @NonNull
    public static Intent intent(@NonNull Context context, @NonNull String userId,
            @NonNull String conversationId) {
        return new Intent(context, ChatActivity.class)
                .putExtra(EXTRA_USER_ID, userId)
                .putExtra(EXTRA_CONVERSATION_ID, conversationId);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = MessageActivityBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        userId = getIntent().getStringExtra(EXTRA_USER_ID);
        conversationId = getIntent().getStringExtra(EXTRA_CONVERSATION_ID);
        if (isBlank(userId) || isBlank(conversationId)) {
            Toast.makeText(this, R.string.error_missing_conversation, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        viewModel = new ViewModelProvider(this, new ViewModelFactory<>(() ->
                new ChatViewModel(container().getMessages(), container().sendMessage(),
                        this::runOnUiThread)))
                .get(ChatViewModel.class);

        adapter = new MessageAdapter(userId);
        binding.rvMessage.setLayoutManager(new LinearLayoutManager(this));
        binding.rvMessage.setAdapter(adapter);
        binding.btnSend.setOnClickListener(view -> submit());

        viewModel.state().observe(this, this::render);
        viewModel.sent().observe(this, event -> {
            if (event.contentIfNotHandled() != null) binding.etMessage.setText("");
        });
        viewModel.errors().observe(this, event -> {
            ErrorCode error = event.contentIfNotHandled();
            if (error != null) Toast.makeText(this, message(error), Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isBlank(userId) && !isBlank(conversationId)) {
            viewModel.start(userId, conversationId);
        }
    }

    private void submit() {
        viewModel.send(binding.etMessage.getText().toString());
    }

    private void render(@NonNull UiState<List<Message>> state) {
        List<Message> rows = state.data();
        adapter.submitList(rows == null ? Collections.<Message>emptyList() : rows);
        if (adapter.getItemCount() > 0) {
            binding.rvMessage.scrollToPosition(adapter.getItemCount() - 1);
        }
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.trim().isEmpty();
    }

    private int message(@NonNull ErrorCode error) {
        switch (error) {
            case NOT_FOUND: return R.string.error_not_found;
            case INVALID_INPUT: return R.string.error_invalid_message;
            case STORAGE: return R.string.error_storage;
            default: return R.string.error_unknown;
        }
    }
}
