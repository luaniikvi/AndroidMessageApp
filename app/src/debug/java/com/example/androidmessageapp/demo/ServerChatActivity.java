package com.example.androidmessageapp.demo;

import android.os.Bundle;
import android.net.Uri;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.content.Intent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.EditText;
import android.widget.Toast;
import android.os.Handler;
import android.os.Looper;
import android.content.SharedPreferences;
import android.view.View;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.text.TextWatcher;
import android.text.Editable;
import android.graphics.drawable.GradientDrawable;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.androidmessageapp.databinding.ServerChatActivityBinding;
import com.example.androidmessageapp.databinding.ServerChatItemBinding;
import com.google.android.material.color.MaterialColors;
import java.util.ArrayList;
import java.util.List;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Debug entry for the N2 backend. Production authentication remains an N1/N3 integration. */
public final class ServerChatActivity extends AppCompatActivity {
    private ServerChatActivityBinding binding;
    private ServerChatViewModel model;
    private LinearLayoutManager layout;
    private Messages adapter;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long lastTyping;
    private boolean started;
    private boolean requestedOlder;
    private int anchor;
    private int anchorTop;
    private String draftAccount;
    private String lastViewLabel;
    private SharedPreferences prefs;
    private ServerMessage.Attachment downloadFile;
    private final ActivityResultLauncher<String[]> pickFile = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                    catch (SecurityException ignored) { }
                    model.sendFile(uri);
                }
            });
    private final ActivityResultLauncher<String> saveFile = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("*/*"), uri -> {
                if (uri != null && downloadFile != null) model.download(downloadFile, uri);
            });
    private final Runnable typingOff = () -> model.typing(false);
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        EdgeToEdge.enable(this);
        binding = ServerChatActivityBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        model = new ViewModelProvider(this).get(ServerChatViewModel.class);
        model.resolver(getApplicationContext().getContentResolver());
        if (saved != null && saved.containsKey("downloadFile")) try {
            downloadFile = new ServerMessage.Attachment(new org.json.JSONObject(saved.getString("downloadFile")));
        } catch (org.json.JSONException ignored) { }
        prefs = getSharedPreferences("server-chat-demo", MODE_PRIVATE);
        model.storage(prefs);
        if (saved == null) {
            binding.serverAddress.setText(prefs.getString("address", "http://127.0.0.1:3102"));
            binding.account.setSelection(prefs.getInt("account", 0));
        }
        draftAccount = saved == null ? selectedAccount() : saved.getString("draftAccount", "alice");
        if (saved == null) binding.composer.setText(prefs.getString("draft-" + draftAccount, ""));
        layout = new LinearLayoutManager(this);
        layout.setStackFromEnd(true);
        binding.messages.setLayoutManager(layout);
        adapter = new Messages();
        binding.messages.setAdapter(adapter);
        binding.messages.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView view, int dx, int dy) { markVisible(); }
        });
        binding.connect.setOnClickListener(v -> {
            prefs.edit().putString("draft-" + draftAccount, binding.composer.getText().toString()).apply();
            String user = selectedAccount();
            if (!user.equals(draftAccount)) binding.composer.setText(prefs.getString("draft-" + user, ""));
            draftAccount = user;
            prefs.edit().putString("address", binding.serverAddress.getText().toString().trim())
                    .putInt("account", binding.account.getSelectedItemPosition()).apply();
            model.connect(binding.serverAddress.getText().toString().trim(), user);
        });
        binding.send.setOnClickListener(v -> {
            if (model.send(binding.composer.getText().toString())) {
                binding.composer.setText(""); model.typing(false);
            }
        });
        binding.attach.setOnClickListener(v -> pickFile.launch(new String[]{
                "image/jpeg", "image/png", "application/pdf", "text/plain",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/zip"}));
        binding.dropPending.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Bỏ lượt gửi lại?")
                .setMessage("Nếu kết nối bị ngắt sau khi server lưu, tin có thể đã gửi thành công. Hãy kiểm tra lịch sử trước khi gửi lại nội dung.")
                .setNegativeButton("Giữ lại", null).setPositiveButton("Bỏ lượt gửi lại",
                        (dialog, which) -> model.dropPending()).show());
        binding.replyContext.setOnClickListener(v -> model.clearReply());
        binding.search.setOnClickListener(v -> {
            EditText input = new EditText(this); input.setHint("Từ khóa trong hội thoại");
            new AlertDialog.Builder(this).setTitle("Tìm tin nhắn").setView(input)
                    .setNegativeButton("Đóng", null).setPositiveButton("Tìm",
                    (dialog, which) -> model.browser(input.getText().toString(), false)).show();
        });
        binding.pins.setOnClickListener(v -> model.browser("", true));
        binding.backToChat.setOnClickListener(v -> model.chat());
        binding.retry.setOnClickListener(v -> model.retry());
        binding.older.setOnClickListener(v -> {
            requestedOlder = true;
            anchor = layout.findFirstVisibleItemPosition();
            View first = layout.findViewByPosition(anchor);
            anchorTop = first == null ? 0 : first.getTop();
            model.older();
        });
        binding.composer.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                main.removeCallbacks(typingOff);
                if (s.length() == 0) model.typing(false);
                else {
                    if (android.os.SystemClock.elapsedRealtime() - lastTyping > 1500) {
                        lastTyping = android.os.SystemClock.elapsedRealtime(); model.typing(true);
                    }
                    main.postDelayed(typingOff, 3000);
                }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        model.state().observe(this, state -> {
            boolean changingMode = !java.util.Objects.equals(lastViewLabel, state.viewLabel);
            lastViewLabel = state.viewLabel;
            int oldCount = adapter.getItemCount();
            boolean atEnd = oldCount == 0 || layout.findLastVisibleItemPosition() >= oldCount - 2;
            binding.connection.setText(state.connection);
            binding.replyContext.setVisibility(state.reply == null ? View.GONE : View.VISIBLE);
            binding.replyContext.setText(state.reply == null ? "" : "Trả lời · " + state.reply + "  ×");
            binding.viewLabel.setVisibility(state.viewLabel == null ? View.GONE : View.VISIBLE);
            binding.viewLabel.setText(state.viewLabel == null ? "" : state.viewLabel
                    + (state.items.isEmpty() ? " · Không có tin nhắn" : ""));
            binding.backToChat.setVisibility(state.viewLabel == null ? View.GONE : View.VISIBLE);
            binding.transfer.setVisibility(state.transfer == null ? View.GONE : View.VISIBLE);
            binding.transfer.setText(state.transfer);
            binding.attach.setEnabled(model.connectedOnce() && state.pending == null && !model.busyFile());
            binding.search.setEnabled(model.connectedOnce());
            binding.pins.setEnabled(model.connectedOnce());
            binding.error.setVisibility(state.error == null ? View.GONE : View.VISIBLE);
            binding.error.setText(state.error);
            binding.older.setVisibility(state.older ? View.VISIBLE : View.GONE);
            binding.typing.setVisibility(state.typing ? View.VISIBLE : View.GONE);
            binding.pendingPanel.setVisibility(state.pending == null ? View.GONE : View.VISIBLE);
            binding.pendingText.setText(state.pending == null ? "" :
                    (state.sending ? "Đang gửi · " : "Chưa gửi được · ") + state.pending);
            binding.dropPending.setVisibility(state.sending ? View.GONE : View.VISIBLE);
            binding.retry.setEnabled(!state.sending);
            binding.retry.setVisibility(state.sending ? View.GONE : View.VISIBLE);
            binding.send.setEnabled(model.connectedOnce() && state.pending == null);
            binding.connect.setEnabled(!state.sending && state.pending == null && !model.busyFile());
            binding.composer.setEnabled(model.connectedOnce() && state.pending == null);
            adapter.update(state.items);
            if (changingMode && !state.items.isEmpty()) {
                binding.messages.scrollToPosition(state.viewLabel == null ? state.items.size() - 1 : 0);
                requestedOlder = false;
            } else if (requestedOlder && state.items.size() > oldCount) {
                layout.scrollToPositionWithOffset(Math.max(0, anchor)
                        + (state.viewLabel == null ? state.items.size() - oldCount : 0), anchorTop);
                requestedOlder = false;
            } else if (state.viewLabel == null && atEnd && state.items.size() > oldCount && !state.items.isEmpty()) {
                binding.messages.scrollToPosition(state.items.size() - 1);
            }
            if (state.error != null) requestedOlder = false;
            binding.messages.post(this::markVisible);
        });
    }
    private String selectedAccount() { return binding.account.getSelectedItemPosition() == 0 ? "alice" : "bob"; }
    private void markVisible() {
        if (!started) return;
        int last = layout.findLastCompletelyVisibleItemPosition();
        if (last < 0) last = layout.findLastVisibleItemPosition();
        if (last >= 0 && last < adapter.values.size()) model.read(adapter.values.get(last).seq);
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        if (downloadFile != null) try {
            out.putString("downloadFile", new org.json.JSONObject().put("id", downloadFile.id)
                    .put("fileName", downloadFile.name).put("mimeType", downloadFile.mime).put("sizeBytes", downloadFile.size).toString());
        } catch (org.json.JSONException ignored) { }
        out.putString("draftAccount", draftAccount); super.onSaveInstanceState(out);
    }
    @Override protected void onStart() { super.onStart(); started = true; model.resume(); binding.messages.post(this::markVisible); }
    @Override protected void onStop() {
        started = false;
        prefs.edit().putString("draft-" + draftAccount, binding.composer.getText().toString()).apply();
        main.removeCallbacksAndMessages(null); model.pause(); super.onStop();
    }
    private final class Messages extends RecyclerView.Adapter<Row> {
        private final List<ServerMessage> values = new ArrayList<>();
        private String signature = "";
        void update(List<ServerMessage> updated) {
            StringBuilder current = new StringBuilder(model.userId());
            for (ServerMessage message : updated) current.append(message.id).append(message.revision)
                    .append(message.read).append(':').append(message.delivered).append(model.renderedText(message));
            if (signature.equals(current.toString())) return;
            signature = current.toString();
            values.clear(); values.addAll(updated); notifyDataSetChanged();
        }
        boolean same(List<ServerMessage> updated) {
            if (updated.size() != values.size()) return false;
            for (int i = 0; i < updated.size(); i++) {
                ServerMessage a = values.get(i), b = updated.get(i);
                if (!a.id.equals(b.id) || a.revision != b.revision || a.read != b.read || a.delivered != b.delivered) return false;
            }
            return true;
        }
        @Override public Row onCreateViewHolder(ViewGroup parent, int type) {
            return new Row(ServerChatItemBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }
        @Override public int getItemCount() { return values.size(); }
        @Override public void onBindViewHolder(Row holder, int position) {
            ServerMessage message = values.get(position);
            boolean mine = message.senderId.equals(model.userId());
            holder.item.row.setGravity(mine ? Gravity.END : Gravity.START);
            holder.item.content.setText(model.renderedText(message));
            int color = MaterialColors.getColor(holder.item.content, mine
                    ? com.google.android.material.R.attr.colorPrimaryContainer
                    : com.google.android.material.R.attr.colorSurfaceContainer);
            GradientDrawable background = new GradientDrawable();
            background.setColor(color); background.setCornerRadius(28);
            holder.item.content.setBackground(background);
            String time;
            try { time = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())
                    .withZone(ZoneId.systemDefault()).format(Instant.parse(message.createdAt)); }
            catch (Exception ignored) { time = ""; }
            String status = message.read > 0 ? "Đã xem" : message.delivered > 0 ? "Đã nhận" : "Đã gửi";
            holder.item.detail.setText((mine ? "Bạn" : "Người bên kia") + " · " + time + (mine ? " · " + status : ""));
            holder.item.getRoot().setOnClickListener(v -> {
                if (!message.recalled && !message.attachments.isEmpty()) chooseDownload(message);
            });
            holder.item.getRoot().setOnLongClickListener(v -> {
                if (message.recalled) return false;
                showActions(message);
                return true;
            });
        }
    }
    private void chooseDownload(ServerMessage message) {
        String[] names = message.attachments.stream().map(file -> file.name).toArray(String[]::new);
        new AlertDialog.Builder(this).setTitle("Lưu tệp").setItems(names, (dialog, index) -> {
            downloadFile = message.attachments.get(index); saveFile.launch(downloadFile.name);
        }).setNegativeButton("Đóng", null).show();
    }
    private void showActions(ServerMessage message) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add("Trả lời"); actions.add(() -> { model.reply(message); model.chat(); binding.composer.requestFocus(); });
        labels.add("Sao chép"); actions.add(() -> {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Tin nhắn", message.text));
            Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show();
        });
        labels.add("Biểu cảm"); actions.add(() -> {
            String[] names = {"👍 Thích", "❤️ Yêu thích", "😂 Cười", "😮 Ngạc nhiên", "😢 Buồn", "😠 Giận", "Gỡ biểu cảm"};
            String[] keys = {"like", "heart", "laugh", "surprise", "sad", "angry"};
            new AlertDialog.Builder(this).setTitle("Biểu cảm").setItems(names, (dialog, index) -> {
                if (index < keys.length) model.action(message, "reactions/" + keys[index], "PUT");
                else if (message.myReaction != null) model.action(message, "reactions/" + message.myReaction, "DELETE");
            }).show();
        });
        labels.add(message.pinned ? "Bỏ ghim" : "Ghim");
        actions.add(() -> model.action(message, "pins", message.pinned ? "DELETE" : "PUT"));
        if (!message.type.equals("POLL")) {
            labels.add("Chuyển tiếp vào hội thoại này");
            actions.add(() -> new AlertDialog.Builder(this).setTitle("Chuyển tiếp tin vào hội thoại hiện tại?")
                    .setMessage(message.text).setNegativeButton("Đóng", null)
                    .setPositiveButton("Chuyển tiếp", (dialog, index) -> model.forward(message)).show());
        }
        if (!message.attachments.isEmpty()) { labels.add("Lưu tệp"); actions.add(() -> chooseDownload(message)); }
        if (message.senderId.equals(model.userId())) {
            labels.add("Thu hồi");
            actions.add(() -> new AlertDialog.Builder(this).setTitle("Thu hồi tin nhắn?")
                    .setMessage(message.text).setNegativeButton("Đóng", null)
                    .setPositiveButton("Thu hồi", (dialog, index) -> model.recall(message)).show());
        }
        new AlertDialog.Builder(this).setTitle("Tin nhắn").setItems(labels.toArray(new String[0]),
                (dialog, index) -> actions.get(index).run()).show();
    }
    private static final class Row extends RecyclerView.ViewHolder {
        final ServerChatItemBinding item;
        Row(ServerChatItemBinding item) { super(item.getRoot()); this.item = item; }
    }
}