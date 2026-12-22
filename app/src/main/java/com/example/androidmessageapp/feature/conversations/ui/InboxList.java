package com.example.androidmessageapp.feature.conversations.ui;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsViewModel.Filter;
import com.example.androidmessageapp.data.social.model.Conversation;
import com.example.androidmessageapp.core.ui.Ui;
import com.example.androidmessageapp.core.contracts.ApiError;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.SocialListScreenBinding;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Shared presentation for the inbox, forward picker and landscape thread list. */
final class InboxList implements AutoCloseable {
    static final int MORE = 10, NEW_DIRECT = 11, NEW_GROUP = 12, HIDDEN = 13;
    enum Mode { TAB, SCREEN, PICKER, PANE }

    private final Mode mode;
    private final OnBackPressedCallback hiddenBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { showHidden(false); }
    };
    private final SocialListScreenBinding binding;
    private final ConversationsViewModel model;
    private final ConversationAdapter adapter;
    private final List<Runnable> cleanup = new ArrayList<>();
    private final boolean filters;
    private boolean closed, keyboardVisible, scrollToTop;
    private boolean active = true;
    private int renderedCount;

    void setActive(boolean active) {
        this.active = active;
        hiddenBack.setEnabled(active && model.isHidden());
        if (!active) {
            binding.list.stopScroll();
            binding.list.removeCallbacks(restore);
            binding.list.removeCallbacks(moreStrangers);
            binding.search.clearFocus();
        } else {
            rows();
        }
    }

    InboxList(AppCompatActivity host, SocialListScreenBinding binding, ConversationsViewModel model,
              ConversationAdapter adapter, Mode mode) {
        this.binding = binding;
        this.model = model;
        this.adapter = adapter;
        this.mode = mode;
        filters = mode == Mode.TAB || mode == Mode.SCREEN;
        Ui.list(binding.list, adapter, model::more);
        binding.refresh.setOnChildScrollUpCallback((parent, child) -> binding.list.canScrollVertically(-1));
        binding.refresh.setOnRefreshListener(model::refresh);
        binding.retry.setOnClickListener(v -> model.refresh());
        binding.action.setOnClickListener(v -> handleAction());
        binding.empty.setCompoundDrawablePadding(host.getResources().getDimensionPixelSize(R.dimen.social_space_12));
        androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(binding.empty,
                android.content.res.ColorStateList.valueOf(host.getColor(R.color.messy_ink)));
        if (filters) {
            binding.toolbar.getMenu().add(0, HIDDEN, 3, R.string.social_hidden)
                    .setOnMenuItemClickListener(item -> {
                        showHidden(!model.isHidden());
                        return true;
                    });
            binding.toolbar.setNavigationOnClickListener(v -> {
                if (model.isHidden()) showHidden(false);
                else if (mode == Mode.SCREEN) host.finish();
            });
            host.getOnBackPressedDispatcher().addCallback(host, hiddenBack);
            cleanup.add(hiddenBack::remove);
            binding.inboxChoices.addOption(R.id.inbox_all, R.string.inbox_all);
            binding.inboxChoices.addOption(R.id.inbox_unread, R.string.inbox_unread);
            binding.inboxChoices.addOption(R.id.inbox_groups, R.string.inbox_groups);
            binding.inboxChoices.addOption(R.id.inbox_strangers, R.string.inbox_strangers);
            syncNavigation();
            binding.inboxChoices.setOnCheckedChangeListener((group, id) -> {
                Filter filter = id == R.id.inbox_unread ? Filter.UNREAD
                        : id == R.id.inbox_groups ? Filter.GROUPS
                        : id == R.id.inbox_strangers ? Filter.STRANGERS : Filter.ALL;
                if (model.filter == filter) return;
                rememberPosition();
                model.filter = filter;
                scrollToTop = true;
                rows();
            });
            ViewCompat.setOnApplyWindowInsetsListener(binding.searchBox, (v, insets) -> {
                keyboardVisible = insets.isVisible(WindowInsetsCompat.Type.ime());
                updateFilters();
                return insets;
            });
        }
        if (model.isSearching()) {
            binding.search.setText(model.query());
            binding.search.setSelection(model.query().length());
        }
        binding.search.addTextChangedListener(searchWatcher);
        binding.search.setOnEditorActionListener((input, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            input.clearFocus();
            androidx.core.view.WindowCompat.getInsetsController(host.getWindow(), input)
                    .hide(WindowInsetsCompat.Type.ime());
            return true;
        });
        observe(host, model.items, ignored -> rows());
        observe(host, model.activity, ignored -> rows());
        observe(host, model.loading, ignored -> status());
        observe(host, model.error, ignored -> status());
    }

    private <T> void observe(AppCompatActivity host, LiveData<T> source, Observer<T> observer) {
        source.observe(host, observer);
        cleanup.add(() -> source.removeObserver(observer));
    }

    private final TextWatcher searchWatcher = new TextWatcher() {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void afterTextChanged(Editable s) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
            if (closed || model.query().contentEquals(s)) return;
            rememberPosition();
            scrollToTop = true;
            model.search(s.toString());
        }
    };

    private void updateFilters() {
        Ui.visible(binding.inboxFilters, filters && !model.isHidden() && !keyboardVisible);
    }

    private void showHidden(boolean hidden) {
        if (closed || model.isHidden() == hidden) return;
        binding.search.clearFocus();
        androidx.core.view.WindowInsetsControllerCompat controller = ViewCompat.getWindowInsetsController(binding.search);
        if (controller != null) controller.hide(WindowInsetsCompat.Type.ime());
        if (model.isSearching()) binding.search.setText("");
        scrollToTop = true;
        model.hidden(hidden);
        syncNavigation();
    }

    private void syncNavigation() {
        boolean hidden = model.isHidden();
        hiddenBack.setEnabled(active && hidden);
        boolean branded = !hidden && (mode == Mode.TAB || binding.getRoot().getResources()
                .getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT);
        if (branded) binding.toolbar.setLogo(R.drawable.messy_toolbar_logo);
        else binding.toolbar.setLogo(null);
        binding.toolbar.setTitleTextAppearance(binding.toolbar.getContext(),
                branded ? R.style.Messy_Text_Display : R.style.Messy_Text_Heading);
        binding.toolbar.setTitle(hidden ? R.string.social_hidden : R.string.messy_brand_name);
        if (hidden || mode == Mode.SCREEN) binding.toolbar.setNavigationIcon(R.drawable.social_ic_back);
        else binding.toolbar.setNavigationIcon(null);
        binding.toolbar.getMenu().findItem(HIDDEN).setTitle(hidden ? R.string.social_show_all : R.string.social_hidden);
        binding.inboxChoices.check(model.filter == Filter.UNREAD ? R.id.inbox_unread
                : model.filter == Filter.GROUPS ? R.id.inbox_groups
                : model.filter == Filter.STRANGERS ? R.id.inbox_strangers : R.id.inbox_all);
        updateFilters();
    }

    private void rememberPosition() {
        if (model.isSearching() || model.filter != Filter.ALL || model.homeId != null) return;
        LinearLayoutManager layout = (LinearLayoutManager) binding.list.getLayoutManager();
        int first = layout.findFirstVisibleItemPosition();
        if (first == RecyclerView.NO_POSITION || first >= adapter.getItemCount()) return;
        View child = layout.findViewByPosition(first);
        if (child == null) return;
        model.homeId = adapter.getCurrentList().get(first).conversation.id;
        model.homeOffset = layout.getDecoratedTop(child) - binding.list.getPaddingTop();
        model.homeCount = adapter.getItemCount();
    }

    private void restorePosition() {
        if (closed || Boolean.TRUE.equals(model.loading.getValue()) || model.error.getValue() != null) return;
        if (model.homeId != null && !model.isSearching() && model.filter == Filter.ALL) {
            for (int i = 0; i < adapter.getItemCount(); i++) {
                if (model.homeId.equals(adapter.getCurrentList().get(i).conversation.id)) {
                    LinearLayoutManager layout = (LinearLayoutManager) binding.list.getLayoutManager();
                    layout.scrollToPositionWithOffset(i, model.homeOffset);
                    model.homeId = null;
                    scrollToTop = false;
                    return;
                }
            }
            // Reload only the prefix already browsed before search. A removed row may no longer exist.
            if (model.hasMore() && adapter.getItemCount() < model.homeCount) {
                model.more();
                return;
            }
            model.homeId = null;
        }
        if (scrollToTop && adapter.getItemCount() > 0) {
            binding.list.scrollToPosition(0);
            scrollToTop = false;
        }
    }

    private void rows() {
        if (!active) return;
        List<ConversationAdapter.Row> values = new ArrayList<>();
        Map<String, String> presence = model.activity.getValue();
        for (Conversation c : model.items.getValue()) {
            if (c.preferences.hidden != model.isHidden()) continue;
            if (model.filter == Filter.STRANGERS && !model.isStranger(c)) continue;
            if (model.filter == Filter.UNREAD && (c.summary.unreadCount == 0 || model.isStranger(c))) continue;
            if (model.filter == Filter.GROUPS && !"GROUP".equals(c.type)) continue;
            values.add(new ConversationAdapter.Row(c, c.peer == null ? null : presence.get(c.peer.id)));
        }
        renderedCount = values.size();
        adapter.submitList(values, () -> {
            if (closed || !active) return;
            status();
            binding.list.removeCallbacks(restore);
            binding.list.post(restore);
        });
        status();
    }

    private final Runnable restore = this::restorePosition;
    private final Runnable moreStrangers = this::loadMoreStrangers;

    private void loadMoreStrangers() {
        if (!closed && model.filter == Filter.STRANGERS && renderedCount == 0) model.more();
    }

    private void status() {
        if (!active) return;
        boolean loading = Boolean.TRUE.equals(model.loading.getValue());
        ApiError error = model.error.getValue();
        boolean invalid = model.invalidQuery();
        binding.refresh.setRefreshing(false);
        Ui.visible(binding.retry, error != null && !invalid);
        Ui.visible(binding.error, error != null);
        if (error != null) binding.error.setText(invalid ? R.string.social_search_limit : Ui.errorText(error));
        boolean fetchingStrangers = filters && model.filter == Filter.STRANGERS
                && renderedCount == 0 && model.hasMore() && error == null;
        binding.list.removeCallbacks(moreStrangers);
        if (fetchingStrangers && !loading) binding.list.post(moreStrangers);
        Ui.visible(binding.progress, loading || fetchingStrangers);
        boolean empty = renderedCount == 0 && !loading && !fetchingStrangers && error == null;
        boolean limited = model.hasMore() && (filters || model.isHidden());
        MenuItem more = binding.toolbar.getMenu().findItem(MORE);
        if (more != null) more.setVisible(model.hasMore() && !loading && error == null);
        boolean offerAction = !loading && !fetchingStrangers && error == null && (limited || (empty && (filters || model.isSearching())));
        Ui.visible(binding.action, offerAction);
        if (offerAction) {
            binding.action.setText(limited ? R.string.social_more
                    : model.isSearching() ? R.string.inbox_clear_search
                    : model.isHidden() || model.filter == Filter.UNREAD || model.filter == Filter.STRANGERS ? R.string.social_show_all
                    : model.filter == Filter.GROUPS ? R.string.social_new_group : R.string.social_new_direct);
        }
        int text = limited ? R.string.inbox_no_matches_yet
                : model.isSearching() ? R.string.social_no_results
                : model.isHidden() ? R.string.inbox_hidden_empty
                : model.filter == Filter.STRANGERS ? R.string.inbox_strangers_empty
                : model.filter == Filter.UNREAD ? R.string.inbox_unread_empty
                : model.filter == Filter.GROUPS ? R.string.inbox_groups_empty : R.string.social_empty_conversations;
        if (empty && !binding.empty.getResources().getString(text).contentEquals(binding.empty.getText())) {
            binding.empty.setText(text);
            binding.empty.setCompoundDrawablesRelativeWithIntrinsicBounds(0,
                    model.isSearching() ? R.drawable.messy_ic_search : R.drawable.messy_ic_chat, 0, 0);
        }
        Ui.fade(binding.empty, empty);
    }

    private void handleAction() {
        if (model.hasMore()) model.more();
        else if (model.isSearching()) binding.search.setText("");
        else if (model.isHidden()) showHidden(false);
        else if (model.filter == Filter.UNREAD || model.filter == Filter.STRANGERS) binding.inboxChoices.check(R.id.inbox_all);
        else binding.toolbar.getMenu().performIdentifierAction(model.filter == Filter.GROUPS
                ? NEW_GROUP : NEW_DIRECT, 0);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        for (Runnable remove : cleanup) remove.run();
        cleanup.clear();
        binding.list.removeCallbacks(restore);
        binding.list.removeCallbacks(moreStrangers);
        binding.search.removeTextChangedListener(searchWatcher);
        binding.search.setOnEditorActionListener(null);
        binding.inboxChoices.setOnCheckedChangeListener(null);
        ViewCompat.setOnApplyWindowInsetsListener(binding.searchBox, null);
        binding.refresh.setOnRefreshListener(null);
        binding.refresh.setOnChildScrollUpCallback(null);
        binding.action.setOnClickListener(null);
        binding.retry.setOnClickListener(null);
        binding.list.clearOnScrollListeners();
        binding.list.setAdapter(null);
    }
}
