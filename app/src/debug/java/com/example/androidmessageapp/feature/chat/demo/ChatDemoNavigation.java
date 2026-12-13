package com.example.androidmessageapp.feature.chat.demo;

import android.net.Uri;
import com.example.androidmessageapp.feature.chat.data.Subscription;
import com.example.androidmessageapp.feature.chat.ui.ChatNavigation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Inspectable callback sink for the MAIN/BUBBLE preview; it performs no navigation itself. */
public final class ChatDemoNavigation implements ChatNavigation {
    public final List<String> openedGroups = new ArrayList<>();
    public final List<String> openedPolls = new ArrayList<>();
    public final List<String> calls = new ArrayList<>();
    public final List<String> openedAttachments = new ArrayList<>();
    @Override public void openAttachment(java.io.File privateFile,
            com.example.androidmessageapp.feature.chat.data.AttachmentModels.Metadata metadata) {
        openedAttachments.add(metadata.id);
    }
    private final List<Request> requests = new ArrayList<>();
    private final List<AttachmentRequest> attachmentRequests = new ArrayList<>();

    @Override public void openGroup(String conversationId) { openedGroups.add(conversationId); }
    @Override public void openPoll(String pollId) { openedPolls.add(pollId); }
    @Override public void startCall(String conversationId, CallMode mode) {
        calls.add(conversationId + ":" + mode.name());
    }
    @Override public void conversationPicked(String requestId, String conversationId) {
        openedGroups.add(requestId + ":" + conversationId);
    }
    @Override public Subscription pickConversation(String requestId, Consumer<String> result) {
        Request request = new Request(requestId, result); requests.add(request); return request;
    }
    @Override public Subscription pickAttachment(String requestId, Consumer<Uri> result) {
        AttachmentRequest request = new AttachmentRequest(requestId, result);
        attachmentRequests.add(request); return request;
    }

    public List<String> pendingRequestIds() {
        List<String> ids = new ArrayList<>();
        for (Request request : requests) if (!request.closed) ids.add(request.id);
        return Collections.unmodifiableList(ids);
    }

    public void choose(String requestId, String conversationId) {
        for (Request request : new ArrayList<>(requests)) {
            if (request.id.equals(requestId) && !request.closed) { request.result.accept(conversationId); return; }
        }
    }

    public void chooseAttachment(String requestId, Uri uri) {
        for (AttachmentRequest request : new ArrayList<>(attachmentRequests)) {
            if (request.id.equals(requestId) && !request.closed) { request.result.accept(uri); return; }
        }
    }

    private static final class Request implements Subscription {
        final String id; final Consumer<String> result; boolean closed;
        Request(String id, Consumer<String> result) { this.id = id; this.result = result; }
        @Override public void close() { closed = true; }
    }

    private static final class AttachmentRequest implements Subscription {
        final String id; final Consumer<Uri> result; boolean closed;
        AttachmentRequest(String id, Consumer<Uri> result) { this.id = id; this.result = result; }
        @Override public void close() { closed = true; }
    }
}
