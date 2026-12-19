package com.example.androidmessageapp.feature.chat.data;

import android.content.Context;
import com.bumptech.glide.Glide;
import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.Options;
import com.bumptech.glide.load.data.DataFetcher;
import com.bumptech.glide.load.model.ModelLoader;
import com.bumptech.glide.load.model.ModelLoaderFactory;
import com.bumptech.glide.load.model.MultiModelLoaderFactory;
import com.bumptech.glide.signature.ObjectKey;
import com.example.androidmessageapp.core.network.Api;
import com.example.androidmessageapp.core.network.AttachmentDownloadClient;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.BooleanSupplier;

/** Authenticated chat attachments only. Glide stores original data in its private bounded disk cache. */
public final class ChatMedia {
    public interface Host { ChatMedia chatMedia(String actorId); }
    interface Download { Api.Task fetch(AttachmentDownloadClient.Request request, Api.Callback callback); }
    private final String namespace;
    private final Download download;
    private final BooleanSupplier active;
    private static boolean registered;

    ChatMedia(String namespace, Download download, BooleanSupplier active) {
        this.namespace = namespace;
        this.download = download;
        this.active = active;
    }

    public static ChatMedia resolve(Context context, String actor) {
        Context app = context.getApplicationContext();
        return app instanceof Host ? ((Host) app).chatMedia(actor) : null;
    }

    public boolean active() { return active.getAsBoolean(); }

    public Item item(Context context, String conversation, ChatMessage.Attachment file) {
        if (!active() || file.purpose != ChatMessage.Purpose.CHAT) return null;
        register(context);
        return new Item(this, conversation, file);
    }

    private static synchronized void register(Context context) {
        if (registered) return;
        Glide.get(context).getRegistry().prepend(Item.class, InputStream.class, new Factory());
        registered = true;
    }

    public static final class Item {
        private final ChatMedia source;
        private final ChatMessage.Attachment file;
        private final String key;

        Item(ChatMedia source, String conversation, ChatMessage.Attachment file) {
            this.source = source;
            this.file = file;
            key = source.namespace + "/" + conversation + "/" + file.id + "/" + file.mimeType + "/" + file.sizeBytes;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Item && key.equals(((Item) other).key);
        }
        @Override public int hashCode() { return key.hashCode(); }
    }

    private static final class Factory implements ModelLoaderFactory<Item, InputStream>, ModelLoader<Item, InputStream> {
        @Override public ModelLoader<Item, InputStream> build(MultiModelLoaderFactory unused) { return this; }
        @Override public void teardown() { }
        @Override public boolean handles(Item item) { return item.source.active(); }
        @Override public LoadData<InputStream> buildLoadData(Item item, int width, int height, Options options) {
            return new LoadData<>(new ObjectKey(item.key), new Fetch(item));
        }
    }

    private static final class Fetch implements DataFetcher<InputStream> {
        private final Item item;
        private volatile boolean cancelled;
        private volatile Api.Task task;

        Fetch(Item item) { this.item = item; }

        @Override public void loadData(Priority priority, DataCallback<? super InputStream> callback) {
            ChatMessage.Attachment file = item.file;
            try {
                AttachmentDownloadClient.Request request =
                        new AttachmentDownloadClient.Request(file.id, file.mimeType, file.sizeBytes);
                Api.Task started = item.source.download.fetch(request, (bytes, error) -> {
                    if (cancelled) return;
                    if (!item.source.active() || error != null || !(bytes instanceof byte[])
                            || ((byte[]) bytes).length != file.sizeBytes) {
                        callback.onLoadFailed(new IOException("Chat media unavailable"));
                    } else callback.onDataReady(new ByteArrayInputStream((byte[]) bytes));
                });
                task = started;
                if (cancelled) started.cancel();
            } catch (RuntimeException unavailable) {
                if (!cancelled) callback.onLoadFailed(new IOException("Chat media unavailable"));
            }
        }

        @Override public void cancel() {
            cancelled = true;
            Api.Task ongoing = task;
            if (ongoing != null) ongoing.cancel();
        }
        @Override public void cleanup() { task = null; }
        @Override public Class<InputStream> getDataClass() { return InputStream.class; }
        @Override public DataSource getDataSource() { return DataSource.REMOTE; }
    }
}
