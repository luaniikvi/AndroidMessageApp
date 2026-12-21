package com.example.androidmessageapp.feature.identity.data;

import android.database.sqlite.SQLiteException;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import com.example.androidmessageapp.BuildConfig;
import com.example.androidmessageapp.core.network.SessionStore;
import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.data.local.dao.PeopleCacheDao;
import com.example.androidmessageapp.data.local.entity.CachedPersonEntity;
import com.example.androidmessageapp.data.local.entity.PeopleListEntity;
import com.example.androidmessageapp.data.social.Json;
import com.example.androidmessageapp.feature.identity.model.Person;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.json.JSONException;
import org.json.JSONObject;

public final class PeopleCache {
    public static final String FRIENDS = "friends", INCOMING = "requests:incoming", OUTGOING = "requests:outgoing";
    public static final String BLOCKS = "blocks";
    private static final long FRESH_MS = 60_000;
    private final AppDatabase db;
    private final PeopleCacheDao dao;
    private final SessionStore sessions;
    private final String server, user;
    private final long epoch;
    private final Handler main = new Handler(Looper.getMainLooper());

    public PeopleCache(AppDatabase db, SessionStore sessions) {
        this.db = db;
        dao = db.peopleCacheDao();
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

    private static String direction(String kind) {
        return INCOMING.equals(kind) ? "incoming" : OUTGOING.equals(kind) ? "outgoing" : null;
    }

    // Import v3 snapshots once, in the same transaction as the first read or edit for this account.
    private void importLegacy() {
        for (String kind : dao.legacyLists(server, user)) {
            if (dao.list(server, user, kind) == null) {
                try {
                    JSONObject value = new JSONObject(db.chatCacheDao().load(server, user, kind));
                    List<Person> people = Json.list(value.getJSONArray("items"), item -> new Person(item, direction(kind)));
                    write(kind, new Snapshot(people, Json.nullable(value, "nextCursor"), value.getLong("savedAt")));
                } catch (JSONException | IllegalArgumentException malformed) {
                    Log.w("PeopleCache", "Ignoring malformed legacy list");
                }
            }
            db.chatCacheDao().remove(server, user, kind);
        }
    }

    private <T> void read(Supplier<T> query, Consumer<T> callback) {
        db.getTransactionExecutor().execute(() -> {
            if (epoch != sessions.identityEpoch()) return;
            T result;
            try {
                result = db.runInTransaction(() -> {
                    importLegacy();
                    return query.get();
                });
            } catch (SQLiteException | IllegalArgumentException invalid) {
                result = null;
            }
            T saved = result;
            main.post(() -> {
                if (epoch == sessions.identityEpoch()) callback.accept(saved);
            });
        });
    }

    private static Person person(CachedPersonEntity row) {
        String relationship = FRIENDS.equals(row.kind) ? "FRIENDS" : INCOMING.equals(row.kind) ? "INCOMING"
                : OUTGOING.equals(row.kind) ? "OUTGOING" : null;
        return new Person(row.peerId, row.displayName, row.username, row.bio, row.avatarAttachmentId,
                row.requestId, direction(row.kind), relationship);
    }

    public void load(String kind, Consumer<Snapshot> callback) {
        read(() -> {
            PeopleListEntity list = dao.list(server, user, kind);
            if (list == null) return null;
            List<Person> people = new ArrayList<>();
            for (CachedPersonEntity row : dao.people(server, user, kind)) people.add(person(row));
            return new Snapshot(people, list.nextCursor, list.savedAt);
        }, callback);
    }

    public void search(String query, Consumer<List<Person>> callback) {
        read(() -> {
            String username = query.startsWith("@") ? query.substring(1) : query;
            LinkedHashMap<String, Person> matches = new LinkedHashMap<>();
            for (CachedPersonEntity row : dao.search(server, user, username)) matches.put(row.peerId, person(row));
            return new ArrayList<>(matches.values());
        }, callback);
    }

    public void profile(String peer, Consumer<JSONObject> callback) {
        read(() -> {
            CachedPersonEntity row = dao.profile(server, user, peer);
            // Only public directory fields can be shown without rechecking access.
            if (row == null || BLOCKS.equals(row.kind)) return null;
            return Json.object("id", row.peerId, "displayName", row.displayName, "username", row.username,
                    "bio", null, "avatarAttachmentId", null);
        }, callback);
    }

    private CachedPersonEntity row(String kind, Person p, long position) {
        return new CachedPersonEntity(server, user, kind, p.id, position, direction(kind) == null ? null : p.requestId,
                p.name, p.username, BLOCKS.equals(kind) ? null : p.bio, BLOCKS.equals(kind) ? null : p.avatar);
    }

    private void write(String kind, Snapshot snapshot) {
        dao.removeList(server, user, kind);
        dao.saveList(new PeopleListEntity(server, user, kind, snapshot.next, snapshot.savedAt));
        List<CachedPersonEntity> rows = new ArrayList<>();
        for (Person p : snapshot.people) rows.add(row(kind, p, rows.size()));
        dao.savePeople(rows);
    }

    private void transaction(Runnable change) {
        db.getTransactionExecutor().execute(() -> {
            if (epoch != sessions.identityEpoch()) return;
            try {
                db.runInTransaction(() -> {
                    importLegacy();
                    change.run();
                });
            } catch (SQLiteException failure) { Log.w("PeopleCache", "Could not save contacts"); }
        });
    }

    public void save(String kind, Snapshot snapshot) {
        transaction(() -> write(kind, snapshot));
    }

    // A single change doesn't make the rest of the list fresh.
    private void prepend(String kind, Person p) {
        if (dao.list(server, user, kind) == null) dao.saveList(new PeopleListEntity(server, user, kind, null, 0));
        dao.savePeople(Collections.singletonList(row(kind, p, dao.beforeFirst(server, user, kind))));
    }

    public void changed(String action, Person person) {
        transaction(() -> {
            switch (action) {
                case "ACCEPT":
                    prepend(FRIENDS, person);
                    dao.remove(server, user, INCOMING, person.id);
                    break;
                case "REJECT": dao.remove(server, user, INCOMING, person.id); break;
                case "SEND": prepend(OUTGOING, person); break;
                case "CANCEL": dao.remove(server, user, OUTGOING, person.id); break;
                case "REMOVE": dao.remove(server, user, FRIENDS, person.id); break;
                case "BLOCK":
                    dao.removeProfile(server, user, person.id);
                    prepend(BLOCKS, person);
                    break;
                case "UNBLOCK": dao.remove(server, user, BLOCKS, person.id); break;
            }
        });
    }

    public void updateProfile(Person person) {
        transaction(() -> dao.updateProfile(server, user, person.id, person.name, person.username, person.bio, person.avatar));
    }

    public void removeProfile(String peer) {
        transaction(() -> dao.removeProfile(server, user, peer));
    }

    public void invalidate(String kind) {
        transaction(() -> dao.removeList(server, user, kind));
    }
}
