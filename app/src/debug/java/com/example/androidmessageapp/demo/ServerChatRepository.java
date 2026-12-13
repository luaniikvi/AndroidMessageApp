package com.example.androidmessageapp.demo;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import io.socket.client.IO;
import io.socket.client.Socket;
import io.socket.client.Ack;

/** A repository instance belongs to one user and one conversation. */
public final class ServerChatRepository implements AutoCloseable {
    public interface Result<T> { void accept(T value, String error); }
    public interface Events {
        void connected(boolean connected, String error);
        void invalidated(String messageId);
        void typing(boolean active);
    }
    public static final String CONVERSATION = "00000000-0000-4000-8000-000000000010";
    public static final String ALICE = "00000000-0000-4000-8000-000000000001";
    public static final String BOB = "00000000-0000-4000-8000-000000000002";
    public static final class Page {
        public final List<ServerMessage> items = new ArrayList<>();
        public final String next;
        Page(JSONObject data) throws Exception {
            JSONArray values = data.getJSONArray("items");
            for (int i = 0; i < values.length(); i++) items.add(new ServerMessage(values.getJSONObject(i)));
            next = data.isNull("nextCursor") ? null : data.getString("nextCursor");
        }
    }
    private final String base, token;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Socket socket;
    private volatile boolean closed;
    private volatile HttpURLConnection active;
    private int socketGeneration;
    public ServerChatRepository(String address, String account) {
        URI uri = URI.create(address.trim());
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                || uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                || uri.getFragment() != null || !(uri.getPath().isEmpty() || uri.getPath().equals("/")))
            throw new IllegalArgumentException("Nhập địa chỉ như http://10.0.2.2:3102");
        base = address.trim().replaceAll("/+$", "");
        if (!account.equals("alice") && !account.equals("bob")) throw new IllegalArgumentException("Tài khoản không hợp lệ");
        token = account;
    }
    public <T> void task(java.util.concurrent.Callable<T> action, Result<T> callback) {
        if (closed) return;
        worker.execute(() -> {
            T value = null; String error = null;
            try { value = action.call(); } catch (Exception e) {
                error = e.getMessage() == null ? "Không kết nối được server" : e.getMessage();
            }
            T result = value; String problem = error;
            main.post(() -> { if (!closed) callback.accept(result, problem); });
        });
    }
    JSONObject request(String method, String path, JSONObject body) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(base + "/api/v1" + path).openConnection();
        active = connection;
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (java.io.OutputStream out = connection.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (stream == null) throw new java.io.IOException("Server trả HTTP " + status);
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (InputStream in = stream) {
                byte[] bytes = new byte[4096]; int size;
                while ((size = in.read(bytes)) != -1) data.write(bytes, 0, size);
            }
            JSONObject json = new JSONObject(data.toString("UTF-8"));
            if (status >= 400) throw new java.io.IOException(json.getJSONObject("error").optString("code", "HTTP " + status));
            return json.getJSONObject("data");
        } finally { active = null; connection.disconnect(); }
    }
    public void history(String before, Result<Page> callback) {
        task(() -> new Page(request("GET", "/conversations/" + CONVERSATION + "/messages?limit=30"
                + (before == null ? "" : "&before=" + java.net.URLEncoder.encode(before, "UTF-8")), null)), callback);
    }
    public void get(String id, Result<ServerMessage> callback) {
        task(() -> new ServerMessage(request("GET", "/messages/" + id, null)), callback);
    }
    public void send(String text, String clientId, Result<ServerMessage> callback) {
        task(() -> new ServerMessage(request("POST", "/conversations/" + CONVERSATION + "/messages",
                new JSONObject().put("type", "TEXT").put("text", text).put("clientMessageId", clientId))), callback);
    }
    public void sendBody(JSONObject body, Result<ServerMessage> callback) {
        task(() -> new ServerMessage(request("POST", "/conversations/" + CONVERSATION + "/messages", body)), callback);
    }
    public void action(String id, String operation, String method, Result<ServerMessage> callback) {
        task(() -> {
            String path = operation.startsWith("pin") ? "/conversations/" + CONVERSATION + "/pins/" + id
                    : "/messages/" + id + "/" + operation;
            request(method, path, method.equals("DELETE") ? null : new JSONObject());
            return new ServerMessage(request("GET", "/messages/" + id, null));
        }, callback);
    }
    public void forward(String id, String clientId, Result<ServerMessage> callback) {
        task(() -> new ServerMessage(request("POST", "/messages/" + id + "/forward",
                new JSONObject().put("targetConversationId", CONVERSATION).put("clientMessageId", clientId))), callback);
    }
    public void browse(String query, boolean pins, String cursor, Result<Page> callback) {
        task(() -> new Page(request("GET", "/conversations/" + CONVERSATION
                + (pins ? "/pins?" : "/messages/search?q=" + java.net.URLEncoder.encode(query, "UTF-8") + "&")
                + "limit=30" + (cursor == null ? "" : "&cursor=" + java.net.URLEncoder.encode(cursor, "UTF-8")), null)), callback);
    }
    public ServerFileTransfer fileTransfer(android.content.ContentResolver resolver) {
        return new ServerFileTransfer(base, token, resolver);
    }
    public void recall(String id, Result<ServerMessage> callback) {
        task(() -> new ServerMessage(request("POST", "/messages/" + id + "/recall", new JSONObject())), callback);
    }
    public void read(long seq, Result<JSONObject> callback) {
        task(() -> request("PUT", "/conversations/" + CONVERSATION + "/receipts",
                new JSONObject().put("readUpToSeq", seq)), callback);
    }
    public void start(Events events) {
        stop(); final int generation = socketGeneration;
        IO.Options options = IO.Options.builder().setAuth(Collections.singletonMap("accessToken", token))
                .setForceNew(true).setTimeout(5000).build();
        socket = IO.socket(URI.create(base + "/v1"), options);
        Socket current = socket;
        java.util.function.Consumer<Runnable> dispatch = runnable -> main.post(() -> {
            if (!closed && generation == socketGeneration) runnable.run();
        });
        current.on(Socket.EVENT_CONNECT, args -> {
            try {
                current.emit("conversation.subscribe", new JSONObject().put("requestId", UUID.randomUUID().toString())
                        .put("conversationId", CONVERSATION), (Ack) values -> dispatch.accept(() -> {
                    if (values.length > 0 && values[0] instanceof JSONObject && ((JSONObject) values[0]).optBoolean("ok"))
                        events.connected(true, null);
                    else events.connected(false, "Không được tham gia hội thoại");
                }));
            } catch (Exception e) { dispatch.accept(() -> events.connected(false, e.getMessage())); }
        });
        current.on(Socket.EVENT_DISCONNECT, args -> dispatch.accept(() -> events.connected(false, "Mất kết nối. Đang kết nối lại…")));
        current.on(Socket.EVENT_CONNECT_ERROR, args -> {
            if (args.length > 0 && args[0] instanceof Exception)
                android.util.Log.w("ServerChat", "Socket connection failed", (Exception) args[0]);
            dispatch.accept(() -> events.connected(false,
                "Chưa kết nối được server. Kiểm tra địa chỉ và lệnh chạy demo."));
        });
        for (String event : new String[]{"message.created", "message.recalled", "receipt.updated", "message.reactionChanged", "message.pinChanged"}) {
            current.on(event, args -> {
                if (args.length == 0 || !(args[0] instanceof JSONObject)) return;
                JSONObject envelope = (JSONObject) args[0];
                if (!CONVERSATION.equals(envelope.optString("conversationId"))) return;
                JSONObject data = envelope.optJSONObject("data");
                JSONObject message = data == null ? null : data.optJSONObject("message");
                String id = message == null ? (data == null ? null : data.optString("messageId", null)) : message.optString("id", null);
                dispatch.accept(() -> events.invalidated(id));
            });
        }
        current.on("typing.changed", args -> {
            if (args.length == 0 || !(args[0] instanceof JSONObject)) return;
            JSONObject d = ((JSONObject) args[0]).optJSONObject("data");
            if (d != null && CONVERSATION.equals(d.optString("conversationId"))
                    && !userId().equals(d.optString("userId")))
                dispatch.accept(() -> events.typing(d.optBoolean("isTyping")));
        });
        current.connect();
    }
    public String userId() { return token.equals("alice") ? ALICE : BOB; }
    public void typing(boolean value) {
        if (socket == null || !socket.connected()) return;
        try { socket.emit("typing.set", new JSONObject().put("requestId", UUID.randomUUID().toString())
                .put("conversationId", CONVERSATION).put("isTyping", value), (Ack) args -> {}); }
        catch (Exception ignored) { }
    }
    public void stop() {
        socketGeneration++;
        if (socket != null) { socket.off(); socket.disconnect(); socket = null; }
    }
    @Override public void close() {
        closed = true; stop(); worker.shutdownNow();
        HttpURLConnection connection = active;
        if (connection != null) connection.disconnect();
    }
}