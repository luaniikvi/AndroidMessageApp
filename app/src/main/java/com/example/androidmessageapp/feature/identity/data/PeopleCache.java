package com.example.androidmessageapp.feature.identity.data;

import android.database.sqlite.SQLiteException;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.example.androidmessageapp.BuildConfig;
import com.example.androidmessageapp.core.network.SessionStore;
import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.data.local.dao.ChatCacheDao;
import com.example.androidmessageapp.data.local.entity.ChatCacheEntity;
import com.example.androidmessageapp.data.social.Json;
import com.example.androidmessageapp.feature.identity.model.Person;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class PeopleCache {
    public static final String FRIENDS = "friends", INCOMING = "requests:incoming", OUTGOING = "requests:outgoing";
    private static final long FRESH_MS = 60_000;
    private final AppDatabase db;
    private final ChatCacheDao dao;
    private final SessionStore sessions;
    private final String server, user;
    private final long epoch;
    private final Handler main = new Handler(Looper.getMainLooper());

    public PeopleCache(AppDatabase db, SessionStore sessions) {
        this.db = db;
        dao = db.chatCacheDao();
        this.sessions = sessions;
        URI endpoint = URI.create(BuildConfig.API_BASE_URL);
        server = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
        synchronized (sessions) {
            user = sessions.userId();
            epoch = sessions.identityEpoch();
        }
    }

    public static final class Snapshot {
        public final List<Person> people;
        public final String next;
        public final long savedAt;

        public Snapshot(List<Person> people, String next, long savedAt) {
            this.people = people;
            this.next = next;
            this.savedAt = savedAt;
        }

        public boolean fresh() {
            long age = System.currentTimeMillis() - savedAt;
            return age >= 0 && age < FRESH_MS;
        }
    }

    private Snapshot read(String kind) {
        try {
            String raw = dao.load(server, user, kind);
            if (raw == null) return null;
            JSONObject value = new JSONObject(raw);
            String direction = kind.startsWith("requests:") ? kind.substring(9) : null;
            return new Snapshot(Json.list(value.getJSONArray("items"), item -> new Person(item, direction)),
                    Json.nullable(value, "nextCursor"), value.getLong("savedAt"));
        } catch (JSONException | IllegalArgumentException | SQLiteException invalid) {
            return null;
        }
    }

    public void load(String kind, Consumer<Snapshot> callback) {
        db.getTransactionExecutor().execute(() -> {
            Snapshot saved = read(kind);
            main.post(() -> {
                if (epoch == sessions.identityEpoch()) callback.accept(saved);
            });
        });
    }

    private void write(String kind, Snapshot snapshot) {
        JSONArray rows = new JSONArray();
        for (Person p : snapshot.people) {
            rows.put(p.requestId == null ? p.user() : Json.object("id", p.requestId,
                    INCOMING.equals(kind) ? "from" : "to", p.user()));
        }
        JSONObject value = Json.object("savedAt", snapshot.savedAt, "nextCursor", snapshot.next, "items", rows);
        dao.save(new ChatCacheEntity(server, user, kind, value.toString()));
    }

    private void transaction(Runnable change) {
        db.getTransactionExecutor().execute(() -> {
            if (epoch != sessions.identityEpoch()) return;
            try { db.runInTransaction(change); }
            catch (SQLiteException failure) { Log.w("PeopleCache", "Could not save contacts"); }
        });
    }

    public void save(String kind, Snapshot snapshot) {
        transaction(() -> write(kind, snapshot));
    }

    // Keep the last successful sync time: a single change cannot refresh the entire list.
    private void update(String kind, Person person, boolean add) {
        Snapshot old = read(kind);
        if (old == null && !add) return;
        List<Person> rows = old == null ? new ArrayList<>() : new ArrayList<>(old.people);
        rows.removeIf(p -> p.id.equals(person.id));
        if (add) rows.add(0, person);
        write(kind, new Snapshot(rows, old == null ? null : old.next, old == null ? 0 : old.savedAt));
    }

    public void changed(String action, Person person, Person friend) {
        transaction(() -> {
            switch (action) {
                case "ACCEPT":
                    update(FRIENDS, friend, true);
                    update(INCOMING, person, false);
                    break;
                case "REJECT": update(INCOMING, person, false); break;
                case "SEND": update(OUTGOING, person, true); break;
                case "CANCEL": update(OUTGOING, person, false); break;
                case "REMOVE": update(FRIENDS, person, false); break;
            }
        });
    }

    public void invalidate(String kind) {
        transaction(() -> dao.remove(server, user, kind));
    }
}
