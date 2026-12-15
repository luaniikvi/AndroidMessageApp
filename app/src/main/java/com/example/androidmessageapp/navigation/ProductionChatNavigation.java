package com.example.androidmessageapp.navigation;

import com.example.androidmessageapp.di.ShellBootstrap;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.FileProvider;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import com.example.androidmessageapp.feature.chat.data.AttachmentModels;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.ui.AttachmentOpenRules;
import com.example.androidmessageapp.feature.chat.ui.ChatNavigation;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.network.SessionStore;
import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Lives only as long as its chat Activity. Every callback is fenced to the owning session. */
public final class ProductionChatNavigation implements ChatNavigation, DefaultLifecycleObserver {
    private final ComponentActivity activity;
    private final SessionStore sessions;
    private final long identity;
    private final ShellBootstrap shell;
    private final Set<Runnable> pending = new HashSet<>();
    private final Runnable cleanup;
    private boolean closed;

    public ProductionChatNavigation(Context context, SessionStore sessions) {
        if (!(context instanceof ComponentActivity)) throw new IllegalArgumentException("Activity required");
        activity = (ComponentActivity) context;
        this.sessions = sessions;
        identity = sessions.identityEpoch();
        shell = ShellBootstrap.current();
        if (shell == null) throw new IllegalStateException("Shell unavailable");
        cleanup = () -> activity.runOnUiThread(this::close);
        sessions.addCleanup(cleanup);
        activity.getLifecycle().addObserver(this);
    }

    private boolean active() {
        return !closed && sessions.identityEpoch() == identity && sessions.snapshot().authenticated
                && ShellBootstrap.current() == shell;
    }
    private void open(Route route) { if (active()) shell.navigator().open(route); }
    @Override public void openGroup(String id) { open(Route.of(Route.Name.GroupDetails, id)); }
    @Override public void openPoll(String id) { open(Route.of(Route.Name.PollDetails, id)); }
    @Override public void startCall(String id, CallMode mode) { open(new Route(Route.Name.StartCall, id, mode.name())); }
    @Override public void conversationPicked(String requestId, String id) { open(Route.of(Route.Name.Chat, id)); }

    @Override public Subscription pickConversation(String requestId, Consumer<String> result) {
        if (!active()) { result.accept(null); return Subscription.NONE; }
        java.util.concurrent.atomic.AtomicBoolean finished = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable cancel = () -> {
            if (!finished.compareAndSet(false, true)) return;
            com.example.androidmessageapp.di.SocialFeature.deliverPicker(requestId, null);
        };
        pending.add(cancel);
        shell.navigator().pickConversation(requestId, id -> {
            pending.remove(cancel);
            if (!finished.compareAndSet(false, true)) return;
            if (active()) result.accept(id);
        }, finished::get);
        return () -> activity.runOnUiThread(() -> { pending.remove(cancel); cancel.run(); });
    }

    @Override public Subscription pickAttachment(String requestId, Consumer<Uri> result) {
        if (!active()) { result.accept(null); return Subscription.NONE; }
        boolean[] finished = {false};
        // No lifecycle registration here: picking can be requested after STARTED. Explicitly
        // unregister on cancellation/destroy and never retain this host in the Application.
        java.util.concurrent.atomic.AtomicReference<ActivityResultLauncher<String[]>> launcher =
                new java.util.concurrent.atomic.AtomicReference<>();
        Runnable cancel = () -> {
            if (finished[0]) return;
            finished[0] = true;
            launcher.get().unregister();
        };
        launcher.set(activity.getActivityResultRegistry().register("chat-file-" + UUID.randomUUID(),
                new ActivityResultContracts.OpenDocument(), uri -> {
                    pending.remove(cancel);
                    if (finished[0]) return;
                    finished[0] = true;
                    launcher.get().unregister();
                    if (active()) result.accept(uri);
                }));
        pending.add(cancel);
        try { launcher.get().launch(AttachmentOpenRules.pickerMimeTypes()); }
        catch (RuntimeException failure) { pending.remove(cancel); cancel.run(); throw failure; }
        return () -> activity.runOnUiThread(() -> { pending.remove(cancel); cancel.run(); });
    }

    @Override public void openAttachment(File file, AttachmentModels.Metadata metadata) {
        if (!active() || file == null || metadata == null) return;
        AttachmentOpenRules.Target target;
        try {
            target = AttachmentOpenRules.inspect(file, activity.getCacheDir());
        } catch (IOException error) {
            notice(R.string.chat_attachment_unavailable);
            return;
        }
        if (target.status == AttachmentOpenRules.Status.MISSING) {
            notice(R.string.chat_attachment_missing);
            return;
        }
        File canonical = target.file;
        Uri uri;
        try {
            uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".attachments", canonical);
        } catch (IllegalArgumentException error) {
            notice(R.string.chat_attachment_unavailable);
            return;
        }
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, metadata.mimeType)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(view);
        } catch (ActivityNotFoundException error) {
            notice(R.string.chat_attachment_no_viewer);
        } catch (SecurityException error) {
            notice(R.string.chat_attachment_unavailable);
        }
    }

    private void notice(int message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }

    private void close() {
        if (closed) return;
        closed = true;
        for (Runnable cancel : new java.util.ArrayList<>(pending)) cancel.run();
        pending.clear();
        sessions.removeCleanup(cleanup);
        activity.getLifecycle().removeObserver(this);
    }
    @Override public void onSurfaceClosed() { close(); }
    @Override public void onDestroy(LifecycleOwner owner) { close(); }
}
