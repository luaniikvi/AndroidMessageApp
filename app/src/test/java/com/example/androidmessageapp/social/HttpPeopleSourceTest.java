package com.example.androidmessageapp.social;

import com.example.androidmessageapp.feature.groups.data.HttpPeopleSource;
import com.example.androidmessageapp.feature.social.data.Json;
import com.example.androidmessageapp.feature.social.data.SocialApi;
import com.example.androidmessageapp.feature.social.model.Page;
import com.example.androidmessageapp.feature.social.model.UserPublic;
import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.social.ApiConsumerContractTest.Capture;
import com.example.androidmessageapp.social.ApiConsumerContractTest.Queue;
import com.example.androidmessageapp.social.ApiConsumerContractTest.Wire;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class HttpPeopleSourceTest {
    @Test public void encodedSearchAndOpaqueCursorRemainQueryValues() throws Exception {
        Wire wire = new Wire();
        try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
            Capture<Page<UserPublic>> result = new Capture<>();
            new HttpPeopleSource(api).search("Lan & An", "opaque/+==&q=other", result);
            HttpTransport.Request request = wire.requests.get(0);
            assertEquals("GET", request.method); assertNull(request.jsonBody);
            assertEquals("/api/v1/users?q=Lan+%26+An&limit=30&cursor=opaque%2F%2B%3D%3D%26q%3Dother", request.path);
            JSONObject user = user();
            wire.success(0, page(user, "next/+=="));
            assertEquals(1, result.successes);
            assertEquals(Fixtures.id(1), result.value.items.get(0).id);
            assertEquals("Nguyễn Lan", result.value.items.get(0).displayName);
            assertNull(result.value.items.get(0).avatarAttachmentId);
            assertNull(result.value.items.get(0).bio);
            assertEquals("next/+==", result.value.nextCursor);
        }
    }

    @Test public void emptySearchAndFinalPageAreValid() throws Exception {
        Wire wire = new Wire();
        try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
            Capture<Page<UserPublic>> result = new Capture<>();
            new HttpPeopleSource(api).search("", null, result);
            assertEquals("/api/v1/users?q=&limit=30", wire.requests.get(0).path);
            wire.success(0, page(null, null));
            assertTrue(result.value.items.isEmpty()); assertNull(result.value.nextCursor);
        }
    }

    @Test public void malformedUserOrCursorFailsTheWholePage() throws Exception {
        JSONObject badId = user().put("id", "not-a-user-id");
        JSONObject missingNullable = user(); missingNullable.remove("avatarAttachmentId");
        for (JSONObject data : new JSONObject[] {page(badId, null), page(missingNullable, null),
                page(user(), null).put("nextCursor", 5)}) {
            Wire wire = new Wire();
            try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
                Capture<Page<UserPublic>> result = new Capture<>();
                new HttpPeopleSource(api).search("Lan", null, result); wire.success(0, data);
                assertEquals(0, result.successes); assertEquals("INVALID_RESPONSE", result.error.code);
            }
        }
    }

    @Test public void permissionAndTransportFailuresStayVisibleWithoutRetry() {
        for (String code : new String[] {"SESSION_REVOKED", "ACCESS_DENIED", "NETWORK_ERROR"}) {
            Wire wire = new Wire();
            try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
                Capture<Page<UserPublic>> result = new Capture<>();
                new HttpPeopleSource(api).search("Lan", null, result);
                if (code.equals("NETWORK_ERROR")) wire.callbacks.get(0).onError(new ApiError(code, 0, null));
                else wire.fail(0, code, 403);
                assertEquals(0, result.successes); assertEquals(code, result.error.code);
                assertEquals(1, wire.requests.size());
            }
        }
    }

    @Test public void cancellingOnePickerKeepsOtherPickerSearchAlive() throws Exception {
        Wire wire = new Wire();
        try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
            HttpPeopleSource source = new HttpPeopleSource(api);
            Capture<Page<UserPublic>> cancelled = new Capture<>(), active = new Capture<>();
            Subscription first = source.search("Lan", null, cancelled);
            source.search("Lan", null, active); first.close();
            assertEquals(1, wire.requests.size()); assertEquals(0, wire.cancelled);
            wire.success(0, page(user(), null));
            assertEquals(0, cancelled.successes); assertEquals(1, active.successes);
        }
    }

    @Test public void sessionApiCloseSuppressesQueuedAndLateSearchResults() throws Exception {
        Wire wire = new Wire(); Queue delivery = new Queue();
        SocialApi api = new SocialApi(wire, Runnable::run, delivery);
        HttpPeopleSource source = new HttpPeopleSource(api);
        Capture<Page<UserPublic>> queued = new Capture<>(), late = new Capture<>();
        source.search("Lan", null, queued); wire.success(0, page(user(), null));
        source.search("An", null, late); api.close();
        assertEquals(1, wire.cancelled);
        wire.success(1, page(user(), null)); delivery.drain();
        assertEquals(0, queued.successes); assertEquals(0, late.successes);
        assertNull(queued.error); assertNull(late.error);
    }

    @Test public void queryLimitCountsCodePointsBeforeNetwork() {
        Wire wire = new Wire();
        try (SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run)) {
            HttpPeopleSource source = new HttpPeopleSource(api);
            String q = new String(Character.toChars(0x1f600)).repeat(100);
            source.search(q, null, new Capture<>());
            assertThrows(IllegalArgumentException.class, () -> source.search(q + "a", null, new Capture<>()));
            assertEquals(1, wire.requests.size());
        }
    }

    private static JSONObject user() {
        return Json.object("id", Fixtures.id(1), "displayName", "Nguyễn Lan", "bio", null, "avatarAttachmentId", null);
    }
    private static JSONObject page(JSONObject user, String cursor) {
        return Json.object("items", user == null ? new JSONArray() : new JSONArray().put(user), "nextCursor", cursor);
    }
}
