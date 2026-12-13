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
import java.net.URLEncoder;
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
    private final List<Person> people = new ArrayList<Person>();

    public LiveData<State> state() {
        return this.state;
    }

    public void attach(IdentityHost host) {
        if (this.repository == null) {
            this.repository = new IdentityRepository(host.identityApi(), host.sessionStore());
        }
    }

    public void consumeSuccess() {
        State current = state.getValue();
        if (current != null && current.success) state.setValue(new State(false, current.data, null, false));
    }

    public void submit(String method, String path, JSONObject body, boolean auth, boolean login) {
        if (((State)this.state.getValue()).loading) {
            return;
        }
        this.execute(method, path, body, auth, login, false, null);
    }

    private void execute(String method, String path, JSONObject body, boolean auth, boolean login, boolean page, String direction) {
        int request = ++this.version;
        Object previous = ((State)this.state.getValue()).data;
        this.state.setValue(new State(true, previous, null, false));
        Api.Callback callback = (data, error) -> {
            if (request != this.version) {
                return;
            }
            if (error == null && page) {
                try {
                    JSONObject result = (JSONObject)data;
                    JSONArray items = result.getJSONArray("items");
                    ArrayList<Person> parsed = new ArrayList<Person>();
                    for (int i = 0; i < items.length(); ++i) {
                        parsed.add(new Person(items.getJSONObject(i), direction));
                    }
                    if (!result.has("nextCursor")) throw new IllegalArgumentException();
                    String cursor = result.isNull("nextCursor") ? null : result.getString("nextCursor");
                    if (cursor != null && cursor.equals(this.next)) throw new IllegalArgumentException();
                    for (Person p : parsed) {
                        this.people.removeIf(old -> old.id.equals(p.id));
                        this.people.add(p);
                    }
                    this.next = cursor;
                    data = new ArrayList<Person>(this.people);
                }
                catch (Exception e) {
                    error = new ApiFailure("INVALID_RESPONSE");
                }
            }
            this.state.setValue(new State(false, error == null ? data : previous, error, error == null && !method.equals("GET")));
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

    public boolean failedPageWasMore() { return lastPageMore; }

    public boolean hasMore() {
        return this.next != null;
    }

    public void list(String kind, String query, boolean more) {
        String path;
        if (((State)this.state.getValue()).loading) {
            return;
        }
        lastPageMore = more;
        if (more && next == null) return;
        if (!more) {
            this.people.clear();
            this.next = null;
        }
        path = kind.equals("users") ? "users?q=" + IdentityViewModel.encode(query) : (path = kind.startsWith("requests:") ? "friend-requests?direction=" + kind.substring(9) : kind + "?");
        if (!path.endsWith("?") && !path.endsWith("&")) {
            path = path + "&";
        }
        path = path + "limit=30";
        if (more && this.next != null) {
            path = path + "&cursor=" + IdentityViewModel.encode(this.next);
        }
        this.execute("GET", path, null, true, false, true, kind.startsWith("requests:") ? kind.substring(9) : null);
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

        State(boolean loading, Object data, ApiFailure error, boolean success) {
            this.loading = loading;
            this.data = data;
            this.error = error;
            this.success = success;
        }
    }
}

