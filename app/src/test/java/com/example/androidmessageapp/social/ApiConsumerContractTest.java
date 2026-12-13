package com.example.androidmessageapp.social;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.data.social.*;
import com.example.androidmessageapp.data.social.model.*;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.feature.conversations.groups.data.GroupRepository;
import com.example.androidmessageapp.feature.conversations.polls.data.PollRepository;
import com.example.androidmessageapp.feature.calls.data.CallRepository;
import com.example.androidmessageapp.feature.calls.model.Call;
import java.util.*;
import java.util.concurrent.Executor;

public class ApiConsumerContractTest {
    @Test public void entityReadsRejectAResponseForAnotherEntity() throws Exception {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); JSONObject f = Fixtures.load();
        Capture<Conversation> conversation = new Capture<>(); new ConversationRepository(api).get(Fixtures.id(999), conversation);
        wire.success(0, f.getJSONArray("conversations").getJSONObject(0)); assertEquals("INVALID_RESPONSE", conversation.error.code);
        Capture<Poll> poll = new Capture<>(); new PollRepository(api).get(Fixtures.id(999), poll);
        wire.success(1, f.getJSONArray("polls").getJSONObject(0)); assertEquals("INVALID_RESPONSE", poll.error.code);
        Capture<Call> call = new Capture<>(); new CallRepository(api).get(Fixtures.id(999), call);
        wire.success(2, f.getJSONArray("calls").getJSONObject(0)); assertEquals("INVALID_RESPONSE", call.error.code); api.close();
    }
    static final class Capture<T> implements Callback<T> { T value; ApiError error; int successes; public void onSuccess(T value) { this.value = value; successes++; } public void onError(ApiError e) { error = e; } }
    static final class Wire implements HttpTransport {
        final List<Request> requests = new ArrayList<>(); final List<Callback<Response>> callbacks = new ArrayList<>(); int cancelled;
        public Subscription execute(Request r, SessionPolicy policy, Callback<Response> cb) { assertEquals(SessionPolicy.AUTHENTICATED, policy); requests.add(r); callbacks.add(cb); return () -> cancelled++; }
        void success(int index, Object value) { callbacks.get(index).onSuccess(new Response(200, Json.object("data", value, "requestId", "req-test").toString())); }
        void fail(int index, String code, int http) { callbacks.get(index).onSuccess(new Response(http, Json.object("error", Json.object("code", code, "message", "Bất kỳ nội dung", "fields", null), "requestId", "req-test").toString())); }
    }
    static final class Queue implements Executor { final ArrayDeque<Runnable> queue = new ArrayDeque<>(); public void execute(Runnable r) { queue.add(r); } void drain() { while (!queue.isEmpty()) queue.remove().run(); } }
    @Test public void concurrentGetsShareRequestAndCancelIndependently() throws Exception {
        Wire wire = new Wire(); Queue worker = new Queue(), ui = new Queue(); SocialApi api = new SocialApi(wire, worker, ui); ConversationRepository repo = new ConversationRepository(api);
        Capture<Conversation> a = new Capture<>(), b = new Capture<>(); Subscription first = repo.get(Fixtures.id(100), a); repo.get(Fixtures.id(100), b); worker.drain(); assertEquals(1, wire.requests.size());
        first.close(); wire.success(0, Fixtures.load().getJSONArray("conversations").getJSONObject(0)); worker.drain(); ui.drain(); assertNull(a.value); assertNotNull(b.value); api.close();
    }
    @Test public void cancelledAndClosedRequestsSuppressLateCallbacks() throws Exception {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); Capture<Conversation> c = new Capture<>(); ConversationRepository repo = new ConversationRepository(api); Subscription request = repo.get(Fixtures.id(100), c); request.close(); wire.success(0, Fixtures.load().getJSONArray("conversations").getJSONObject(0)); assertEquals(0, c.successes);
        repo.get(Fixtures.id(100), c); api.close(); wire.success(1, Fixtures.load().getJSONArray("conversations").getJSONObject(0)); assertEquals(0, c.successes);
    }
    @Test public void serverErrorUsesCodeAndDoesNotRetryMutation() {
        for (String code : Arrays.asList("POLL_CLOSED", "USER_BUSY", "CALL_TAKEN", "ACCESS_DENIED", "SESSION_REVOKED", "RATE_LIMITED")) {
            Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); Capture<Call> callback = new Capture<>(); new CallRepository(api).create(Fixtures.id(101), "AUDIO", Fixtures.id(700), callback); wire.fail(0, code, 409); assertEquals(code, callback.error.code); assertEquals(1, wire.requests.size()); api.close();
        }
    }
    @Test public void malformedEnvelopeAndMissingFieldsFailClosed() {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); Capture<Conversation> callback = new Capture<>(); new ConversationRepository(api).get(Fixtures.id(100), callback); wire.success(0, Json.object("id", Fixtures.id(100))); assertEquals("INVALID_RESPONSE", callback.error.code); api.close();
    }
    @Test public void conversationQueryEncodesOpaqueCursorAndDoesNotUseOffset() {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); new ConversationRepository(api).list("nhóm học", true, "opaque/+==", new Capture<Page<Conversation>>()); String path = wire.requests.get(0).path;
        assertTrue(path.startsWith("/api/v1/conversations?q=")); assertTrue(path.contains("includeHidden=true")); assertTrue(path.contains("cursor=opaque%2F%2B%3D%3D")); assertFalse(path.contains("offset")); assertNull(wire.requests.get(0).jsonBody); api.close();
    }
    @Test public void groupRetryUsesSameIdAndDoesNotDeclareActor() throws Exception {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); GroupRepository groups = new GroupRepository(api, Fixtures.id(1)); Capture<Conversation> first = new Capture<>(); String key = Fixtures.id(700);
        groups.create("Nhóm đồ án", Collections.singletonList(Fixtures.id(2)), key, first); wire.callbacks.get(0).onError(new ApiError("TIMEOUT", 0, null));
        // Simulates server commit before the lost response. The retry returns that same entity.
        Capture<Conversation> retry = new Capture<>(); groups.create("Nhóm đồ án", Collections.singletonList(Fixtures.id(2)), key, retry); wire.success(1, Fixtures.load().getJSONArray("conversations").getJSONObject(0));
        assertEquals(wire.requests.get(0).jsonBody, wire.requests.get(1).jsonBody); JSONObject body = new JSONObject(wire.requests.get(0).jsonBody); assertEquals(3, body.length()); assertEquals(key, body.getString("clientRequestId")); assertFalse(body.has("actorId")); assertFalse(body.has("userId")); assertEquals(Fixtures.id(100), retry.value.id); api.close();
    }
    @Test public void pollCreateDoesNotSendMessageFromN5OrActorFields() throws Exception {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); new PollRepository(api).create(Fixtures.id(100), "Họp lúc nào?", Arrays.asList("Tối nay", "Ngày mai"), Fixtures.id(701), new Capture<Poll>());
        HttpTransport.Request r = wire.requests.get(0); assertEquals("POST", r.method); assertEquals("/api/v1/conversations/" + Fixtures.id(100) + "/polls", r.path); JSONObject body = new JSONObject(r.jsonBody); assertEquals(3, body.length()); assertTrue(body.has("clientMessageId")); assertFalse(body.has("senderId")); api.close();
    }
    @Test public void callControlUsesExactLifecycleEndpointsAndNullEnvelope() {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); CallRepository calls = new CallRepository(api); calls.action(Fixtures.id(300), "accept", null, new Capture<Call>()); assertEquals("{}", wire.requests.get(0).jsonBody); assertTrue(wire.requests.get(0).path.endsWith("/accept"));
        Capture<Void> result = new Capture<>(); new GroupRepository(api, Fixtures.id(1)).remove(Fixtures.id(100), Fixtures.id(3), result); wire.success(1, null); assertEquals(1, result.successes); assertNull(result.value); assertEquals("DELETE", wire.requests.get(1).method); api.close();
    }
    @Test public void rateLimitHonorsRetryAfterWithoutAnotherNetworkRequest() {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); CallRepository calls = new CallRepository(api); Capture<Call> first = new Capture<>();
        calls.get(Fixtures.id(300), first); wire.callbacks.get(0).onSuccess(new HttpTransport.Response(429, Json.object("error", Json.object("code", "RATE_LIMITED", "message", "Chờ", "fields", null), "requestId", "req-limit").toString(), Collections.singletonMap("Retry-After", "30")));
        assertEquals(30000, first.error.retryAfterMillis); Capture<Call> retry = new Capture<>(); calls.get(Fixtures.id(300), retry); assertEquals(1, wire.requests.size()); assertEquals("RATE_LIMITED", retry.error.code); assertTrue(retry.error.retryAfterMillis > 0); api.close();
    }
    @Test public void nullSuccessEnvelopeRejectsObjectOrMissingData() {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run);
        GroupRepository groups = new GroupRepository(api, Fixtures.id(1));
        Capture<Void> object = new Capture<>(); groups.leave(Fixtures.id(100), object); wire.success(0, Json.object());
        assertEquals("INVALID_RESPONSE", object.error.code); assertEquals(0, object.successes);
        Capture<Void> missing = new Capture<>(); groups.remove(Fixtures.id(100), Fixtures.id(3), missing);
        wire.callbacks.get(1).onSuccess(new HttpTransport.Response(200, Json.object("requestId", "req-empty").toString()));
        assertEquals("INVALID_RESPONSE", missing.error.code); api.close();
    }
    @Test public void membershipMutationsRequireMemberObjectsInResponse() throws Exception {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run);
        GroupRepository groups = new GroupRepository(api, Fixtures.id(1));
        Capture<Void> added = new Capture<>(); groups.add(Fixtures.id(100), Collections.singletonList(Fixtures.id(2)), added);
        wire.success(0, Json.object("members", Fixtures.load().getJSONObject("members").getJSONArray(Fixtures.id(100)))); assertEquals(1, added.successes);
        Capture<Void> invalid = new Capture<>(); groups.transfer(Fixtures.id(100), Fixtures.id(2), invalid); wire.success(1, null);
        assertEquals("INVALID_RESPONSE", invalid.error.code);
        Capture<Void> transferred = new Capture<>(); groups.transfer(Fixtures.id(100), Fixtures.id(2), transferred);
        wire.success(2, Json.object("members", Fixtures.load().getJSONObject("members").getJSONArray(Fixtures.id(100)))); assertEquals(1, transferred.successes); api.close();
    }
    @Test public void duplicateTransportCallbacksAreDeliveredOnlyOnce() throws Exception {
        Wire wire = new Wire(); SocialApi api = new SocialApi(wire, Runnable::run, Runnable::run); Capture<Conversation> result = new Capture<>();
        new ConversationRepository(api).get(Fixtures.id(100), result);
        wire.success(0, Fixtures.load().getJSONArray("conversations").getJSONObject(0));
        wire.success(0, Fixtures.load().getJSONArray("conversations").getJSONObject(0)); wire.fail(0, "ACCESS_DENIED", 403);
        assertEquals(1, result.successes); assertNull(result.error); api.close();
    }
    @Test public void lateDecodeAfterSessionClosesCannotCrashShutdownExecutor() throws Exception {
        Wire wire = new Wire(); SocialApi[] api = new SocialApi[1]; int[] executions = {0};
        Executor worker = task -> { if (++executions[0] == 1) task.run(); else { api[0].close(); throw new java.util.concurrent.RejectedExecutionException("Session shutdown"); } };
        api[0] = new SocialApi(wire, worker, Runnable::run); Capture<Conversation> result = new Capture<>();
        new ConversationRepository(api[0]).get(Fixtures.id(100), result); wire.success(0, Fixtures.load().getJSONArray("conversations").getJSONObject(0));
        assertEquals(0, result.successes); assertNull(result.error);
    }
}
