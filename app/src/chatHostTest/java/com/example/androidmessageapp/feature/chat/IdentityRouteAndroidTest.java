package com.example.androidmessageapp.feature.chat;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.network.ApiFailure;
import com.example.androidmessageapp.data.social.Json;
import android.widget.RadioGroup;
import java.util.UUID;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONObject;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.identity.ui.IdentityFragment;
import com.example.androidmessageapp.feature.identity.IdentityRoute;
import com.example.androidmessageapp.feature.identity.IdentityRouteActivity;
import org.junit.Test;
import static org.junit.Assert.*;

/** Real route Activity with explicitly offline session/network fixtures. */
public class IdentityRouteAndroidTest {
    private final android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    private ChatHostTestApplication prepare(boolean authenticated) {
        ChatHostTestApplication app = (ChatHostTestApplication) instrumentation.getTargetContext().getApplicationContext();
        instrumentation.runOnMainSync(() -> {
            try { app.prepareIdentity(authenticated); } catch (Exception failure) { throw new AssertionError(failure); }
        });
        return app;
    }

    @Test public void authRecreationRetainsFormAndDelegatesCompletion() {
        ChatHostTestApplication app = prepare(false);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Auth, null)))) {
            scenario.onActivity(activity -> {
                assertEquals("login", fragment(activity).requireArguments().getString("screen"));
                ((android.widget.EditText) activity.findViewById(com.example.androidmessageapp.R.id.input0))
                        .setText("synthetic@example.test");
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                assertEquals("synthetic@example.test", ((android.widget.EditText) activity.findViewById(
                        com.example.androidmessageapp.R.id.input0)).getText().toString());
                activity.authenticated();
                assertEquals(1, app.authenticatedCount);
                assertTrue(activity.isFinishing());
            });
        }
    }

    @Test public void profileAndPeopleUseBackendScreensAndShowConnectionFailure() {
        ChatHostTestApplication app = prepare(true);
        String peer = java.util.UUID.randomUUID().toString();
        for (Route route : new Route[] { Route.of(Route.Name.Profile, app.sessionStore().userId()),
                Route.of(Route.Name.Profile, peer),
                Route.of(Route.Name.People, null) }) {
            try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(IdentityRoute.intent(app, route))) {
                await(scenario, activity -> activity.findViewById(R.id.retry).isShown());
                scenario.onActivity(activity -> {
                    assertEquals(route.name == Route.Name.People ? "friends" : route.id.equals(peer) ? "profile" : "self",
                            fragment(activity).requireArguments().getString("screen"));
                    assertEquals(android.view.View.VISIBLE,
                            activity.findViewById(com.example.androidmessageapp.R.id.retry).getVisibility());
                });
            }
        }
        assertEquals(java.util.Arrays.asList("GET me", "GET users/" + peer, "GET friends?limit=30"), app.identityRequests);
    }

    private void await(ActivityScenario<IdentityRouteActivity> scenario, Predicate<IdentityRouteActivity> ready) {
        boolean[] done = {false};
        long end = android.os.SystemClock.uptimeMillis() + 5000;
        while (android.os.SystemClock.uptimeMillis() < end) {
            scenario.onActivity(activity -> done[0] = ready.test(activity));
            if (done[0]) return;
            android.os.SystemClock.sleep(30);
        }
        fail("Timed out waiting for the identity screen");
    }

    private static View first(IdentityRouteActivity activity) {
        return ((RecyclerView) activity.findViewById(R.id.list)).getChildAt(0);
    }

    private static boolean firstName(IdentityRouteActivity activity, String name) {
        View row = first(activity);
        return row != null && name.contentEquals(((TextView) row.findViewById(R.id.name)).getText());
    }

    private static void tab(IdentityRouteActivity activity, int index) {
        ((RadioGroup) activity.findViewById(R.id.friendTabs)).getChildAt(index).performClick();
    }

    private static JSONObject person(String name) {
        return Json.object("id", UUID.randomUUID().toString(), "displayName", name, "username", name.toLowerCase(java.util.Locale.ROOT));
    }

    @Test public void privateAndBlockedProfilesExposeOnlyAllowedActions() {
        ChatHostTestApplication app = prepare(true);
        String peer = UUID.randomUUID().toString();
        for (boolean blocked : new boolean[]{false, true}) {
            app.identityBackend = (method, path, body, auth, callback) -> {
                assertEquals("users/" + peer, path);
                callback.complete(Json.object("id", peer, "displayName", "Alice", "username", "alice",
                        "avatarAttachmentId", null, "bio", null, "profileVisible", false,
                        "blocked", blocked, "blockedByMe", blocked), null);
                return () -> {};
            };
            try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                    IdentityRoute.intent(app, Route.of(Route.Name.Profile, peer)))) {
                await(scenario, a -> a.findViewById(R.id.detail).isShown());
                scenario.onActivity(a -> {
                    assertEquals(a.getString(blocked ? R.string.id_blocked_peer : R.string.id_private_peer),
                            ((TextView) a.findViewById(R.id.detail)).getText().toString());
                    android.view.ViewGroup actions = a.findViewById(R.id.actions);
                    assertEquals(blocked ? 1 : 3, actions.getChildCount());
                    if (blocked) assertEquals(a.getString(R.string.id_unblock),
                            ((TextView) actions.getChildAt(0)).getText().toString());
                });
            }
        }
    }

    @Test public void peerBlockCannotBeUndoneFromMyProfileActionsEvenAfterRotation() {
        ChatHostTestApplication app = prepare(true);
        String peer = UUID.randomUUID().toString();
        app.avatarBackend = (id, callback) -> { throw new AssertionError("Blocked avatar requested"); };
        app.identityBackend = (method, path, body, auth, callback) -> {
            assertEquals("GET", method);
            assertEquals("users/" + peer, path);
            callback.complete(Json.object("id", peer, "displayName", "Mai", "blocked", true,
                    "blockedByMe", false, "profileVisible", true, "bio", "must not appear",
                    "avatarAttachmentId", UUID.randomUUID().toString()), null);
            return () -> {};
        };
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Profile, peer)))) {
            for (int pass = 0; pass < 2; pass++) {
                if (pass == 1) scenario.recreate();
                await(scenario, a -> a.getString(R.string.id_no_profile)
                        .contentEquals(((TextView) a.findViewById(R.id.detail)).getText()));
                scenario.onActivity(a -> {
                    android.view.ViewGroup actions = a.findViewById(R.id.actions);
                    assertEquals(0, actions.getChildCount());
                    assertFalse(a.findViewById(R.id.avatar).isShown());
                });
            }
        }
    }

    @Test public void friendRemovingPhotoClearsAlreadyRenderedBitmap() {
        ChatHostTestApplication app = prepare(true);
        String peer = UUID.randomUUID().toString();
        String photo = UUID.randomUUID().toString();
        boolean[] removed = {false};
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888);
        app.avatarBackend = (id, callback) -> {
            assertEquals(photo, id);
            callback.complete(bitmap, null);
            return () -> {};
        };
        app.identityBackend = (method, path, body, auth, callback) -> {
            JSONObject friend = Json.object("id", peer, "displayName", "Mai", "profileVisible", true,
                    "avatarAttachmentId", removed[0] ? null : photo);
            callback.complete(Json.object("items", new JSONArray().put(friend), "nextCursor", null), null);
            return () -> {};
        };
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.People, null)))) {
            await(scenario, a -> firstName(a, "Mai") && first(a).findViewById(R.id.personAvatar).isShown());
            scenario.onActivity(a -> {
                assertNotNull(((android.widget.ImageView) first(a).findViewById(R.id.personAvatar)).getDrawable());
                removed[0] = true;
                tab(a, 0);
            });
            await(scenario, a -> firstName(a, "Mai") && first(a).findViewById(R.id.initial).isShown()
                    && !((RecyclerView) a.findViewById(R.id.list)).isAnimating());
            scenario.onActivity(a -> assertNull(((android.widget.ImageView)
                    first(a).findViewById(R.id.personAvatar)).getDrawable()));
        }
    }

    @Test public void avatarPatchPreservesUnsavedProfileFields() {
        ChatHostTestApplication app = prepare(true);
        String avatar = UUID.randomUUID().toString();
        app.identityBackend = (method, path, body, auth, callback) -> {
            assertEquals("me", path);
            boolean patch = method.equals("PATCH");
            if (patch) assertEquals(avatar, body.optString("avatarAttachmentId"));
            callback.complete(Json.object("id", app.sessionStore().userId(), "displayName", "Stored",
                    "bio", "Old", "username", "stored", "avatarAttachmentId", patch ? avatar : null), null);
            return () -> {};
        };
        app.avatarBackend = (id, callback) -> {
            assertEquals(avatar, id);
            callback.complete(android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888), null);
            return () -> {};
        };
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Profile, app.sessionStore().userId())))) {
            scenario.onActivity(a -> {
                TextView name = a.findViewById(R.id.input0), bio = a.findViewById(R.id.input1);
                assertEquals("Stored", name.getText().toString());
                name.setText("Draft");
                bio.setText("New bio");
                new androidx.lifecycle.ViewModelProvider(fragment(a))
                        .get(com.example.androidmessageapp.feature.identity.ui.IdentityViewModel.class)
                        .submit("PATCH", "me", Json.object("avatarAttachmentId", avatar), true, false);
                assertNotNull(((android.widget.ImageView) a.findViewById(R.id.avatar)).getDrawable());
                assertEquals("Draft", name.getText().toString());
                assertEquals("New bio", bio.getText().toString());
            });
        }
    }

    @Test public void friendAvatarRetriesRefreshAndRejectsLateOrPrivateImage() {
        ChatHostTestApplication app = prepare(true);
        String peer = UUID.randomUUID().toString();
        String[] attachment = { UUID.randomUUID().toString() };
        boolean[] visible = {true};
        java.util.List<com.example.androidmessageapp.core.network.Api.Callback> downloads = new java.util.ArrayList<>();
        app.avatarBackend = (id, callback) -> {
            assertEquals(attachment[0], id);
            downloads.add(callback);
            return () -> {};
        };
        app.identityBackend = (method, path, body, auth, callback) -> {
            JSONObject friend = Json.object("id", peer, "displayName", "Alice", "profileVisible", visible[0],
                    "avatarAttachmentId", attachment[0]);
            callback.complete(Json.object("items", new JSONArray().put(friend), "nextCursor", null), null);
            return () -> {};
        };
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(5, 5, android.graphics.Bitmap.Config.ARGB_8888);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.People, null)))) {
            await(scenario, a -> downloads.size() == 1 && firstName(a, "Alice"));
            scenario.onActivity(a -> {
                downloads.get(0).complete(null, new ApiFailure("NETWORK"));
                assertTrue(first(a).findViewById(R.id.initial).isShown());
                tab(a, 0);
            });
            await(scenario, a -> downloads.size() == 2);
            scenario.onActivity(a -> {
                downloads.get(1).complete(bitmap, null);
                assertTrue(first(a).findViewById(R.id.personAvatar).isShown());
                assertFalse(first(a).findViewById(R.id.initial).isShown());
                attachment[0] = UUID.randomUUID().toString();
                tab(a, 0);
            });
            await(scenario, a -> downloads.size() == 3 && first(a).findViewById(R.id.initial).isShown());
            scenario.onActivity(a -> {
                visible[0] = false;
                tab(a, 0);
            });
            await(scenario, a -> {
                RecyclerView list = a.findViewById(R.id.list);
                Object row = ((androidx.recyclerview.widget.ListAdapter<?, ?>) list.getAdapter()).getCurrentList().get(0);
                return ((com.example.androidmessageapp.feature.identity.model.Person) row).avatar == null && !list.isAnimating();
            });
            scenario.onActivity(a -> {
                downloads.get(2).complete(bitmap, null);
                assertEquals(3, downloads.size());
                assertTrue(first(a).findViewById(R.id.initial).isShown());
                assertNull(((android.widget.ImageView) first(a).findViewById(R.id.personAvatar)).getDrawable());
            });
        }
    }

    @Test public void friendsSearchRequestsAndOfflineReopen() {
        ChatHostTestApplication app = prepare(true);
        JSONObject me = Json.object("id", app.sessionStore().userId(), "displayName", "Me");
        JSONObject alice = person("Alice"), bob = person("Bob"), carol = person("Carol");
        String acceptId = UUID.randomUUID().toString(), rejectId = UUID.randomUUID().toString();
        app.identityBackend = (method, path, body, auth, callback) -> {
            assertTrue(auth);
            Object result;
            if (path.equals("friends?limit=30")) {
                result = Json.object("items", new JSONArray(), "nextCursor", null);
            } else if (path.equals("users?q=%40alice&limit=30")) {
                result = Json.object("items", new JSONArray().put(me).put(alice), "nextCursor", null);
            } else if (path.equals("friend-requests")) {
                assertEquals("POST", method);
                assertEquals(alice.optString("id"), body.optString("targetUserId"));
                result = Json.object("id", UUID.randomUUID().toString(), "from", me, "to", alice, "status", "PENDING");
            } else if (path.equals("friend-requests?direction=incoming&status=PENDING&limit=30")) {
                result = Json.object("nextCursor", null, "items", new JSONArray()
                        .put(Json.object("id", UUID.randomUUID().toString(), "from", alice, "to", me, "status", "REJECTED"))
                        .put(Json.object("id", acceptId, "from", bob, "to", me, "status", "PENDING"))
                        .put(Json.object("id", rejectId, "from", carol, "to", me, "status", "PENDING")));
            } else {
                assertEquals("PUT", method);
                boolean accept = path.equals("friend-requests/" + acceptId);
                if (!accept) assertEquals("friend-requests/" + rejectId, path);
                assertEquals(accept ? "ACCEPT" : "REJECT", body.optString("action"));
                result = Json.object("id", accept ? acceptId : rejectId, "from", accept ? bob : carol, "to", me,
                        "status", accept ? "ACCEPTED" : "REJECTED");
            }
            callback.complete(result, null);
            return () -> { };
        };
        android.content.Intent intent = IdentityRoute.intent(app, Route.of(Route.Name.People, null));
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(intent)) {
            await(scenario, a -> a.findViewById(R.id.status).isShown());
            scenario.onActivity(a -> {
                RadioGroup tabs = a.findViewById(R.id.friendTabs);
                assertEquals(3, tabs.getChildCount());
                assertEquals(R.id.people_all, tabs.getCheckedRadioButtonId());
                tab(a, 1);
                ((TextView) a.findViewById(R.id.input0)).setText(" @alice ");
                a.findViewById(R.id.primary).performClick();
            });
            await(scenario, a -> firstName(a, "Alice"));
            scenario.onActivity(a -> first(a).findViewById(R.id.positive).performClick());
            await(scenario, a -> !first(a).findViewById(R.id.positive).isEnabled());
            scenario.onActivity(a -> tab(a, 2));
            await(scenario, a -> firstName(a, "Bob"));
            scenario.recreate();
            await(scenario, a -> firstName(a, "Bob"));
            scenario.onActivity(a -> first(a).findViewById(R.id.positive).performClick());
            await(scenario, a -> firstName(a, "Carol"));
            scenario.onActivity(a -> first(a).findViewById(R.id.reject).performClick());
            await(scenario, a -> a.getString(R.string.id_no_requests).contentEquals(((TextView) a.findViewById(R.id.status)).getText()));
        }
        app.identityRequests.clear();
        app.identityBackend = (method, path, body, auth, callback) -> {
            callback.complete(null, new ApiFailure("OFFLINE"));
            return () -> { };
        };
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(intent)) {
            await(scenario, a -> firstName(a, "Bob"));
            scenario.onActivity(a -> {
                assertTrue(app.identityRequests.isEmpty());
                tab(a, 0);
            });
            await(scenario, a -> a.findViewById(R.id.retry).isShown());
            scenario.onActivity(a -> {
                assertTrue(firstName(a, "Bob"));
                tab(a, 2);
            });
            await(scenario, a -> a.getString(R.string.id_no_requests).contentEquals(((TextView) a.findViewById(R.id.status)).getText()));
            assertEquals(java.util.Collections.singletonList("GET friends?limit=30"), app.identityRequests);
            scenario.onActivity(a -> {
                tab(a, 1);
                ((TextView) a.findViewById(R.id.input0)).setText("@ALI");
                a.findViewById(R.id.primary).performClick();
            });
            await(scenario, a -> firstName(a, "Alice") && a.findViewById(R.id.retry).isShown());
            scenario.onActivity(a -> {
                assertFalse(first(a).findViewById(R.id.positive).isEnabled());
                assertEquals(a.getString(R.string.id_sent), ((TextView) first(a).findViewById(R.id.positive)).getText().toString());
                assertEquals(a.getString(R.string.id_local_search), ((TextView) a.findViewById(R.id.status)).getText().toString());
            });
        }
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.Profile, bob.optString("id"))))) {
            await(scenario, a -> a.findViewById(R.id.retry).isShown());
            scenario.onActivity(a -> {
                assertEquals("Bob", ((TextView) a.findViewById(R.id.intro)).getText().toString());
                assertEquals("@bob", ((TextView) a.findViewById(R.id.detail)).getText().toString());
                assertEquals(0, ((android.view.ViewGroup) a.findViewById(R.id.actions)).getChildCount());
            });
        }
    }

    @Test public void cachedPagesStayWithTheirAccountAndLateResponsesCannotReplaceAnotherTab() {
        ChatHostTestApplication app = prepare(true);
        JSONObject alice = person("Alice"), bob = person("Bob");
        com.example.androidmessageapp.core.network.Api.Callback[] late = {null};
        app.identityBackend = (method, path, body, auth, callback) -> {
            if (path.equals("friends?limit=30")) {
                callback.complete(Json.object("items", new JSONArray().put(alice), "nextCursor", "next"), null);
            } else if (path.equals("friends?limit=30&cursor=next")) {
                callback.complete(Json.object("items", new JSONArray().put(bob), "nextCursor", null), null);
            } else {
                assertTrue(path.startsWith("friend-requests?direction=incoming"));
                late[0] = callback;
            }
            return () -> { };
        };
        android.content.Intent intent = IdentityRoute.intent(app, Route.of(Route.Name.People, null));
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(intent)) {
            await(scenario, a -> firstName(a, "Alice"));
            scenario.onActivity(a -> a.findViewById(R.id.more).performClick());
            await(scenario, a -> ((RecyclerView) a.findViewById(R.id.list)).getAdapter().getItemCount() == 2);
            scenario.onActivity(a -> tab(a, 2));
            await(scenario, a -> late[0] != null);
            scenario.onActivity(a -> {
                tab(a, 0);
                late[0].complete(null, new ApiFailure("OFFLINE"));
            });
            await(scenario, a -> firstName(a, "Alice"));
            scenario.onActivity(a -> {
                assertEquals(2, ((RecyclerView) a.findViewById(R.id.list)).getAdapter().getItemCount());
                assertFalse(a.findViewById(R.id.retry).isShown());
                assertEquals(3, app.identityRequests.size());
            });
        }
        prepare(true);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(intent)) {
            await(scenario, a -> a.findViewById(R.id.retry).isShown());
            scenario.onActivity(a -> assertNull(first(a)));
        }
    }

    @Test public void staleFriendsAppearBeforeNetworkAndFailedRejectionKeepsTheRequest() throws Exception {
        ChatHostTestApplication app = prepare(true);
        JSONObject bob = person("Bob"), me = Json.object("id", app.sessionStore().userId());
        com.example.androidmessageapp.feature.identity.data.PeopleCache cache =
                new com.example.androidmessageapp.feature.identity.data.PeopleCache(
                        com.example.androidmessageapp.data.local.AppDatabase.getInstance(app), app.sessionStore());
        cache.save("friends", new com.example.androidmessageapp.feature.identity.data.PeopleCache.Snapshot(
                java.util.Collections.singletonList(new com.example.androidmessageapp.feature.identity.model.Person(bob, null)), null, 0));
        app.identityBackend = (method, path, body, auth, callback) -> {
            if (path.startsWith("friends?")) return () -> { };
            if (path.contains("status=PENDING")) {
                callback.complete(null, new ApiFailure("VALIDATION_ERROR", 422, null, null));
            } else if (method.equals("GET")) {
                assertEquals("friend-requests?direction=incoming&limit=30", path);
                callback.complete(Json.object("nextCursor", null, "items", new JSONArray()
                        .put(Json.object("id", UUID.randomUUID().toString(), "from", bob, "to", me, "status", "PENDING"))), null);
            } else {
                assertEquals("REJECT", body.optString("action"));
                callback.complete(null, new ApiFailure("OFFLINE"));
            }
            return () -> { };
        };
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.People, null)))) {
            await(scenario, a -> firstName(a, "Bob") && a.findViewById(R.id.progress).isShown());
            scenario.onActivity(a -> tab(a, 2));
            await(scenario, a -> firstName(a, "Bob") && first(a).findViewById(R.id.reject).isShown());
            scenario.onActivity(a -> first(a).findViewById(R.id.reject).performClick());
            await(scenario, a -> a.findViewById(R.id.retry).isShown());
            scenario.onActivity(a -> assertTrue(firstName(a, "Bob")));
        }
    }

    @Test public void logoutFinishesProtectedHostAndUnauthenticatedLaunchIsRejected() throws Exception {
        ChatHostTestApplication app = prepare(true);
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.People, null)))) {
            java.util.concurrent.CountDownLatch destroyed = new java.util.concurrent.CountDownLatch(1);
            android.app.Application.ActivityLifecycleCallbacks callback = new android.app.Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityDestroyed(android.app.Activity activity) {
                    if (activity instanceof IdentityRouteActivity) destroyed.countDown();
                }
                @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
                @Override public void onActivityStarted(android.app.Activity a) { }
                @Override public void onActivityResumed(android.app.Activity a) { }
                @Override public void onActivityPaused(android.app.Activity a) { }
                @Override public void onActivityStopped(android.app.Activity a) { }
                @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            };
            app.registerActivityLifecycleCallbacks(callback);
            try {
                scenario.onActivity(IdentityRouteActivity::logout);
                assertTrue(destroyed.await(10, java.util.concurrent.TimeUnit.SECONDS));
                assertEquals(Lifecycle.State.DESTROYED, scenario.getState());
            } finally { app.unregisterActivityLifecycleCallbacks(callback); }
        }
        try (ActivityScenario<IdentityRouteActivity> rejected = ActivityScenario.launch(
                IdentityRoute.intent(app, Route.of(Route.Name.People, null)))) {
            assertEquals(Lifecycle.State.DESTROYED, rejected.getState());
        }
    }

    @Test public void entryUsesApplicationScopeAndRejectsForeignRoutes() {
        ChatHostTestApplication app = prepare(false);
        android.content.Intent[] launched = new android.content.Intent[1];
        android.content.Context application = new android.content.ContextWrapper(app) {
            @Override public android.content.Context getApplicationContext() { return this; }
            @Override public void startActivity(android.content.Intent intent) { launched[0] = intent; }
        };
        android.content.Context wrapper = new android.content.ContextWrapper(app) {
            @Override public android.content.Context getApplicationContext() { return application; }
            @Override public void startActivity(android.content.Intent intent) { fail("Activity context retained"); }
        };
        new IdentityRoute(wrapper).open(Route.of(Route.Name.Auth, null));
        assertEquals(IdentityRouteActivity.class.getName(), launched[0].getComponent().getClassName());
        assertTrue((launched[0].getFlags() & android.content.Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        // Wrong routes fail before starting an Activity.
        try { new IdentityRoute(wrapper).open(Route.of(Route.Name.Settings, null)); fail(); }
        catch (IllegalArgumentException expected) { }
        assertEquals(IdentityRouteActivity.class.getName(), IdentityRoute.intent(app,
                Route.of(Route.Name.Auth, null)).getComponent().getClassName());
    }

    private static IdentityFragment fragment(IdentityRouteActivity activity) {
        return (IdentityFragment) activity.getSupportFragmentManager().findFragmentById(
                com.example.androidmessageapp.R.id.identity_route_content);
    }
}
