package com.example.androidmessageapp.feature.chat.data.offline;

import com.example.androidmessageapp.data.local.AppDatabase;
import com.example.androidmessageapp.data.local.dao.ChatCacheDao;
import com.example.androidmessageapp.data.local.entity.ChatCacheEntity;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Stores one versioned snapshot per (server, user, conversation). The Room-backed store
 * imports an existing file on first read. Callbacks run outside the storage lock.
 */
public final class FileOfflineChatStore implements OfflineChatStore {
    private static final int VERSION = 1;
    private static final String STATE = "state.json";

    private final File root;
    private final Executor io;
    private final ChatCacheDao room;
    private final Object lock = new Object();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean closing = new AtomicBoolean();

    public FileOfflineChatStore(File root, Executor io) {
        this.root = Objects.requireNonNull(root);
        this.io = Objects.requireNonNull(io);
        this.room = null;
    }

    public FileOfflineChatStore(File legacyRoot, AppDatabase database) {
        this.root = Objects.requireNonNull(legacyRoot);
        this.room = database.chatCacheDao();
        this.io = database.getTransactionExecutor();
    }

    @Override
    public void load(Scope scope, Callback<Snapshot> callback) {
        Objects.requireNonNull(scope);
        submit(callback, () -> snapshot(read(scope)));
    }

    private static Snapshot snapshot(State state) {
        return new Snapshot(state.draft, state.pending, state.history);
    }

    @Override
    public void saveDraft(Scope scope, String draft, Callback<Void> callback) {
        Objects.requireNonNull(scope);
        submit(callback, () -> {
            String value = draft == null ? "" : draft;
            if (value.codePointCount(0, value.length()) > MAX_TEXT) throw new Signal(Failure.INVALID_INPUT);
            State state = read(scope);
            state.draft = value;
            write(scope, state);
            return null;
        });
    }

    @Override
    public void enqueue(Scope scope, Command command, Callback<Void> callback) {
        Objects.requireNonNull(scope);
        Objects.requireNonNull(command);
        submit(callback, () -> {
            State state = read(scope);
            for (Command pending : state.pending) {
                if (!pending.clientMessageId.equals(command.clientMessageId)) continue;
                if (!pending.samePayload(command)) throw new Signal(Failure.CONFLICT);
                return null;
            }
            if (state.pending.size() >= MAX_PENDING) throw new Signal(Failure.LIMIT);
            List<Command> pending = new ArrayList<>(state.pending);
            pending.add(command);
            state.pending = pending;
            write(scope, state);
            return null;
        });
    }

    @Override
    public void acknowledge(Scope scope, String clientMessageId, Callback<Void> callback) {
        Objects.requireNonNull(scope);
        submit(callback, () -> {
            String id = ChatValues.id(clientMessageId);
            State state = read(scope);
            List<Command> pending = new ArrayList<>();
            for (Command command : state.pending) {
                if (!command.clientMessageId.equals(id)) pending.add(command);
            }
            if (pending.size() != state.pending.size()) {
                state.pending = pending;
                write(scope, state);
            }
            return null;
        });
    }

    @Override
    public void cache(Scope scope, List<Message> messages, Callback<Void> callback) {
        Objects.requireNonNull(scope);
        Objects.requireNonNull(messages);
        submit(callback, () -> {
            Map<String, Message> merged = new LinkedHashMap<>();
            State state = read(scope);
            for (Message message : state.history) merged.put(message.id, message);
            for (Message message : messages) {
                if (message == null) throw new Signal(Failure.INVALID_INPUT);
                merged.put(message.id, message);
                if (scope.userId.equals(message.senderId)) {
                    state.pending.removeIf(command -> command.clientMessageId.equals(message.clientMessageId));
                }
            }
            List<Message> ordered = new ArrayList<>(merged.values());
            ordered.sort(Comparator.comparingLong(message -> message.sequence));
            if (ordered.size() > MAX_HISTORY) {
                ordered = new ArrayList<>(ordered.subList(ordered.size() - MAX_HISTORY, ordered.size()));
            }
            state.history = ordered;
            write(scope, state);
            return null;
        });
    }

