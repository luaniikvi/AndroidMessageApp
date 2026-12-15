package com.example.androidmessageapp.data.local;

import android.content.Context;
import androidx.room.Room;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.BuildConfig;
import com.example.androidmessageapp.core.network.HostTestSession;
import com.example.androidmessageapp.core.network.SessionStore;
import com.example.androidmessageapp.data.local.entity.PeopleListEntity;
import com.example.androidmessageapp.data.social.Json;
import com.example.androidmessageapp.feature.identity.data.PeopleCache;
import com.example.androidmessageapp.feature.identity.model.Person;
import java.net.URI;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static com.example.androidmessageapp.feature.identity.data.PeopleCache.*;
import static org.junit.Assert.*;

public class PeopleCacheAndroidTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final String user = UUID.randomUUID().toString();
    private final URI endpoint = URI.create(BuildConfig.API_BASE_URL);
    private final String server = endpoint.getScheme() + "://" + endpoint.getRawAuthority();
    private SessionStore sessions;

    @org.junit.Before public void signIn() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try { sessions = HostTestSession.create(user); }
            catch (Exception failure) { throw new AssertionError(failure); }
        });
    }

    private static Snapshot load(PeopleCache cache, String kind) throws Exception {
        CompletableFuture<Snapshot> result = new CompletableFuture<>();
        cache.load(kind, result::complete);
        return result.get(10, TimeUnit.SECONDS);
    }

    private static JSONObject peer(String name) {
        return Json.object("id", UUID.randomUUID().toString(), "displayName", name, "username", name, "bio", "Bio");
    }

    @Test public void upgradeImportsV3ListsOnFirstEditAndKeepsOtherAccountsAndChat() throws Exception {
        String name = "people-upgrade-test.db";
        JSONObject alice = peer("Alice"), bob = peer("Bob"), carol = peer("Carol");
        String request = UUID.randomUUID().toString();
        JSONObject incoming = Json.object("id", request, "from", carol);
        String friends = Json.object("items", new JSONArray().put(bob).put(alice),
                "savedAt", 123, "nextCursor", "next").toString();
        String requests = Json.object("items", new JSONArray().put(incoming), "savedAt", 456, "nextCursor", null).toString();
        try (SupportSQLiteOpenHelper helper = LegacyCredentialMigrationAndroidTest.createDatabase(context, name, 3)) {
            SupportSQLiteDatabase db = helper.getWritableDatabase();
            String insert = "INSERT INTO chat_cache VALUES (?,?,?,?)";
            db.execSQL(insert, new Object[]{server, user, FRIENDS, friends});
            db.execSQL(insert, new Object[]{server, user, INCOMING, requests});
            db.execSQL(insert, new Object[]{server, user, OUTGOING, "invalid"});
            db.execSQL(insert, new Object[]{server, user, "inbox", "old chat"});
            db.execSQL(insert, new Object[]{server, "other", FRIENDS, friends});
        }
        try {
            AppDatabase db = Room.databaseBuilder(context, AppDatabase.class, name).build();
            try {
                PeopleCache cache = new PeopleCache(db, sessions);
                cache.changed("ACCEPT", new Person(incoming, "incoming"));
                Snapshot list = load(cache, FRIENDS);
                assertEquals(3, list.people.size());
                assertEquals("Carol", list.people.get(0).name);
                assertNull(list.people.get(0).requestId);
                assertEquals("Bob", list.people.get(1).name);
                assertEquals("Alice", list.people.get(2).name);
                assertEquals("next", list.next);
                assertEquals(123, list.savedAt);
                assertTrue(db.peopleCacheDao().legacyLists(server, user).isEmpty());
                assertEquals("old chat", db.chatCacheDao().load(server, user, "inbox"));
                assertEquals(friends, db.chatCacheDao().load(server, "other", FRIENDS));
            } finally { db.close(); }
            db = Room.databaseBuilder(context, AppDatabase.class, name).build();
            try {
                PeopleCache reopened = new PeopleCache(db, sessions);
                assertTrue(load(reopened, INCOMING).people.isEmpty());
                assertEquals(456, load(reopened, INCOMING).savedAt);
                assertEquals(3, load(reopened, FRIENDS).people.size());
                assertNull(load(reopened, OUTGOING));
            } finally { db.close(); }
        } finally { context.deleteDatabase(name); }
    }

    @Test public void pendingRequestsBlocksAndLogoutOnlyChangeTheCurrentAccount() throws Exception {
        AppDatabase db = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).build();
        try {
            PeopleCache cache = new PeopleCache(db, sessions);
            JSONObject alice = peer("Alice");
            Person friend = new Person(alice, null);
            Person outgoing = new Person(Json.object("id", UUID.randomUUID().toString(), "to", alice), "outgoing");
            cache.changed("SEND", outgoing);
            Snapshot sent = load(cache, OUTGOING);
            assertEquals(outgoing.requestId, sent.people.get(0).requestId);
            assertFalse(sent.fresh());
            cache.changed("CANCEL", outgoing);
            assertTrue(load(cache, OUTGOING).people.isEmpty());
            cache.save(FRIENDS, new Snapshot(Collections.singletonList(friend), null, System.currentTimeMillis()));
            cache.changed("BLOCK", friend);
            assertNull(load(cache, FRIENDS).people.get(0).bio);
            assertNull(load(cache, BLOCKS).people.get(0).bio);
            assertTrue(db.peopleCacheDao().search(server, user, "Alice").isEmpty());
            cache.changed("UNBLOCK", friend);
            assertTrue(load(cache, BLOCKS).people.isEmpty());
            assertEquals(1, db.peopleCacheDao().search(server, user, "alice").size());
            db.peopleCacheDao().saveList(new PeopleListEntity(server, "other", FRIENDS, null, 100));
            db.peopleCacheDao().saveList(new PeopleListEntity("https://other.test", user, FRIENDS, null, 100));
            db.chatCacheDao().clearAccount(server, user);
            assertNull(load(cache, FRIENDS));
            assertNull(db.peopleCacheDao().profile(server, user, friend.id));
            assertNotNull(db.peopleCacheDao().list(server, "other", FRIENDS));
            assertNotNull(db.peopleCacheDao().list("https://other.test", user, FRIENDS));
        } finally { db.close(); }
    }
}
