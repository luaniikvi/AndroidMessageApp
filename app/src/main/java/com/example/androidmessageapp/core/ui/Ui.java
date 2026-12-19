package com.example.androidmessageapp.core.ui;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.*;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;
import com.example.androidmessageapp.core.contracts.ApiError;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.function.Consumer;

public final class Ui {
    private Ui() { }
    /** The shared UI layer owns insets; feature screens need no app-shell Activity type. */
    public static void content(androidx.appcompat.app.AppCompatActivity activity, View view) {
        activity.setContentView(view);
        activity.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(
                activity.getColor(R.color.messy_background)));
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view, (root, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            androidx.core.graphics.Insets ime = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime());
            root.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });
    }
    public static void visible(View view, boolean show) { view.setVisibility(show ? View.VISIBLE : View.GONE); }
    public static void fade(View view, boolean show) {
        if ((view.getVisibility() == View.VISIBLE) == show) return;
        view.animate().cancel();
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) { view.setAlpha(1); visible(view, show); return; }
        if (show) { view.setAlpha(0); visible(view, true); view.animate().alpha(1).setDuration(150).start(); }
        else { visible(view, false); view.setAlpha(1); }
    }
    public static void textChange(TextView input, Consumer<String> changed) {
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            public void onTextChanged(CharSequence s, int start, int before, int count) { changed.accept(s.toString()); }
            public void afterTextChanged(Editable s) { }
        });
    }
    public static void list(RecyclerView view, RecyclerView.Adapter<?> adapter, Runnable more) {
        view.setLayoutManager(new LinearLayoutManager(view.getContext())); view.setAdapter(adapter);
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) view.setItemAnimator(null);
        if (view.getItemAnimator() instanceof SimpleItemAnimator) ((SimpleItemAnimator) view.getItemAnimator()).setSupportsChangeAnimations(false);
        view.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView rv, int dx, int dy) {
                if (dy > 0 && ((LinearLayoutManager) rv.getLayoutManager()).findLastVisibleItemPosition() >= adapter.getItemCount() - 5) more.run();
            }
        });
    }
    public static void error(TextView view, ApiError error) { visible(view, error != null); if (error != null) view.setText(errorText(error)); }
    public static int errorText(ApiError e) {
        switch (e.code) {
            case "AUTH_REQUIRED": case "TOKEN_EXPIRED": case "SESSION_REVOKED": return R.string.social_error_auth;
            case "ACCESS_DENIED": case "NOT_FOUND": case "CALL_NOT_PARTICIPANT": case "USER_BLOCKED": case "ROLE_REQUIRED": return R.string.social_error_access;
            case "VALIDATION_ERROR": case "INVALID_REQUEST": case "INVALID_CURSOR": return R.string.social_error_validation;
            case "USER_BUSY": return R.string.social_error_busy;
            case "POLL_CLOSED": return R.string.social_error_poll_closed;
            case "IDEMPOTENCY_CONFLICT": return R.string.social_error_idempotency;
            case "OWNER_TRANSFER_REQUIRED": return R.string.social_error_owner;
            case "CALL_TAKEN": return R.string.social_call_taken;
            case "CALL_STATE_CONFLICT": case "CALL_SIGNAL_STALE": case "STATE_CONFLICT": return R.string.social_error_conflict;
            case "STRANGER_MESSAGES_DISABLED": return R.string.id_stranger_messages_disabled;
            case "STRANGER_CALLS_DISABLED": return R.string.id_stranger_calls_disabled;
            case "PERMISSION_DENIED": return R.string.social_permission_denied;
            case "RATE_LIMITED": return R.string.social_error_rate;
            case "OFFLINE": case "TIMEOUT": case "TRANSPORT_ERROR": case "NETWORK_ERROR": return R.string.social_error_network;
            case "INTERNAL_ERROR": case "SERVICE_UNAVAILABLE": return R.string.social_error_server;
            default: return R.string.social_error_generic;
        }
    }
    public static void fieldError(com.google.android.material.textfield.TextInputLayout input, ApiError error, String field) {
        if (error == null || error.fields == null || !error.fields.has(field)) { input.setError(null); return; }
        org.json.JSONArray messages = error.fields.optJSONArray(field);
        input.setError(messages == null || messages.length() == 0 ? input.getContext().getString(R.string.social_error_validation) : messages.optString(0, input.getContext().getString(R.string.social_error_validation)));
    }
    public static Runnable status(SocialListScreenBinding b, SocialViewModel vm, androidx.lifecycle.LifecycleOwner owner, Runnable retry) {
        Runnable empty = () -> visible(b.empty, !Boolean.TRUE.equals(vm.loading.getValue()) && vm.error.getValue() == null && b.list.getAdapter() != null && b.list.getAdapter().getItemCount() == 0);
        androidx.lifecycle.Observer<Boolean> progress = loading -> {
            b.refresh.setRefreshing(false);
            visible(b.progress, Boolean.TRUE.equals(loading));
            empty.run();
        };
        androidx.lifecycle.Observer<ApiError> failure = e -> {
            error(b.error, e);
            visible(b.retry, e != null);
            empty.run();
        };
        vm.loading.observe(owner, progress);
        vm.error.observe(owner, failure);
        b.retry.setOnClickListener(v -> retry.run());
        if (b.list.getAdapter() != null) b.list.getAdapter().registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
            @Override public void onChanged() { empty.run(); }
            @Override public void onItemRangeInserted(int start, int count) { empty.run(); }
            @Override public void onItemRangeRemoved(int start, int count) { empty.run(); }
        });
        b.refresh.setOnRefreshListener(retry::run);
        return () -> {
            vm.loading.removeObserver(progress);
            vm.error.removeObserver(failure);
        };
    }
    public static String time(String value, boolean date) {
        if (value == null) return "";
        return DateTimeFormatter.ofPattern(date ? "dd/MM · HH:mm" : "HH:mm").withZone(ZoneId.systemDefault()).format(Instant.parse(value));
    }
    public static int role(String role) { return "OWNER".equals(role) ? R.string.social_owner : "ADMIN".equals(role) ? R.string.social_admin : R.string.social_member; }
}
