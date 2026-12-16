package com.example.androidmessageapp.feature.social.demo;

import android.os.Handler;
import android.os.Looper;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.conversations.groups.data.PeopleSource;
import com.example.androidmessageapp.data.social.rules.InputRules;
import com.example.androidmessageapp.data.social.Json;
import com.example.androidmessageapp.data.social.model.*;
import org.json.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Debug in-memory provider for Social only. It never opens a connection or changes the Room database. */
public final class FakeHttpTransport implements HttpTransport, PeopleSource, AutoCloseable {
    public static final String ACTOR = "00000000-0000-4000-8000-000000000001";
    private final Map<String, JSONObject> users = new LinkedHashMap<>(), conversations = new LinkedHashMap<>(), polls = new LinkedHashMap<>(), calls = new LinkedHashMap<>();
    private final Map<String, List<JSONObject>> members = new HashMap<>();
    private final Map<String, Entry> idempotency = new HashMap<>();
    private final Map<String, Snapshot> pages = new LinkedHashMap<>();
    private final FakeRealtimeClient realtime;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean closed;
    public FakeHttpTransport(JSONObject fixture, FakeRealtimeClient realtime) throws JSONException {
        this.realtime = realtime; load(fixture.getJSONArray("users"), users); load(fixture.getJSONArray("conversations"), conversations);
        load(fixture.getJSONArray("polls"), polls); load(fixture.getJSONArray("calls"), calls);
        JSONObject m = fixture.getJSONObject("members"); for (Iterator<String> keys = m.keys(); keys.hasNext();) { String key = keys.next(); members.put(key, objects(m.getJSONArray(key))); }
    }
    private static void load(JSONArray values, Map<String, JSONObject> target) throws JSONException { for (JSONObject item : objects(values)) target.put(item.getString("id"), item); }
    private static List<JSONObject> objects(JSONArray values) throws JSONException { List<JSONObject> result = new ArrayList<>(); for (int i = 0; i < values.length(); i++) result.add(values.getJSONObject(i)); return result; }
    private static JSONObject cloneJson(JSONObject value) throws JSONException { return new JSONObject(value.toString()); }
    @Override public Subscription execute(Request request, SessionPolicy policy, Callback<Response> callback) {
        AtomicBoolean cancelled = new AtomicBoolean();
        worker.execute(() -> {
            Response response;
            try { synchronized (this) { if (closed) return; response = dispatch(request); } }
            catch (Failure e) { response = new Response(e.status, Json.object("error", Json.object("code", e.code, "message", "Lỗi demo", "fields", null), "requestId", UUID.randomUUID().toString()).toString()); }
            catch (Exception e) { response = new Response(422, Json.object("error", Json.object("code", "VALIDATION_ERROR", "message", "Dữ liệu không hợp lệ", "fields", null), "requestId", UUID.randomUUID().toString()).toString()); }
            if (!cancelled.get()) callback.onSuccess(response);
        }); return () -> cancelled.set(true);
    }
    @Override public Subscription search(String q, String cursor, Callback<Page<UserPublic>> callback) {
        return execute(new Request("GET", "/api/v1/users?q=" + com.example.androidmessageapp.data.social.SocialApi.query(q) + (cursor == null ? "" : "&cursor=" + cursor), null), SessionPolicy.AUTHENTICATED, new Callback<Response>() {
            public void onSuccess(Response response) {
                try { JSONObject envelope = new JSONObject(response.body); Page<UserPublic> page = new Page<>(envelope.getJSONObject("data"), UserPublic::new); main.post(() -> { if (!closed) callback.onSuccess(page); }); }
                catch (Exception e) { main.post(() -> callback.onError(new ApiError("INVALID_RESPONSE", 0, null))); }
            }
            public void onError(ApiError error) { main.post(() -> callback.onError(error)); }
        });
    }
    private Response dispatch(Request request) throws Exception {
        URI uri = URI.create("https://social-demo.invalid" + request.path); String path = uri.getPath().substring("/api/v1".length());
        Map<String, String> query = new HashMap<>(); if (uri.getRawQuery() != null) for (String item : uri.getRawQuery().split("&")) { String[] kv = item.split("=", 2); query.put(kv[0], kv.length == 1 ? "" : URLDecoder.decode(kv[1], "UTF-8")); }
        JSONObject body = request.jsonBody == null ? Json.object() : new JSONObject(request.jsonBody);
        String method = request.method; String[] parts = path.split("/"); Object data; int status = 200;
        if (parts.length == 4 && parts[1].equals("users") && parts[3].equals("activity") && method.equals("GET")) { require(users, parts[2]); data = Json.object("userId", parts[2], "state", parts[2].endsWith("2") ? "ONLINE" : "UNKNOWN", "lastSeenAt", null); }
        else if (path.equals("/users") && method.equals("GET")) data = page("users:" + query.getOrDefault("q", ""), filterUsers(query.getOrDefault("q", "")), query);
        else if (path.equals("/conversations") && method.equals("GET")) {
            String q = query.getOrDefault("q", "").toLowerCase(Locale.ROOT); boolean include = query.getOrDefault("includeHidden", "false").equals("true"); List<JSONObject> values = new ArrayList<>();
            for (JSONObject c : conversations.values()) if ((include || !c.getJSONObject("preferences").getBoolean("hidden")) && c.getString("title").toLowerCase(Locale.ROOT).contains(q)) values.add(c);
            values.sort((a,b) -> Boolean.compare(b.optJSONObject("preferences").optBoolean("pinned"), a.optJSONObject("preferences").optBoolean("pinned")));
            data = page("conversations:" + q + ":" + include, values, query);
        } else if (path.equals("/conversations/direct") && method.equals("POST")) {
            String peerId = body.getString("peerId"); if (peerId.equals(ACTOR) || !users.containsKey(peerId)) throw new Failure("NOT_FOUND", 404);
            JSONObject found = null; for (JSONObject c : conversations.values()) if (c.optJSONObject("peer") != null && c.getJSONObject("peer").getString("id").equals(peerId)) found = c;
            if (found == null) { found = conversation("DIRECT", users.get(peerId).getString("displayName"), null, users.get(peerId)); conversations.put(found.getString("id"), found); status = 201; }
            found.getJSONObject("preferences").put("hidden", false); data = found; changed(found.getString("id"));
        } else if (parts.length >= 3 && parts[1].equals("conversations")) {
            JSONObject c = require(conversations, parts[2]);
            if (parts.length == 3 && method.equals("GET")) data = c;
            else if (parts.length == 4 && parts[3].equals("preferences") && method.equals("PATCH")) {
                JSONObject prefs = c.getJSONObject("preferences"); for (String key : Arrays.asList("pinned", "hidden", "muted")) if (body.has(key)) prefs.put(key, body.getBoolean(key)); data = prefs; changed(parts[2]);
            } else if (parts.length == 4 && parts[3].equals("polls") && method.equals("POST")) {
                if (!c.getString("type").equals("GROUP")) throw new Failure("VALIDATION_ERROR", 422);
                String key = "poll:" + body.getString("clientMessageId"); Entry entry = previous(key, body);
                if (entry != null) data = entry.result;
                else {
                    List<String> options = strings(body.getJSONArray("options")); InputRules.poll(body.getString("question"), options); JSONArray rows = new JSONArray();
                    for (String text : options) rows.put(Json.object("id", uuid(), "text", text, "voteCount", 0));
                    JSONObject p = Json.object("id", uuid(), "conversationId", parts[2], "creatorId", ACTOR, "question", body.getString("question"), "options", rows, "myOptionId", null, "totalVoters", 0, "closed", false, "version", 1, "createdAt", now()); polls.put(p.getString("id"), p);
                    JSONObject message = Json.object("id", uuid(), "clientMessageId", body.getString("clientMessageId"), "conversationId", parts[2], "senderId", ACTOR, "seq", 16, "type", "POLL", "text", null, "attachments", new JSONArray(), "pollId", p.getString("id"), "replyTo", null, "forwarded", false, "recalled", false, "reactions", new JSONArray(), "pinned", false, "receiptCounts", Json.object("recipientCount", 2, "deliveredCount", 0, "readCount", 0), "createdAt", now(), "revision", 1);
                    data = Json.object("poll", p, "message", message); remember(key, body, (JSONObject) data); status = 201;
                }
            } else throw new Failure("NOT_FOUND", 404);
        } else if (path.equals("/groups") && method.equals("POST")) {
            String key = "group:" + body.getString("clientRequestId"); Entry entry = previous(key, body);
            if (entry != null) data = entry.result;
            else {
                List<String> ids = strings(body.getJSONArray("memberIds")); InputRules.group(body.getString("name"), ids, ACTOR);
                JSONObject c = conversation("GROUP", body.getString("name"), "OWNER", null); conversations.put(c.getString("id"), c); List<JSONObject> list = new ArrayList<>(); list.add(member(ACTOR, "OWNER")); for (String id : ids) list.add(member(id, "MEMBER")); members.put(c.getString("id"), list);
                data = c; remember(key, body, c); changed(c.getString("id")); status = 201;
            }
        } else if (parts.length >= 3 && parts[1].equals("groups")) data = groupCommand(parts, method, body, query);
        else if (parts.length >= 3 && parts[1].equals("polls")) {
            JSONObject p = require(polls, parts[2]); require(conversations, p.getString("conversationId"));
            if (parts.length == 3 && method.equals("GET")) data = p;
            else if (parts[3].equals("vote") && method.equals("PUT")) {
                if (p.getBoolean("closed")) throw new Failure("POLL_CLOSED", 409); String option = body.getString("optionId"), old = p.isNull("myOptionId") ? null : p.getString("myOptionId"); boolean found = false;
                for (JSONObject o : objects(p.getJSONArray("options"))) if (o.getString("id").equals(option)) found = true;
                if (!found) throw new Failure("VALIDATION_ERROR", 422);
                if (!option.equals(old)) {
                    for (JSONObject o : objects(p.getJSONArray("options"))) { if (o.getString("id").equals(old)) o.put("voteCount", o.getInt("voteCount") - 1); if (o.getString("id").equals(option)) o.put("voteCount", o.getInt("voteCount") + 1); }
                    if (old == null) p.put("totalVoters", p.getInt("totalVoters") + 1); p.put("myOptionId", option); p.put("version", p.getLong("version") + 1);
                } data = p; pollChanged(p);
            } else if (parts[3].equals("close") && method.equals("POST")) {
                String role = conversations.get(p.getString("conversationId")).getString("myRole");
                if (!Roles.closePoll(role, ACTOR, p.getString("creatorId"))) throw new Failure("ROLE_REQUIRED", 403);
                if (!p.getBoolean("closed")) p.put("closed", true).put("version", p.getLong("version") + 1); data = p; pollChanged(p);
            } else throw new Failure("NOT_FOUND", 404);
        } else if (path.equals("/calls") && method.equals("POST")) {
            String key = "call:" + body.getString("clientRequestId"); Entry entry = previous(key, body);
            if (entry != null) data = require(calls, entry.result.getString("id"));
            else {
                JSONObject c = require(conversations, body.getString("conversationId")); if (!c.getString("type").equals("DIRECT")) throw new Failure("VALIDATION_ERROR", 422);
                for (JSONObject call : calls.values()) { expire(call); if (!call.getString("state").equals("ENDED")) throw new Failure("USER_BUSY", 409); }
                JSONObject call = newCall(c.getString("id"), body.getString("mode"), false); data = call; calls.put(call.getString("id"), call); remember(key, body, call); status = 201;
                String callId = call.getString("id"); main.postDelayed(() -> { synchronized (FakeHttpTransport.this) { JSONObject value = calls.get(callId); if (closed || value == null || !value.optString("state").equals("RINGING")) return; try { value.put("state", "CONNECTING").put("version", 2).put("answeredAt", now()).put("expiresAt", Instant.now().plusSeconds(30).toString()); callChanged(value); } catch (JSONException ignored) { } } }, 1500);
            }
        } else if (path.equals("/calls") && method.equals("GET")) {
            List<JSONObject> list = new ArrayList<>(); for (JSONObject c : calls.values()) { expire(c); if (!query.containsKey("conversationId") || query.get("conversationId").equals(c.getString("conversationId"))) list.add(c); }
            Collections.reverse(list); data = page("calls:" + query.getOrDefault("conversationId", ""), list, query);
        } else if (parts.length >= 3 && parts[1].equals("calls")) data = callCommand(parts, method, body);
        else throw new Failure("NOT_FOUND", 404);
        return new Response(status, Json.object("data", data, "requestId", uuid()).toString());
    }
    private Object groupCommand(String[] p, String method, JSONObject b, Map<String, String> query) throws Exception {
        String id = p[2]; JSONObject c = require(conversations, id); List<JSONObject> list = members.get(id); String role = c.getString("myRole");
        if (p.length == 3 && method.equals("PATCH")) { manage(role); if (b.has("name")) c.put("title", InputRules.text(b.getString("name"), Integer.MAX_VALUE, "name")); if (b.has("avatarAttachmentId")) c.put("avatarAttachmentId", b.get("avatarAttachmentId")); changed(id); return c; }
        if (p.length == 4 && p[3].equals("members") && method.equals("GET")) return page("members:" + id, list, query);
        if (p.length == 4 && p[3].equals("members") && method.equals("POST")) {
            manage(role); List<String> ids = strings(b.getJSONArray("userIds")); if (list.size() + ids.size() > 100) throw new Failure("VALIDATION_ERROR", 422);
            Set<String> existing = new HashSet<>(); for (JSONObject m : list) existing.add(m.getJSONObject("user").getString("id"));
            for (String user : ids) if (existing.contains(user) || !users.containsKey(user)) throw new Failure("ALREADY_EXISTS", 409);
            JSONArray added = new JSONArray(); for (String user : ids) { JSONObject m = member(user, "MEMBER"); list.add(m); added.put(m); membership(id, user, "ADDED"); } return Json.object("members", added);
        }
        if (p.length == 5 && p[3].equals("members")) {
            JSONObject target = null; for (JSONObject m : list) if (m.getJSONObject("user").getString("id").equals(p[4])) target = m;
            if (target == null) throw new Failure("NOT_FOUND", 404);
            if (method.equals("PATCH")) { if (!role.equals("OWNER") || p[4].equals(ACTOR) || target.getString("role").equals("OWNER")) throw new Failure("ROLE_REQUIRED", 403); target.put("role", Json.oneOf(b, "role", "ADMIN", "MEMBER")); membership(id, p[4], "ROLE_CHANGED"); return target; }
            if (method.equals("DELETE")) { if (!Roles.remove(role, ACTOR, new Member(target))) throw new Failure("ROLE_REQUIRED", 403); list.remove(target); membership(id, p[4], "REMOVED"); return null; }
        }
        if (p.length == 4 && p[3].equals("owner") && method.equals("PUT")) {
            if (!role.equals("OWNER") || b.getString("userId").equals(ACTOR)) throw new Failure("ROLE_REQUIRED", 403);
            String user = b.getString("userId"); JSONObject target = null; for (JSONObject m : list) if (m.getJSONObject("user").getString("id").equals(user)) target = m;
            if (target == null) throw new Failure("NOT_FOUND", 404); JSONArray changed = new JSONArray(); for (JSONObject m : list) if (m == target || m.getJSONObject("user").getString("id").equals(ACTOR)) { m.put("role", m == target ? "OWNER" : "ADMIN"); changed.put(m); }
            c.put("myRole", "ADMIN"); membership(id, user, "ROLE_CHANGED"); return Json.object("members", changed);
        }
        if (p.length == 4 && p[3].equals("leave") && method.equals("POST")) {
            if (role.equals("OWNER") && list.size() > 1) throw new Failure("OWNER_TRANSFER_REQUIRED", 409);
            conversations.remove(id); membership(id, ACTOR, "REMOVED"); return null;
        }
        throw new Failure("NOT_FOUND", 404);
    }
    private Object callCommand(String[] p, String method, JSONObject b) throws Exception {
        JSONObject c = require(calls, p[2]); expire(c); String state = c.getString("state");
        if (p.length == 3 && method.equals("GET")) return c;
        if (p.length == 4 && p[3].equals("ice-config") && method.equals("GET")) return Json.object("iceServers", new JSONArray().put(Json.object("urls", new JSONArray().put("stun:demo.invalid:3478"))), "expiresAt", Instant.now().plusSeconds(300).toString());
        if (!method.equals("POST") || p.length != 4) throw new Failure("NOT_FOUND", 404);
        if (state.equals("ENDED")) return c;
        switch (p[3]) {
            case "accept": if (!c.getString("calleeId").equals(ACTOR)) throw new Failure("CALL_NOT_PARTICIPANT", 403); if (state.equals("RINGING")) c.put("state", "CONNECTING").put("answeredAt", now()).put("expiresAt", Instant.now().plusSeconds(30).toString()); break;
            case "connected": if (!state.equals("CONNECTING") && !state.equals("ACTIVE")) throw new Failure("CALL_STATE_CONFLICT", 409); c.put("state", "ACTIVE").put("connectedAt", c.isNull("connectedAt") ? now() : c.getString("connectedAt")).put("expiresAt", JSONObject.NULL); break;
            case "cancel": if (!c.getString("callerId").equals(ACTOR) || !state.equals("RINGING")) throw new Failure("CALL_STATE_CONFLICT", 409); finish(c, "CANCELLED"); break;
            case "reject": if (!c.getString("calleeId").equals(ACTOR) || !state.equals("RINGING")) throw new Failure("CALL_STATE_CONFLICT", 409); finish(c, Json.oneOf(b, "reason", "DECLINED", "PERMISSION_DENIED")); break;
            case "end": if (state.equals("RINGING")) throw new Failure("CALL_STATE_CONFLICT", 409); finish(c, Json.oneOf(b, "reason", "HANGUP", "CONNECTION_FAILED")); break;
            default: throw new Failure("NOT_FOUND", 404);
        }
        c.put("version", c.getLong("version") + 1); callChanged(c); return c;
    }
    public synchronized JSONObject simulateIncoming() throws Exception {
        for (JSONObject c : calls.values()) { expire(c); if (!c.getString("state").equals("ENDED")) throw new Failure("USER_BUSY", 409); }
        JSONObject c = newCall("00000000-0000-4000-8000-000000000101", "VIDEO", true); calls.put(c.getString("id"), c); realtime.emit("call.invited", c.getString("conversationId"), Json.object("callId", c.getString("id"), "version", 1)); return cloneJson(c);
    }
    private JSONObject newCall(String conversationId, String mode, boolean incoming) { return Json.object("id", uuid(), "conversationId", conversationId, "callerId", incoming ? "00000000-0000-4000-8000-000000000002" : ACTOR, "calleeId", incoming ? ACTOR : "00000000-0000-4000-8000-000000000002", "mode", mode, "state", "RINGING", "version", 1, "createdAt", now(), "answeredAt", null, "connectedAt", null, "endedAt", null, "expiresAt", Instant.now().plusSeconds(45).toString(), "endReason", null, "endedBy", null, "canControl", true); }
    private void expire(JSONObject c) throws JSONException { if (!c.isNull("expiresAt") && !Instant.now().isBefore(Instant.parse(c.getString("expiresAt"))) && !c.getString("state").equals("ENDED")) { finish(c, c.getString("state").equals("RINGING") ? "MISSED" : "CONNECTION_FAILED"); c.put("version", c.getLong("version") + 1); callChanged(c); } }
    private void finish(JSONObject c, String reason) throws JSONException { c.put("state", "ENDED").put("endReason", reason).put("endedAt", now()).put("expiresAt", JSONObject.NULL).put("endedBy", ACTOR); }
    private JSONObject conversation(String type, String title, String role, JSONObject peer) { String id = uuid(); return Json.object("id", id, "type", type, "title", title, "avatarAttachmentId", null, "peer", peer, "stranger", false, "myRole", role, "preferences", Json.object("pinned", false, "hidden", false, "muted", false), "summary", Json.object("conversationId", id, "lastMessageId", null, "lastSeq", 0, "lastMessagePreview", null, "lastMessageAt", null, "unreadCount", 0), "createdAt", now()); }
    private JSONObject member(String id, String role) throws Failure { return Json.object("user", require(users, id), "role", role, "joinedAt", now()); }
    private List<JSONObject> filterUsers(String q) throws JSONException { List<JSONObject> list = new ArrayList<>(); for (JSONObject u : users.values()) if (u.getString("displayName").toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))) list.add(u); return list; }
    private JSONObject page(String key, List<JSONObject> values, Map<String, String> query) throws Exception {
        int offset = 0; String cursor = query.get("cursor"); if (cursor != null) { Snapshot snapshot = pages.get(cursor); if (snapshot == null || !snapshot.key.equals(key)) throw new Failure("INVALID_CURSOR", 400); values = snapshot.values; offset = snapshot.offset; }
        else { List<JSONObject> copy = new ArrayList<>(); for (JSONObject value : values) copy.add(cloneJson(value)); values = copy; }
        int limit = Math.min(100, Integer.parseInt(query.getOrDefault("limit", "30"))); int end = Math.min(values.size(), offset + limit); JSONArray items = new JSONArray(); for (int i = offset; i < end; i++) items.put(values.get(i));
        String next = null; if (end < values.size()) { next = uuid(); pages.put(next, new Snapshot(key, values, end)); if (pages.size() > 128) pages.remove(pages.keySet().iterator().next()); } return Json.object("items", items, "nextCursor", next);
    }
    private Entry previous(String key, JSONObject body) throws Failure { Entry e = idempotency.get(key); if (e != null && !canonical(e.body).equals(canonical(body))) throw new Failure("IDEMPOTENCY_CONFLICT", 409); return e; }
    private static String canonical(Object value) {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value; java.util.TreeSet<String> keys = new java.util.TreeSet<>(); for (Iterator<String> it = object.keys(); it.hasNext();) keys.add(it.next());
            StringBuilder result = new StringBuilder("{"); for (String key : keys) result.append(JSONObject.quote(key)).append(':').append(canonical(object.opt(key))).append(','); return result.append('}').toString();
        }
        if (value instanceof JSONArray) { JSONArray array = (JSONArray) value; StringBuilder result = new StringBuilder("["); for (int i = 0; i < array.length(); i++) result.append(canonical(array.opt(i))).append(','); return result.append(']').toString(); }
        return value instanceof String ? JSONObject.quote((String) value) : String.valueOf(value);
    }
    private void remember(String key, JSONObject body, JSONObject result) throws JSONException { idempotency.put(key, new Entry(cloneJson(body), cloneJson(result))); }
    private void changed(String id) { realtime.emit("conversation.updated", id, Json.object("conversationId", id)); }
    private void membership(String id, String user, String action) { realtime.emit("membership.changed", id, Json.object("conversationId", id, "userId", user, "action", action)); }
    private void pollChanged(JSONObject poll) throws JSONException { realtime.emit("poll.updated", poll.getString("conversationId"), Json.object("pollId", poll.getString("id"), "version", poll.getLong("version"))); }
    private void callChanged(JSONObject call) throws JSONException { realtime.emit("call.updated", call.getString("conversationId"), Json.object("callId", call.getString("id"), "version", call.getLong("version"))); }
    private static JSONObject require(Map<String, JSONObject> map, String id) throws Failure { JSONObject value = map.get(id); if (value == null) throw new Failure("NOT_FOUND", 404); return value; }
    private static void manage(String role) throws Failure { if (!Roles.manage(role)) throw new Failure("ROLE_REQUIRED", 403); }
    private static List<String> strings(JSONArray values) throws JSONException { List<String> result = new ArrayList<>(); for (int i = 0; i < values.length(); i++) result.add(values.getString(i)); return result; }
    private static String uuid() { return UUID.randomUUID().toString(); }
    private static String now() { return Instant.now().toString(); }
    @Override public synchronized void close() { closed = true; main.removeCallbacksAndMessages(null); worker.shutdownNow(); }
    private static final class Entry { final JSONObject body, result; Entry(JSONObject body, JSONObject result) { this.body = body; this.result = result; } }
    private static final class Snapshot { final String key; final List<JSONObject> values; final int offset; Snapshot(String key, List<JSONObject> values, int offset) { this.key = key; this.values = values; this.offset = offset; } }
    private static final class Failure extends Exception { final String code; final int status; Failure(String code, int status) { this.code = code; this.status = status; } }
}