    @Override
    public void remove(Scope scope, String messageId, Callback<Void> callback) {
        Objects.requireNonNull(scope);
        submit(callback, () -> {
            String id = ChatValues.id(messageId);
            State state = read(scope);
            List<Message> history = new ArrayList<>();
            for (Message message : state.history) {
                if (!message.id.equals(id)) history.add(message);
            }
            if (history.size() != state.history.size()) {
                state.history = history;
                write(scope, state);
            }
            return null;
        });
    }

    @Override
    public void dropConversation(Scope scope, Callback<Void> callback) {
        Objects.requireNonNull(scope);
        submit(callback, () -> {
            File conversation = conversationDir(scope);
            if (conversation.exists() && !deleteTree(conversation)) throw new IOException("Conversation cache");
            if (room != null) room.remove(scope.serverId, scope.userId, scope.conversationId);
            return null;
        });
    }

    @Override
    public void clearAccount(String serverId, String userId, Callback<Void> callback) {
        submit(callback, () -> {
            String server = Scope.server(serverId);
            String user = ChatValues.id(userId);
            File account = new File(new File(root, "server-" + hash(server)), "user-" + user);
            if (account.exists() && !deleteTree(account)) throw new IOException("Account cache");
            if (room != null) room.clearAccount(server, user);
            return null;
        });
    }

    @Override
    public void close() {
        if (!closing.compareAndSet(false, true)) return;
        if (room == null) closed.set(true);
        else io.execute(() -> closed.set(true));
    }

    /** Visible for corrupt-store tests: the exact snapshot path for a scope. */
    File stateFile(Scope scope) {
        return new File(conversationDir(scope), STATE);
    }

    private File conversationDir(Scope scope) {
        File server = new File(root, "server-" + hash(scope.serverId));
        File user = new File(server, "user-" + scope.userId);
        return new File(user, "conv-" + scope.conversationId);
    }

    private interface Work<T> {
        T run() throws IOException;
    }

    private <T> void submit(Callback<T> callback, Work<T> work) {
        Objects.requireNonNull(callback);
        if (closing.get()) {
            callback.onFailure(Failure.CLOSED);
            return;
        }
        try {
            io.execute(() -> {
                T value = null;
                Failure failure = null;
                try {
                    synchronized (lock) {
                        if (closed.get()) {
                            failure = Failure.CLOSED;
                        } else {
                            value = work.run();
                            if (closed.get()) failure = Failure.CLOSED;
                        }
                    }
                } catch (Signal signal) {
                    failure = signal.failure;
                } catch (IOException exception) {
                    failure = Failure.IO_FAILURE;
                } catch (RuntimeException exception) {
                    failure = Failure.IO_FAILURE;
                }
                if (failure != null) callback.onFailure(failure);
                else callback.onSuccess(value);
            });
        } catch (RejectedExecutionException exception) {
            callback.onFailure(Failure.REJECTED);
        }
    }

    private static final class State {
        String draft = "";
        List<Command> pending = new ArrayList<>();
        List<Message> history = new ArrayList<>();
    }

