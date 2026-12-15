package com.example.androidmessageapp.feature.chat;

import com.example.androidmessageapp.feature.chat.demo.ChatDemoNavigation;
import com.example.androidmessageapp.feature.chat.ui.ChatNavigation;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ChatDemoNavigationTest {
    @Test public void callbackSinkRecordsCallsAndClosesPicker() {
        ChatDemoNavigation navigation = new ChatDemoNavigation();
        String room = UUID.randomUUID().toString();
        navigation.openGroup(room);
        navigation.startCall(room, ChatNavigation.CallMode.VIDEO);
        assertEquals(room, navigation.openedGroups.get(0));
        assertEquals(room + ":VIDEO", navigation.calls.get(0));
        final String requestId = UUID.randomUUID().toString();
        navigation.pickConversation(requestId, chosen -> navigation.conversationPicked(requestId, chosen));
        assertTrue(navigation.pendingRequestIds().contains(requestId));
        navigation.choose(requestId, room);
        assertTrue(navigation.openedGroups.get(1).endsWith(":" + room));
        final String attachmentRequest = UUID.randomUUID().toString();
        final boolean[] attachmentChosen = { false };
        navigation.pickAttachment(attachmentRequest, uri -> attachmentChosen[0] = true);
        navigation.chooseAttachment(attachmentRequest, null);
        assertTrue(attachmentChosen[0]);
    }
}
