package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;
import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.ChatMedia;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.platform.VoiceEnvelope;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Media rendering without joining a conversation or sending read receipts. */
public final class ChatMediaViews implements AutoCloseable {
    private final ChatMedia source;
    private final String conversation;
    private final List<Subscription> previewRequests = new ArrayList<>();
    private VoicePlayback previewAudio;
    private CustomTarget<File> audioRequest;
    private RequestManager requests;
    private ChatPhotoViewer viewer;

    public ChatMediaViews(Context context, String actor, String conversation) {
        this(ChatMedia.resolve(context, actor), conversation);
    }

    public ChatMediaViews(ChatMedia source, String conversation) {
        this.source = source;
        this.conversation = conversation;
    }

    static ImageView addImage(LinearLayout parent, ChatMessage.Attachment file) {
        Context context = parent.getContext();
        ImageView image = new ImageView(context);
        float density = context.getResources().getDisplayMetrics().density;
        int edge = Math.round(192 * density);
        image.setContentDescription(file.fileName);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(context.getColor(R.color.messy_outline));
        shape.setCornerRadius(15 * density);
        image.setBackground(shape);
        image.setClipToOutline(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(edge, edge);
        if (parent.getChildCount() > 0) params.topMargin = Math.round(4 * density);
        parent.addView(image, params);
        return image;
    }

    Subscription bind(ImageView view, ChatMessage.Attachment file) {
        return bind(view, file, true);
    }

    Subscription bind(ImageView view, ChatMessage.Attachment file, boolean openViewer) {
        if (source == null) return Subscription.NONE;
        ChatMedia.Item item = source.item(view.getContext(), conversation, file);
        if (item == null) return Subscription.NONE;
        RequestManager manager = Glide.with(view.getContext().getApplicationContext());
        int edge = view.getLayoutParams().width;
        manager.asBitmap().load(item).override(edge, edge).centerCrop()
                .diskCacheStrategy(DiskCacheStrategy.ALL).dontAnimate()
                .error(android.R.drawable.ic_menu_report_image).into(view);
        if (openViewer) view.setOnClickListener(v -> {
            if (!source.active() || !v.isAttachedToWindow()) return;
            if (viewer != null) viewer.dismiss();
            viewer = new ChatPhotoViewer(view, item);
            viewer.setOnDismissListener(dialog -> { if (dialog == viewer) viewer = null; });
            viewer.show();
        });
        return () -> {
            view.setOnClickListener(null);
            manager.clear(view);
        };
    }

    public void updateSnapshot(androidx.recyclerview.widget.RecyclerView list, boolean direct,
            java.util.Map<String,String> names, List<MessageRow> rows) {
        ChatMessageAdapter adapter = (ChatMessageAdapter) list.getAdapter();
        adapter.setParticipants(direct, names);
        if (adapter.hasSameRows(rows)) return;
        boolean atEnd = !list.canScrollVertically(1);
        adapter.submitList(rows, () -> {
            if (atEnd && list.getAdapter() == adapter) list.scrollToPosition(rows.size()-1);
        });
    }

    public androidx.recyclerview.widget.RecyclerView snapshot(Context context, String actor,
            String title, boolean direct, java.util.Map<String,String> names,
            java.util.function.Consumer<Boolean> callBack, List<MessageRow> rows) {
        androidx.recyclerview.widget.RecyclerView list = new androidx.recyclerview.widget.RecyclerView(context);
        ChatMessageAdapter adapter = new ChatMessageAdapter();
        adapter.attachTimeline(list, actor);
        adapter.directName(title);
        adapter.setParticipants(direct, names);
        adapter.callBack(callBack);
        adapter.setActions(new ChatMessageAdapter.Actions() {
            public void retry(com.example.androidmessageapp.feature.chat.model.MessageRow row) {}
            public void openPoll(ChatMessage message) {}
            public void select(ChatMessage message) {}
            public void copy(ChatMessage message) {}
            public void messageMenu(View anchor, ChatMessage message) {}
            public boolean supportsMedia() { return source != null && source.active(); }
            public boolean bindPreview(LinearLayout parent, ChatMessage.Attachment file) {
                return file.mimeType.startsWith("audio/") && addPreview(parent, file);
            }
            public Subscription loadImage(ImageView view, ChatMessage.Attachment file) {
                return bind(view, file);
            }
            public Subscription thumbnail(ImageView view, ChatMessage.Attachment file) {
                return bind(view, file, false);
            }
        });
        adapter.submitList(rows);
        list.scrollToPosition(rows.size() - 1);
        return list;
    }

    public boolean addPreview(LinearLayout parent, ChatMessage.Attachment file) {
        if (source == null || !source.active()) return false;
        if (file.mimeType.startsWith("image/")) {
            previewRequests.add(bind(addImage(parent, file), file));
            return true;
        }
        if (!file.mimeType.startsWith("audio/")) return false;
        Context context = parent.getContext();
        if (previewAudio == null) {
            previewAudio = new VoicePlayback(context, () -> failed(context));
            requests = Glide.with(context.getApplicationContext());
        }
        View clip = LayoutInflater.from(context).inflate(R.layout.chat_message_play, parent, false);
        Button play = clip.findViewById(R.id.chat_voice_play);
        VoiceWaveform wave = clip.findViewById(R.id.chat_voice_seek);
        wave.setBars(VoiceEnvelope.preview(file.fileName));
        previewRequests.add(previewAudio.bind(file.id, play, wave, clip.findViewById(R.id.chat_voice_duration),
                VoiceEnvelope.duration(file.fileName), R.string.chat_voice_play));
        play.setOnClickListener(v -> {
            ChatMedia.Item item = source.item(context, conversation, file);
            if (item == null) return;
            if (audioRequest != null) requests.clear(audioRequest);
            audioRequest = new CustomTarget<File>() {
                @Override public void onResourceReady(File data, Transition<? super File> transition) {
                    if (this == audioRequest && source.active()) previewAudio.toggle(file.id, data);
                }
                @Override public void onLoadFailed(Drawable ignored) { failed(context); }
                @Override public void onLoadCleared(Drawable ignored) { }
            };
            requests.downloadOnly().load(item).into(audioRequest);
        });
        parent.addView(clip);
        return true;
    }

    private static void failed(Context context) {
        Toast.makeText(context, R.string.chat_voice_playback_failed, Toast.LENGTH_SHORT).show();
    }

    @Override public void close() {
        if (viewer != null) viewer.dismiss();
        viewer = null;
        for (Subscription request : previewRequests) request.close();
        previewRequests.clear();
        if (audioRequest != null) requests.clear(audioRequest);
        audioRequest = null;
        if (previewAudio != null) previewAudio.release();
        previewAudio = null;
    }
}
