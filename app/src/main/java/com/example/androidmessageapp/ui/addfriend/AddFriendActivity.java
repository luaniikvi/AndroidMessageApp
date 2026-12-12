package com.example.androidmessageapp.ui.addfriend;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;

import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.AddfriendAcitivityBinding;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.ui.common.BaseActivity;
import com.example.androidmessageapp.ui.common.ViewModelFactory;

/** Add-friend screen. The click only reports intent; every rule is enforced in the use case. */
public final class AddFriendActivity extends BaseActivity {

    private static final String EXTRA_USER_ID = "userId";

    private AddfriendAcitivityBinding binding;
    private AddFriendViewModel viewModel;

    @NonNull
    public static Intent intent(@NonNull Context context, @Nullable String userId) {
        Intent intent = new Intent(context, AddFriendActivity.class);
        if (userId != null) intent.putExtra(EXTRA_USER_ID, userId);
        return intent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = AddfriendAcitivityBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        viewModel = new ViewModelProvider(this, new ViewModelFactory<>(() ->
                new AddFriendViewModel(container().addFriend(), this::runOnUiThread)))
                .get(AddFriendViewModel.class);

        binding.btnAddFriend.setOnClickListener(view -> {
            String userId = currentUserId();
            if (userId == null) {
                Toast.makeText(this, R.string.error_missing_user, Toast.LENGTH_SHORT).show();
                return;
            }
            viewModel.submit(userId, binding.etAddFriendEmail.getText().toString());
        });

        viewModel.errors().observe(this, event -> {
            ErrorCode error = event.contentIfNotHandled();
            if (error != null) Toast.makeText(this, message(error), Toast.LENGTH_SHORT).show();
        });
        viewModel.added().observe(this, event -> {
            if (event.contentIfNotHandled() == null) return;
            Toast.makeText(this, R.string.friend_added, Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    @Nullable
    private String currentUserId() {
        String userId = getIntent().getStringExtra(EXTRA_USER_ID);
        return userId == null || userId.trim().isEmpty() ? null : userId;
    }

    private int message(@NonNull ErrorCode error) {
        switch (error) {
            case NOT_FOUND: return R.string.error_user_not_found;
            case SELF_ACTION: return R.string.error_cannot_add_self;
            case ALREADY_EXISTS: return R.string.error_already_friend;
            case INVALID_INPUT: return R.string.error_missing_user;
            case STORAGE: return R.string.error_storage;
            default: return R.string.error_unknown;
        }
    }
}
