package com.example.androidmessageapp.feature.chat.ui;

import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.Button;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChatReactionSheetAndroidTest {
    @Test public void selectedEmojiKeepsOriginalColorAndCanBeRemoved() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            var context = new ContextThemeWrapper(instrumentation.getTargetContext(), R.style.Theme_AndroidMessageApp);
            ChatActionSheet sheet = new ChatActionSheet(context, null);
            AtomicInteger removed = new AtomicInteger();
            Button mine = sheet.reaction("heart", R.string.chat_reaction_heart, true, removed::incrementAndGet);
            Button other = sheet.reaction("like", R.string.chat_reaction_like, false, () -> fail());
            assertTrue(mine.isSelected()); assertFalse(other.isSelected());
            assertEquals(View.LAYER_TYPE_NONE, mine.getLayerType());
            assertEquals(1f, mine.getAlpha(), 0f);
            assertEquals(ChatMessageFormat.reactionEmoji("heart"), mine.getText().toString());
            assertEquals(context.getString(R.string.chat_remove_reaction, context.getString(R.string.chat_reaction_heart)),
                    mine.getContentDescription());
            assertEquals(context.getString(R.string.chat_reaction_like), other.getContentDescription());
            assertTrue(mine.isEnabled()); assertTrue(mine.performClick()); assertEquals(1, removed.get());
        });
    }
}
