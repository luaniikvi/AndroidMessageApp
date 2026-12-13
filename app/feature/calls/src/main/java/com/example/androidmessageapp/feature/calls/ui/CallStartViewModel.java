package com.example.androidmessageapp.feature.calls.ui;

import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.calls.core.CallController;
import com.example.androidmessageapp.feature.calls.model.Call;
import com.example.androidmessageapp.feature.social.ui.SocialViewModel;
import java.util.UUID;

public final class CallStartViewModel extends SocialViewModel {
    public final MutableLiveData<String> created;
    private final CallController controller;
    private final SavedStateHandle saved;
    public CallStartViewModel(CallController controller, SavedStateHandle saved) { this.controller = controller; this.saved = saved; created = saved.getLiveData("created"); }
    public void start(String id, String mode) {
        if (Boolean.TRUE.equals(busy.getValue()) || created.getValue() != null) return;
        String key = saved.get("key"); if (key == null) { key = UUID.randomUUID().toString(); saved.set("key", key); }
        busy.setValue(true); error.setValue(null);
        controller.start(id, mode, key, new Callback<Call>() {
            public void onSuccess(Call call) { busy.setValue(false); saved.set("created", call.id); }
            public void onError(ApiError failure) { busy.setValue(false); error.setValue(failure); }
        });
    }
    public boolean consumeNavigation() {
        if (Boolean.TRUE.equals(saved.get("navigated"))) return false;
        saved.set("navigated", true); return true;
    }
    public String pendingPermission() { return saved.get("permissionAction"); }
    public void pendingPermission(String action) { saved.set("permissionAction", action); }
}
