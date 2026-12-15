package com.example.androidmessageapp.feature.chat.ui;

import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.feature.chat.data.ChatFailure;
import com.example.androidmessageapp.feature.chat.model.MessageRow;
import com.example.androidmessageapp.feature.chat.model.SendTextRequest;
import java.util.Collections;
import java.util.UUID;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatMessageAdapterAndroidTest {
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
