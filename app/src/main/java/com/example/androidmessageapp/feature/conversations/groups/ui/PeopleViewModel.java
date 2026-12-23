package com.example.androidmessageapp.feature.conversations.groups.ui;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import com.example.androidmessageapp.feature.conversations.groups.data.PeopleSource;
import com.example.androidmessageapp.data.social.model.*;
import com.example.androidmessageapp.core.ui.SocialViewModel;
import java.util.*;

public final class PeopleViewModel extends SocialViewModel {
    public final MutableLiveData<List<UserPublic>> users = new MutableLiveData<>(Collections.emptyList());
    public final MutableLiveData<List<String>> selected;
    public final Map<String, String> names = new HashMap<>();
    private final PeopleSource source;
    private final SavedStateHandle saved;
    private final String actorId;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable searchTask = this::refresh;
    private String q = "", cursor;
    private boolean more;
    public PeopleViewModel(PeopleSource source, SavedStateHandle saved, String actorId) {
        this.source = source; this.saved = saved; this.actorId = actorId;
        selected = saved.getLiveData("selected", new ArrayList<>());
        java.util.HashMap<String, String> restoredNames = saved.get("namesMap"); if (restoredNames != null) names.putAll(restoredNames);
        refresh();
    }
    public void search(String value) {
        if (q.equals(value)) return;
        cancel("people");
        q = value;
        more = false;
        cursor = null;
        loading.setValue(true);
        error.setValue(null);
        users.setValue(Collections.emptyList());
        handler.removeCallbacks(searchTask);
        handler.postDelayed(searchTask, 300);
    }
    public void toggle(String id, int maximum) {
        boolean friend = false;
        for (UserPublic user : users.getValue()) if (id.equals(user.id) && "FRIENDS".equals(user.relationship)) { friend = true; break; }
        if (!friend) return;
        List<String> next = new ArrayList<>(selected.getValue());
        if (!next.remove(id) && next.size() < maximum) next.add(id);
        saved.set("selected", new ArrayList<>(next));
        saveSelectedNames();
    }
    public void refresh() { handler.removeCallbacks(searchTask); cursor = null; more = true; load(true); }
    public void more() { if (more && !Boolean.TRUE.equals(loading.getValue())) load(false); }
    private void load(boolean replace) {
        if (q.codePointCount(0, q.length()) > 100) { more = false; error.setValue(new com.example.androidmessageapp.core.contracts.ApiError("VALIDATION_ERROR", 422, null)); loading.setValue(false); return; }
        error.setValue(null);
        loading.setValue(true); String requested = cursor;
        this.<Page<UserPublic>>read("people", cb -> source.search(q, requested, cb), page -> {
            LinkedHashMap<String, UserPublic> map = new LinkedHashMap<>();
            if (!replace) for (UserPublic u : users.getValue()) map.put(u.id, u);
            // Group membership is restricted to existing friends. Keep this check at the
            // source boundary so a stale search response can never become selectable.
            for (UserPublic u : page.items) if (!actorId.equals(u.id) && "FRIENDS".equals(u.relationship)) {
                map.put(u.id, u); names.put(u.id, u.displayName);
            }
            // Persist only the small selection, rather than every search result in a Bundle.
            saveSelectedNames();
            users.setValue(new ArrayList<>(map.values())); cursor = page.nextCursor;
            more = cursor != null && !cursor.equals(requested); loading.setValue(false);
        });
    }
    private void saveSelectedNames() {
        java.util.HashMap<String, String> selectedNames = new java.util.HashMap<>();
        for (String id : selected.getValue()) if (names.containsKey(id)) selectedNames.put(id, names.get(id));
        saved.set("namesMap", selectedNames);
    }
    @Override protected void onCleared() { handler.removeCallbacksAndMessages(null); super.onCleared(); }
}
