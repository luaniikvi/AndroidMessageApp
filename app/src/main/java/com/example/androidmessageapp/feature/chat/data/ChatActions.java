package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import com.example.androidmessageapp.feature.chat.model.ChatValues;
import java.util.UUID;

/** Immutable commands; adapter maps exact v1 routes and reloads GET /messages/{id}
 * after reaction/pin projections (which carry no revision). Never fabricate a revision.
 * Server enforces actor/membership; UI eligibility is only a convenience.
 */
public final class ChatActions {
    public enum Kind { RECALL, FORWARD, PIN, UNPIN, REACT, UNREACT }
    public interface Api {
        Subscription execute(SessionScope session, Command command,
                ChatApi.Callback<ChatMessage> callback);
    }
    public static final class Command {
        public final Kind kind;
        public final String messageId, conversationId, targetConversationId, clientMessageId, emoji;
        private Command(Kind kind, ChatMessage message, String target, String emoji) {
            if (message.recalled && kind != Kind.RECALL)
                throw new IllegalArgumentException("Recalled message");
            if (kind == Kind.FORWARD && message.type == ChatMessage.Type.POLL)
                throw new IllegalArgumentException("Poll cannot be forwarded");
            if (kind == Kind.REACT || kind == Kind.UNREACT)
                new ChatMessage.ReactionCount(emoji, 1, true);
            this.kind = kind;
            messageId = message.id;
            conversationId = message.conversationId;
            targetConversationId = kind == Kind.FORWARD ? ChatValues.id(target) : null;
            clientMessageId = kind == Kind.FORWARD ? UUID.randomUUID().toString() : null;
            this.emoji = emoji;
        }
    }
    public static Command command(Kind kind, ChatMessage message, String target, String emoji) {
        return new Command(java.util.Objects.requireNonNull(kind), message, target, emoji);
    }
    public static Command toggleReaction(ChatMessage message, String emoji) {
        for (ChatMessage.ReactionCount reaction : message.reactions) {
            if (reaction.mine && reaction.emoji.equals(emoji))
                return command(Kind.UNREACT, message, null, emoji);
        }
        return command(Kind.REACT, message, null, emoji);
    }
    /** No clipboard persistence in core. Host uses sensitive clipboard flag where supported. */
    public static String copy(ChatMessage message) {
        if (message.recalled) throw new IllegalArgumentException("Recalled message");
        return message.text;
    }
    public static String reply(ChatMessage message) { return message.id; }
    private ChatActions() { }
}
