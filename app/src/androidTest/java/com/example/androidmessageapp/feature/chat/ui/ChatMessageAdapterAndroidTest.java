package com.example.androidmessageapp.feature.chat.ui;

import android.content.Context;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.time.Instant;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.feature.chat.data.ChatFailure;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import java.util.Collections;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatMessageAdapterAndroidTest {
    private static String id() { return UUID.randomUUID().toString(); }

    private static ChatMessage file(String mime, String text, boolean recalled) {
        ChatMessage.Attachment attachment = new ChatMessage.Attachment(id(), ChatMessage.Purpose.CHAT,
                "document.pdf", mime, 100, Instant.now());
        return new ChatMessage(id(), id(), id(), id(), 1, ChatMessage.Type.FILE, text,
                recalled ? Collections.emptyList() : Collections.singletonList(attachment), null, null,
                false, recalled, Collections.emptyList(), false,
                new ChatMessage.ReceiptCounts(1, 0, 0), Instant.now(), 1);
    }

    @Test public void imageQuoteKeepsCaptionAndThumbnailUntilRecall() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ChatMessage picture = file("image/jpeg", "caption", false);
        assertSame(picture.attachments.get(0), ChatMessageAdapter.photo(picture));
        assertEquals("caption", ChatMessageAdapter.quoteBody(context, picture));
        assertEquals(context.getString(R.string.chat_quote_photo),
                ChatMessageAdapter.quoteBody(context, file("image/png", null, false)));
        ChatMessage recalled = file("image/jpeg", null, true);
        assertNull(ChatMessageAdapter.photo(recalled));
        assertEquals(context.getString(R.string.chat_message_reply_recalled),
                ChatMessageAdapter.quoteBody(context, recalled));
    }

    @Test public void voiceAndDocumentUseDistinctLabels() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ChatMessage document = file("application/pdf", null, false);
        assertNull(ChatMessageAdapter.photo(document));
        assertEquals("document.pdf", ChatMessageAdapter.quoteBody(context, document));
        assertEquals(context.getString(R.string.chat_quote_voice),
                ChatMessageAdapter.quoteBody(context, file("audio/mp4", null, false)));
    }

    @Test public void draftSnapshotsKeepRowsButSendFailuresChangeThem() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            ChatMessageAdapter adapter = new ChatMessageAdapter();
            String user = UUID.randomUUID().toString();
            SendTextRequest request = new SendTextRequest(UUID.randomUUID().toString(), "hi", null);
            adapter.submitList(Collections.singletonList(MessageRow.outgoing(user, request, null)));
            assertTrue(adapter.hasSameRows(Collections.singletonList(MessageRow.outgoing(user, request, null))));
            assertFalse(adapter.hasSameRows(Collections.singletonList(
                    MessageRow.outgoing(user, request, new ChatFailure("OFFLINE")))));
            adapter.submitList(Collections.emptyList());
            assertTrue(adapter.hasSameRows(Collections.emptyList()));
        });
    }
}
