package com.example.androidmessageapp.feature.identity.ui;

import com.example.androidmessageapp.feature.identity.AvatarHost;
import com.example.androidmessageapp.feature.identity.IdentityHost;
import com.example.androidmessageapp.feature.identity.data.IdentityRepository;
import com.example.androidmessageapp.feature.identity.model.Person;
import android.net.Uri;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.ApiFailure;
import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.data.social.Json;
import com.example.androidmessageapp.feature.identity.data.PeopleCache;
import static com.example.androidmessageapp.feature.identity.data.PeopleCache.*;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

public final class IdentityViewModel
extends ViewModel {
    private final MutableLiveData<State> state = new MutableLiveData<>(new State(false, null, null, false));
    private IdentityRepository repository;
    private Api.Task task;
    private int version;
    private String next;
    private boolean lastPageMore;
    private PeopleCache cache;
    private String userId, kind, query;
    private boolean writing;
    private boolean filterPending = true;
    private long savedAt;
    private List<Person> people = Collections.emptyList();

    public LiveData<State> state() {
        return this.state;
    }

    public void attach(IdentityHost host, AppDatabase db) {
        if (this.repository == null) {
            this.repository = new IdentityRepository(host.identityApi(), host.sessionStore());
            userId = host.sessionStore().userId();
            if (userId != null) cache = new PeopleCache(db, host.sessionStore());
        }
    }

    public void consumeSuccess() {
        State current = state.getValue();
        if (current != null && current.success) state.setValue(new State(false, current.data, null, false));
    }

    public void profile(String peer) {
        int request = ++version;
        state.setValue(new State(true, null, null, false));
        task = repository.call("GET", "users/" + peer, null, true, (data, error) -> {
            if (request != version) return;
            if (error == null) {
                try {
                    Person person = new Person((JSONObject) data, null);
                    if (!peer.equals(person.id)) throw new IllegalArgumentException();
                    cache.updateProfile(person);
                } catch (Exception invalid) { error = new ApiFailure("INVALID_RESPONSE"); }
            } else if (error.status == 401 || error.status == 403 || error.status == 404) {
                cache.removeProfile(peer);
            }
            if (offline(error)) {
                ApiFailure failure = error;
                cache.profile(peer, saved -> {
                    if (request == version) state.setValue(new State(false, saved, failure, false));
                });
            } else state.setValue(new State(false, error == null ? data : null, error, false));
        });
    }

    static boolean offline(ApiFailure error) {
        return error != null && ("OFFLINE".equals(error.code) || "TIMEOUT".equals(error.code) || "NETWORK".equals(error.code));
    }

    public void submit(String method, String path, JSONObject body, boolean auth, boolean login) {
        if (((State)this.state.getValue()).loading) {
            return;
        }
        int request = ++this.version;
        Object previous = ((State)this.state.getValue()).data;
        this.state.setValue(new State(true, previous, null, false));
        Api.Callback callback = (data, error) -> {
            if (request != this.version) {
                return;
            }
            if (error == null && path.equals("friend-requests")) {
                try {
                    cache.changed("SEND", requestPerson((JSONObject) data, "SEND", body.getString("targetUserId"), null));
                } catch (Exception invalid) { error = new ApiFailure("INVALID_RESPONSE"); }
            }
            if (error == null && (path.startsWith("blocks/") || path.startsWith("friends/"))) {
                try {
                    cache.changed(path.startsWith("friends/") ? "REMOVE" : method.equals("DELETE") ? "UNBLOCK" : "BLOCK", new Person((JSONObject) previous, null));
                } catch (Exception invalid) { error = new ApiFailure("INVALID_RESPONSE"); }
            }
            boolean avatarOnly = "me".equals(path) && "PATCH".equals(method) && body != null
                    && body.length() == 1 && body.has("avatarAttachmentId");
            this.state.setValue(new State(false, error == null ? data : previous, error,
                    error == null && !method.equals("GET"), avatarOnly));
        };
        this.task = login ? this.repository.authenticate(path, body, callback) : this.repository.call(method, path, body, auth, callback);
    }

    public void upload(AvatarHost uploader, Uri uri) {
        if (((State)this.state.getValue()).loading) {
            return;
        }
        int request = ++this.version;
        Object previous = ((State)this.state.getValue()).data;
        this.state.setValue(new State(true, previous, null, false));
        this.task = uploader.uploadAvatar(uri, (data, error) -> {
            if (request != this.version) {
                return;
            }
            this.state.setValue(new State(false, previous, error, false));
            if (error == null) {
                try {
                    this.submit("PATCH", "me", new JSONObject().put("avatarAttachmentId", (Object)((JSONObject)data).getString("id")), true, false);
                }
                catch (Exception failure) {
                    this.state.setValue(new State(false, previous, new ApiFailure("INVALID_RESPONSE"), false));
                }
            }
        });
    }

    public boolean hasMore() { return next != null; }
    public boolean writing() { return writing; }
    List<Person> people() { return people; }
    boolean hasSavedList() { return !people.isEmpty() || savedAt > 0; }

    public void list(String kind, String query, boolean force) {
        if (writing) return;
        int request = ++version;
        if (task != null) task.cancel();
        boolean changed = !kind.equals(this.kind) || !query.equals(this.query);
        this.kind = kind;
        this.query = query;
        if (changed) {
            people = Collections.emptyList();
            savedAt = 0;
            next = null;
        }
        lastPageMore = false;
        if (kind.equals("users") && query.isEmpty()) {
            state.setValue(new State(false, people, null, false));
            return;
        }
        state.setValue(new State(true, people, null, false));
        if (!cachedList() || force) {
            fetch(request, null);
            return;
        }
        cache.load(kind, saved -> {
            if (version != request) return;
            if (saved != null) {
                people = saved.people;
                savedAt = saved.savedAt;
                next = saved.next;
                boolean fresh = saved.fresh();
                state.setValue(new State(!fresh, people, null, false));
                if (fresh) return;
            }
            fetch(request, null);
        });
    }

    private boolean cachedList() {
        return FRIENDS.equals(kind) || INCOMING.equals(kind) || OUTGOING.equals(kind) || BLOCKS.equals(kind);
    }

    public void more() {
        if (state.getValue().loading || next == null) return;
        lastPageMore = true;
        state.setValue(new State(true, people, null, false));
        fetch(++version, next);
    }

    public void retry() {
        if (lastPageMore && next != null) more();
        else list(kind, query, true);
    }

    private void fetch(int request, String cursor) {
        String direction = kind.startsWith("requests:") ? kind.substring(9) : null;
        String path = kind.equals("users") ? "users?q=" + encode(query) + "&"
                : direction != null ? "friend-requests?direction=" + direction + (filterPending ? "&status=PENDING&" : "&") : kind + "?";
        path += "limit=30" + (cursor == null ? "" : "&cursor=" + encode(cursor));
        task = repository.call("GET", path, null, true, (data, error) -> {
            if (version != request) return;
            // Older servers reject the status parameter and return the full request history.
            if (error != null && error.status == 422 && direction != null && filterPending && cursor == null) {
                filterPending = false;
                fetch(request, null);
                return;
            }
            if (error == null) {
                try {
                    JSONObject result = (JSONObject) data;
                    String following = Json.nullable(result, "nextCursor");
                    if (following != null && (following.isEmpty() || following.equals(cursor))) throw new IllegalArgumentException();
                    LinkedHashMap<String, Person> merged = new LinkedHashMap<>();
                    if (cursor != null) for (Person p : people) merged.put(p.id, p);
                    JSONArray items = result.getJSONArray("items");
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject row = items.getJSONObject(i);
                        if (direction != null) {
                            if (!"PENDING".equals(Json.oneOf(row, "status", "PENDING", "ACCEPTED", "REJECTED", "CANCELLED"))) continue;
                            String owner = INCOMING.equals(kind) ? "to" : "from";
                            if (!userId.equals(Json.id(row.getJSONObject(owner), "id"))) throw new IllegalArgumentException();
                        }
                        Person p = new Person(row, direction);
                        if (!userId.equals(p.id)) merged.put(p.id, p);
                    }
                    people = new ArrayList<>(merged.values());
                    next = following;
                    if (cursor == null && cachedList()) savedAt = System.currentTimeMillis();
                    if (direction != null && people.isEmpty() && next != null) {
                        fetch(request, next);
                        return;
                    }
                    if (cachedList()) cache.save(kind, new Snapshot(people, next, savedAt));
                } catch (Exception invalid) { error = new ApiFailure("INVALID_RESPONSE"); }
            }
            if (error != null) {
                if ("users".equals(kind) && cursor == null && offline(error)) {
                    ApiFailure failure = error;
                    cache.search(query, saved -> {
                        if (request != version) return;
                        people = saved == null ? Collections.emptyList() : saved;
                        next = null;
                        state.setValue(new State(false, people, failure, false));
                    });
                    return;
                }
                if (error.status == 401 || error.status == 403 || "SESSION_REVOKED".equals(error.code)) {
                    people = Collections.emptyList();
                    next = null;
                    if (cachedList()) cache.invalidate(kind);
                }
                if ("INVALID_CURSOR".equals(error.code)) next = null;
            }
            state.setValue(new State(false, people, error, false));
        });
    }

    private Person requestPerson(JSONObject result, String action, String peer, String requestId) throws Exception {
        boolean incoming = action.equals("ACCEPT") || action.equals("REJECT");
        String expected = action.equals("SEND") ? "PENDING" : action.equals("ACCEPT") ? "ACCEPTED"
                : action.equals("REJECT") ? "REJECTED" : "CANCELLED";
        Person person = new Person(result, incoming ? "incoming" : "outgoing");
        if (!expected.equals(result.getString("status")) || !person.id.equals(peer)
                || !userId.equals(Json.id(result.getJSONObject(incoming ? "to" : "from"), "id"))
                || (requestId != null && !requestId.equals(person.requestId))) throw new IllegalArgumentException();
        return person;
    }

    public void change(Person peer, String action) {
        if (writing || !people.contains(peer)) return;
        if (task != null) task.cancel();
        int request = ++version;
        writing = true;
        lastPageMore = false;
        state.setValue(new State(true, people, null, false));
        boolean send = "SEND".equals(action), remove = "REMOVE".equals(action) || "UNBLOCK".equals(action);
        String path = send ? "friend-requests" : remove ? kind + "/" + peer.id : "friend-requests/" + peer.requestId;
        JSONObject body = send ? IdentityRepository.body("targetUserId", peer.id)
                : remove ? null : IdentityRepository.body("action", action);
        task = repository.call(send ? "POST" : remove ? "DELETE" : "PUT", path, body, true, (data, error) -> {
            if (version != request) return;
            writing = false;
            if (error == null) {
                try {
                    Person person = remove ? peer : requestPerson((JSONObject) data, action, peer.id, peer.requestId);
                    List<Person> updated = new ArrayList<>(people);
                    if (send) updated.set(updated.indexOf(peer), new Person(peer.user().put("relationship", "OUTGOING"), null));
                    else updated.remove(peer);
                    cache.changed(action, person);
                    people = updated;
                } catch (Exception invalid) { error = new ApiFailure("INVALID_RESPONSE"); }
            }
            if (error != null && (error.status == 409 || error.status == 404)) {
                if (cachedList()) cache.invalidate(kind);
                list(kind, query, true);
                return;
            }
            state.setValue(new State(false, people, error, false));
        });
    }

    private static String encode(String text) {
        try {
            return URLEncoder.encode(text, "UTF-8");
        }
        catch (Exception error) {
            throw new IllegalArgumentException(error);
        }
    }

    protected void onCleared() {
        ++this.version;
        if (this.task != null) {
            this.task.cancel();
        }
        if (this.repository != null) {
            this.repository.close();
        }
    }

    public static final class State {
        public final boolean loading;
        public final Object data;
        public final ApiFailure error;
        public final boolean success;

        final boolean avatarOnly;

        State(boolean loading, Object data, ApiFailure error, boolean success) {
            this(loading, data, error, success, false);
        }

        State(boolean loading, Object data, ApiFailure error, boolean success, boolean avatarOnly) {
            this.avatarOnly = avatarOnly;
            this.loading = loading;
            this.data = data;
            this.error = error;
            this.success = success;
        }
    }
}