    private State read(Scope scope) throws IOException {
        File file = stateFile(scope);
        String cached = room == null ? null : room.load(scope.serverId, scope.userId, scope.conversationId);
        if (cached == null && !file.isFile()) return new State();
        try {
            JSONObject root = new JSONObject(cached == null
                    ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8) : cached);
            if (root.optInt("version", -1) != VERSION
                    || !scope.serverId.equals(root.optString("server", null))
                    || !scope.userId.equals(root.optString("user", null))
                    || !scope.conversationId.equals(root.optString("conversation", null))) {
                throw new IllegalArgumentException("Foreign snapshot");
            }
            State state = new State();
            String draft = root.optString("draft", "");
            if (draft.codePointCount(0, draft.length()) > MAX_TEXT) {
                throw new IllegalArgumentException("Invalid draft");
            }
            state.draft = draft;
            JSONArray pending = root.optJSONArray("pending");
            if (pending != null) {
                for (int index = 0; index < pending.length(); index++) {
                    state.pending.add(decodeCommand(pending.getJSONObject(index)));
                }
            }
            if (state.pending.size() > MAX_PENDING) throw new IllegalArgumentException("Pending overflow");
            JSONArray history = root.optJSONArray("history");
            if (history != null) {
                for (int index = 0; index < history.length(); index++) {
                    state.history.add(decodeMessage(history.getJSONObject(index)));
                }
            }
            if (state.history.size() > MAX_HISTORY) {
                state.history = new ArrayList<>(state.history.subList(
                        state.history.size() - MAX_HISTORY, state.history.size()));
            }
            if (cached == null && room != null) write(scope, state);
            return state;
        } catch (JSONException | IllegalArgumentException exception) {
            if (cached == null) quarantine(file);
            throw new Signal(Failure.CORRUPT_STORE);
        }
    }

    private void write(Scope scope, State state) throws IOException {
        File file = stateFile(scope);
        if (room != null) {
            try {
                room.save(new ChatCacheEntity(scope.serverId, scope.userId, scope.conversationId,
                        encode(scope, state).toString()));
            } catch (JSONException invalid) {
                throw new IOException("Unencodable snapshot", invalid);
            }
            Files.deleteIfExists(file.toPath());
            return;
        }
        File directory = file.getParentFile();
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
            throw new IOException("Unwritable store");
        }
        final byte[] bytes;
        try {
            bytes = encode(scope, state).toString().getBytes(StandardCharsets.UTF_8);
        } catch (JSONException invalid) {
            // Encoding validated in-memory state should not fail; surface as an IO failure
            // instead of writing a partial snapshot.
            throw new IOException("Unencodable snapshot", invalid);
        }
        File temporary = new File(directory, STATE + ".tmp-" + UUID.randomUUID());
        boolean moved = false;
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                output.write(bytes);
                output.getFD().sync();
            }
            try {
                Files.move(temporary.toPath(), file.toPath(),
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) temporary.delete();
        }
        fsyncDirectory(directory);
    }

    private static JSONObject encode(Scope scope, State state) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("version", VERSION);
        root.put("server", scope.serverId);
        root.put("user", scope.userId);
        root.put("conversation", scope.conversationId);
        root.put("draft", state.draft);
        JSONArray pending = new JSONArray();
        for (Command command : state.pending) pending.put(encode(command));
        root.put("pending", pending);
        JSONArray history = new JSONArray();
        for (Message message : state.history) history.put(encode(message));
        root.put("history", history);
        return root;
    }

    private static JSONObject encode(Command command) throws JSONException {
        JSONObject object = new JSONObject();
        object.put("clientMessageId", command.clientMessageId);
        object.put("kind", command.kind.name());
        if (command.text != null) object.put("text", command.text);
        if (command.replyToMessageId != null) object.put("replyTo", command.replyToMessageId);
        object.put("attachments", new JSONArray(command.attachmentIds));
        object.put("createdAt", command.createdAt.toEpochMilli());
        return object;
    }

    private static JSONObject encode(Message message) throws JSONException {
        JSONObject object = new JSONObject();
        object.put("id", message.id);
        object.put("clientMessageId", message.clientMessageId);
        object.put("senderId", message.senderId);
        if (message.groupCall != null) object.put("groupCall", new JSONObject()
                .put("roomId", message.groupCall.roomId).put("video", message.groupCall.video)
                .put("kind", message.groupCall.kind.name()).put("seconds", message.groupCall.seconds));
        object.put("kind", message.kind.name());
        if (message.text != null) object.put("text", message.text);
        if (message.replySenderId != null) object.put("replySender", message.replySenderId);
        if (message.replyToMessageId != null) object.put("replyTo", message.replyToMessageId);
        JSONArray attachments = new JSONArray();
        for (Attachment attachment : message.attachments) attachments.put(encode(attachment));
        object.put("attachments", attachments);
        object.put("recalled", message.recalled);
        object.put("sequence", message.sequence);
        object.put("createdAt", message.createdAt.toEpochMilli());
        return object;
    }

    private static JSONObject encode(Attachment attachment) throws JSONException {
        return new JSONObject().put("id", attachment.id).put("fileName", attachment.fileName)
                .put("mimeType", attachment.mimeType).put("sizeBytes", attachment.sizeBytes)
                .put("createdAt", attachment.createdAt.toEpochMilli());
    }

    private static Command decodeCommand(JSONObject object) throws JSONException {
        return Command.restore(object.getString("clientMessageId"),
                Kind.valueOf(object.getString("kind")),
                object.isNull("text") ? null : object.getString("text"),
                object.isNull("replyTo") ? null : object.getString("replyTo"),
                attachmentIds(object), Instant.ofEpochMilli(object.getLong("createdAt")));
    }

    /** Read the same persisted messages without restoring drafts, outbox or read receipts. */
    public static List<Message> latest(Scope scope, String raw, int limit) throws JSONException {
        JSONObject root = new JSONObject(raw);
        if (root.optInt("version", -1) != VERSION || !scope.serverId.equals(root.optString("server"))
                || !scope.userId.equals(root.optString("user"))
                || !scope.conversationId.equals(root.optString("conversation"))) return Collections.emptyList();
        JSONArray rows = root.getJSONArray("history");
        List<Message> result = new ArrayList<>();
        for (int i = Math.max(0, rows.length()-limit); i < rows.length(); i++)
            result.add(decodeMessage(rows.getJSONObject(i)));
        return result;
    }

    private static Message decodeMessage(JSONObject object) throws JSONException {
        return new Message(object.getString("id"), object.getString("clientMessageId"),
                object.getString("senderId"), Kind.valueOf(object.getString("kind")),
                object.isNull("text") ? null : object.getString("text"),
                object.isNull("replyTo") ? null : object.getString("replyTo"),
                attachments(object), object.getBoolean("recalled"), object.getLong("sequence"),
                Instant.ofEpochMilli(object.getLong("createdAt")), object.optString("replySender", null),
                com.example.androidmessageapp.feature.chat.data.MessageJson.groupEvent(object.optJSONObject("groupCall")));
    }

    private static List<String> attachmentIds(JSONObject object) throws JSONException {
        JSONArray array = object.optJSONArray("attachments");
        List<String> values = new ArrayList<>();
        if (array != null) {
            for (int index = 0; index < array.length(); index++) {
                values.add(array.getString(index));
            }
        }
        return values;
    }

    private static List<Attachment> attachments(JSONObject object) throws JSONException {
        JSONArray array = object.optJSONArray("attachments");
        List<Attachment> values = new ArrayList<>();
        if (array != null) {
            for (int index = 0; index < array.length(); index++) {
                values.add(attachment(array.getJSONObject(index)));
            }
        }
        return values;
    }

    private static Attachment attachment(JSONObject object) throws JSONException {
        return new Attachment(object.getString("id"), object.getString("fileName"),
                object.getString("mimeType"), object.getLong("sizeBytes"),
                Instant.ofEpochMilli(object.getLong("createdAt")));
    }

    private static void quarantine(File file) {
        File target = new File(file.getParentFile(), "state.corrupt-" + System.currentTimeMillis());
        try {
            Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            file.delete();
        }
    }

    private static void fsyncDirectory(File directory) {
        try (FileChannel channel = FileChannel.open(directory.toPath(), StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException | UnsupportedOperationException ignored) {
            // Best effort: not every JVM/filesystem exposes directory fsync.
        }
    }

    private static boolean deleteTree(File file) {
        if (!file.exists()) return true;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteTree(child);
            }
        }
        return file.delete();
    }

    private static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder text = new StringBuilder(32);
            for (int index = 0; index < 16; index++) {
                text.append(Character.forDigit((hash[index] >> 4) & 0xf, 16));
                text.append(Character.forDigit(hash[index] & 0xf, 16));
            }
            return text.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 unavailable");
        }
    }

    private static final class Signal extends RuntimeException {
        private static final long serialVersionUID = 1L;
        final transient Failure failure;

        Signal(Failure failure) {
            super(failure.code, null, false, false);
            this.failure = failure;
        }
    }
}
