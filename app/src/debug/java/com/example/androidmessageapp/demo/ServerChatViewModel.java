package com.example.androidmessageapp.demo;

import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;

public final class ServerChatViewModel extends ViewModel {
    public static final class State {
        public final List<ServerMessage> items;
        public final String connection, error, pending;
        public final boolean sending, older, typing;
        public String reply, viewLabel, transfer;
        State(List<ServerMessage> items, String connection, String error, String pending,
                boolean sending, boolean older, boolean typing) {
            this.items = items; this.connection = connection; this.error = error; this.pending = pending;
            this.sending = sending; this.older = older; this.typing = typing;
        }
    }
    private final Handler main = new Handler(Looper.getMainLooper());
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private final TreeMap<Long, ServerMessage> messages = new TreeMap<>();
    private ServerChatRepository repository;
    private String address, account, next, connection = "Chọn tài khoản để bắt đầu", error, pendingId, pendingText;
    private boolean visible, sending, loading, dirty, typing;
    private long readThrough;
    private int generation;
    private android.content.SharedPreferences storage;
    public void storage(android.content.SharedPreferences value) { storage = value; }
    private String pendingKey() { return "pending-" + address + "-" + account + "-" + ServerChatRepository.CONVERSATION; }
    private void savePending() {
        if (storage == null || address == null) return;
        if (pendingId == null) { storage.edit().remove(pendingKey()).commit(); return; }
        try {
            org.json.JSONObject value = new org.json.JSONObject().put("id", pendingId).put("text", pendingText)
                    .put("forward", pendingForward).put("file", pendingFile == null ? null : pendingFile.toString())
                    .put("attachment", attachmentId).put("body", pendingBody);
            storage.edit().putString(pendingKey(), value.toString()).commit();
        } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }
    private void restorePending() {
        if (storage == null) return;
        String saved = storage.getString(pendingKey(), null);
        if (saved == null) return;
        try {
            org.json.JSONObject value = new org.json.JSONObject(saved);
            pendingId = value.getString("id"); pendingText = value.getString("text");
            pendingForward = value.optString("forward", null); attachmentId = value.optString("attachment", null);
            pendingBody = value.optJSONObject("body");
            String uri = value.optString("file", null); pendingFile = uri == null ? null : android.net.Uri.parse(uri);
        } catch (org.json.JSONException e) {
            pendingId = null; pendingText = null; pendingBody = null; pendingForward = null; pendingFile = null;
            attachmentId = null; storage.edit().remove(pendingKey()).commit();
        }
    }
    private boolean historyInitialized;
    private ServerMessage reply;
    private org.json.JSONObject pendingBody;
    private String pendingForward, attachmentId, transferStatus, browseQuery, browseNext;
    private android.net.Uri pendingFile;
    private android.content.ContentResolver resolver;
    private ServerFileTransfer fileTransfer;
    private boolean transferBusy, browsing, browsingPins;
    private int browseEpoch;
    private final List<ServerMessage> browseItems = new ArrayList<>();
    public void resolver(android.content.ContentResolver value) { resolver = value; }
    public boolean isBrowsing() { return browseQuery != null; }
    public boolean busyFile() { return transferBusy; }
    public void reply(ServerMessage message) { if (!message.recalled) { reply = message; publish(); } }
    public void clearReply() { reply = null; publish(); }
    public String renderedText(ServerMessage message) {
        String quote = message.replyPreview;
        if (message.replyId != null) for (ServerMessage parent : messages.values())
            if (parent.id.equals(message.replyId)) { quote = parent.recalled ? "Tin nhắn đã thu hồi" : parent.text; break; }
        return (message.pinned ? "📌 " : "") + (message.forwarded ? "Đã chuyển tiếp\n" : "")
                + (quote == null ? "" : "↪ " + quote + "\n") + message.text
                + (message.reactions.isEmpty() ? "" : "\n" + message.reactions.replace("like ", "👍 ").replace("heart ", "❤️ ")
                        .replace("laugh ", "😂 ").replace("surprise ", "😮 ").replace("sad ", "😢 ").replace("angry ", "😠 "));
    }
    public void browser(String query, boolean pins) {
        if (repository == null) return;
        if (!pins && (query.trim().isEmpty() || query.codePointCount(0, query.length()) > 100)) {
            error = "Nhập từ khóa từ 1 đến 100 ký tự"; publish(); return;
        }
        browseQuery = query.trim(); browsingPins = pins; browseNext = null; browseItems.clear();
        loadBrowse(false);
    }
    public void chat() { browseEpoch++; browseQuery = null; browsing = false; publish(); }
    private void loadBrowse(boolean more) {
        if (browseQuery == null || repository == null) return;
        final int epoch = generation, request = ++browseEpoch;
        browsing = true; publish();
        repository.browse(browseQuery, browsingPins, more ? browseNext : null, (page, problem) -> {
            if (epoch != generation || request != browseEpoch) return;
            browsing = false;
            if (problem != null) error = problem;
            else {
                error = null;
                if (!more) browseItems.clear();
                for (ServerMessage message : page.items) {
                    browseItems.removeIf(old -> old.id.equals(message.id)); browseItems.add(message); merge(message);
                }
                browseNext = page.next;
            }
            publish();
        });
    }
    public void action(ServerMessage message, String operation, String method) {
        if (repository == null || message.recalled) return;
        final int epoch = generation;
        repository.action(message.id, operation, method, (value, problem) -> {
            if (epoch != generation) return;
            if (value != null) merge(value); error = problem; publish();
            if (browseQuery != null) loadBrowse(false);
        });
    }
    public void forward(ServerMessage message) {
        if (repository == null || pendingId != null || message.recalled || message.type.equals("POLL")) return;
        pendingForward = message.id; pendingFile = null; pendingBody = null;
        pendingText = "Chuyển tiếp · " + message.text; pendingId = UUID.randomUUID().toString(); retry();
    }
    public void sendFile(android.net.Uri uri) {
        if (repository == null || pendingId != null || transferBusy) return;
        pendingFile = uri; attachmentId = null; pendingForward = null; pendingBody = null;
        pendingText = "Tệp đính kèm"; pendingId = UUID.randomUUID().toString(); retry();
    }
    public void download(ServerMessage.Attachment file, android.net.Uri destination) {
        if (repository == null || transferBusy || resolver == null || sending) return;
        final int epoch = generation;
        transferBusy = true; transferStatus = "Đang tải " + file.name; error = null; publish();
        fileTransfer = repository.fileTransfer(resolver);
        repository.task(() -> { fileTransfer.download(file, destination, percent -> main.post(() -> {
            if (epoch == generation) { transferStatus = "Đang tải · " + percent + "%"; publish(); }
        })); return true; }, (value, problem) -> {
            if (epoch != generation) return;
            transferBusy = false; transferStatus = problem == null ? "Đã lưu " + file.name : null;
            error = problem; publish();
        });
    }
    private final Runnable clearTyping = () -> { typing = false; publish(); };
    public ServerChatViewModel() { publish(); }
    public LiveData<State> state() { return state; }
    public boolean connectedOnce() { return repository != null; }
    public String userId() { return repository == null ? "" : repository.userId(); }
    private void publish() {
        State snapshot = new State(browseQuery == null ? new ArrayList<>(messages.values()) : new ArrayList<>(browseItems),
                connection, error, pendingText, sending,
                browseQuery == null ? next != null && !loading : browseNext != null && !browsing, typing);
        snapshot.reply = reply == null ? null : reply.text;
        snapshot.viewLabel = browseQuery == null ? null : browsingPins ? "Tin đã ghim" : "Tìm kiếm · " + browseQuery;
        snapshot.transfer = transferStatus; state.setValue(snapshot);
    }
    public void connect(String host, String user) {
        if (repository != null && host.equals(address) && user.equals(account)) { resume(); return; }
        ServerChatRepository replacement;
        try { replacement = new ServerChatRepository(host, user); }
        catch (Exception e) { error = e.getMessage(); publish(); return; }
        if (repository != null) repository.close();
        if (fileTransfer != null) fileTransfer.cancel();
        transferBusy = false; transferStatus = null; reply = null;
        browseEpoch++; browseQuery = null; browsing = false;
        pendingForward = null; pendingFile = null; pendingBody = null;
        generation++; repository = replacement; address = host; account = user;
        messages.clear(); pendingId = null; pendingText = null; next = null;
        historyInitialized = false;
        sending = false; loading = false; dirty = false; readThrough = 0; typing = false; error = null;
        restorePending();
        resume();
    }
    public void resume() {
        visible = true;
        if (repository == null) return;
        connection = "Đang kết nối…"; publish();
        final int epoch = generation;
        repository.start(new ServerChatRepository.Events() {
            @Override public void connected(boolean connected, String problem) {
                if (epoch != generation) return;
                connection = connected ? "Đã kết nối" : problem; publish();
                if (connected) refresh();
            }
            @Override public void invalidated(String id) {
                if (epoch != generation) return;
                if (id == null) { refresh(); return; }
                repository.get(id, (value, problem) -> {
                    if (epoch != generation) return;
                    if (value != null) { merge(value); publish(); if (browseQuery != null) loadBrowse(false); }
                    else { error = problem; publish(); }
                });
            }
            @Override public void typing(boolean active) {
                if (epoch != generation) return;
                typing = active; main.removeCallbacks(clearTyping);
                if (active) main.postDelayed(clearTyping, 5000); publish();
            }
        });
        refresh();
    }
    public void pause() {
        visible = false;
        main.removeCallbacks(clearTyping); typing = false;
        if (repository != null) { repository.typing(false); repository.stop(); }
    }
    private void merge(ServerMessage message) {
        ServerMessage old = messages.get(message.seq);
        if (old == null || message.revision >= old.revision) messages.put(message.seq, message);
    }
    public void refresh() {
        if (repository == null) return;
        if (loading) { dirty = true; return; }
        long known = messages.isEmpty() ? 0 : messages.lastKey();
        fetch(null, false, known, generation);
    }
    public void older() {
        if (browseQuery != null) { if (!browsing && browseNext != null) loadBrowse(true); return; }
        if (repository != null && !loading && next != null) fetch(next, true, 0, generation);
    }
    private void fetch(String cursor, boolean older, long known, int epoch) {
        loading = true; publish();
        repository.history(cursor, (page, problem) -> {
            if (epoch != generation) return;
            loading = false;
            if (problem != null) { error = problem; publish(); return; }
            error = null;
            for (ServerMessage item : page.items) merge(item);
            if (!historyInitialized || older) next = page.next;
            historyInitialized = true;
            publish();
            if (!older && known > 0 && !page.items.isEmpty() && page.items.get(0).seq > known && page.next != null) {
                fetch(page.next, false, known, epoch);
            } else if (dirty) { dirty = false; refresh(); }
        });
    }
    public boolean send(String text) {
        if (repository == null || pendingId != null || transferBusy) return false;
        if (text.trim().isEmpty() || text.codePointCount(0, text.length()) > 4000) {
            error = "Tin nhắn cần có từ 1 đến 4.000 ký tự"; publish(); return false;
        }
        pendingId = UUID.randomUUID().toString(); pendingText = text;
        pendingForward = null; pendingFile = null;
        try {
            pendingBody = new org.json.JSONObject().put("type", "TEXT").put("text", text).put("clientMessageId", pendingId);
            if (reply != null) pendingBody.put("replyToMessageId", reply.id);
            reply = null;
        } catch (org.json.JSONException e) { throw new IllegalStateException(e); }
        retry(); return true;
    }
    public void dropPending() {
        if (sending) return;
        pendingText = null; pendingId = null; pendingBody = null; pendingFile = null;
        pendingForward = null; attachmentId = null; error = null; savePending(); publish(); refresh();
    }
    public void retry() {
        if (repository == null || pendingId == null || sending) return;
        savePending(); sending = true; error = null; publish();
        final int epoch = generation;
        ServerChatRepository.Result<ServerMessage> complete = (value, problem) -> {
            if (epoch != generation) return;
            sending = false; transferBusy = false; transferStatus = null;
            if (problem == null) {
                merge(value); pendingText = null; pendingId = null; pendingFile = null;
                pendingForward = null; pendingBody = null; attachmentId = null;
            } else error = problem;
            savePending(); publish(); if (browseQuery != null) loadBrowse(false);
        };
        if (pendingForward != null) repository.forward(pendingForward, pendingId, complete);
        else if (pendingFile != null && attachmentId == null) {
            transferBusy = true; transferStatus = "Đang tải file lên…"; publish();
            fileTransfer = repository.fileTransfer(resolver);
            repository.task(() -> fileTransfer.upload(pendingFile, percent -> main.post(() -> {
                if (epoch == generation) { transferStatus = "Đang tải lên · " + percent + "%"; publish(); }
            })), (id, problem) -> {
                if (epoch != generation) return;
                if (problem != null) { complete.accept(null, problem); return; }
                attachmentId = id;
                try {
                    pendingBody = new org.json.JSONObject().put("type", "FILE").put("clientMessageId", pendingId)
                            .put("attachmentIds", new org.json.JSONArray().put(id));
                } catch (org.json.JSONException e) { complete.accept(null, e.getMessage()); return; }
                savePending(); repository.sendBody(pendingBody, complete);
            });
        } else repository.sendBody(pendingBody, complete);
    }
    public void recall(ServerMessage message) {
        if (repository == null || message.recalled || !message.senderId.equals(userId())) return;
        final int epoch = generation;
        repository.recall(message.id, (value, problem) -> {
            if (epoch != generation) return;
            if (value != null) merge(value); error = problem; publish();
        });
    }
    public void read(long seq) {
        if (!visible || browseQuery != null || repository == null || seq <= readThrough) return;
        long before = readThrough; readThrough = seq; final int epoch = generation;
        repository.read(seq, (value, problem) -> {
            if (epoch != generation) return;
            if (problem != null && readThrough == seq) readThrough = before;
        });
    }
    public void typing(boolean active) { if (visible && repository != null) repository.typing(active); }
    @Override protected void onCleared() {
        main.removeCallbacksAndMessages(null);
        if (fileTransfer != null) fileTransfer.cancel();
        if (repository != null) repository.close();
    }
}