package com.example.androidmessageapp.domain.usecase;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.androidmessageapp.common.Callback;
import com.example.androidmessageapp.common.Result;
import com.example.androidmessageapp.domain.ConversationType;
import com.example.androidmessageapp.domain.ErrorCode;
import com.example.androidmessageapp.domain.model.Conversation;
import com.example.androidmessageapp.domain.model.Message;
import com.example.androidmessageapp.domain.model.User;
import com.example.androidmessageapp.domain.repository.ConversationRepositoryPort;
import com.example.androidmessageapp.domain.repository.FriendRepositoryPort;
import com.example.androidmessageapp.domain.repository.MessageRepositoryPort;
import com.example.androidmessageapp.domain.repository.UserRepositoryPort;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** Rules that used to live in Activity click listeners, now verified without a device. */
public final class UseCaseTest {

    // ---- SendMessage: input validation ----------------------------------

    @Test
    public void sendMessageRejectsBlankInputAndNeverReachesStorage() {
        RecordingMessages messages = new RecordingMessages();
        SendMessage useCase = new SendMessage(messages);

        Result<Message> result = send(useCase, "user", "conversation", "   ");

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.INVALID_INPUT, result.error());
        assertTrue(messages.sent.isEmpty());
    }

    @Test
    public void sendMessageAcceptsTheCodePointLimitInclusively() {
        RecordingMessages messages = new RecordingMessages();
        SendMessage useCase = new SendMessage(messages);

        Result<Message> atLimit = send(useCase, "user", "conversation",
                repeat('a', SendMessage.MAX_CONTENT_CODE_POINTS));
        Result<Message> overLimit = send(useCase, "user", "conversation",
                repeat('a', SendMessage.MAX_CONTENT_CODE_POINTS + 1));

        assertTrue(atLimit.isSuccess());
        assertFalse(overLimit.isSuccess());
        assertEquals(ErrorCode.INVALID_INPUT, overLimit.error());
        assertEquals(1, messages.sent.size());
    }

    @Test
    public void sendMessageCountsCodePointsNotChars() {
        RecordingMessages messages = new RecordingMessages();
        SendMessage useCase = new SendMessage(messages);
        // Each emoji is two chars but one code point: 2000 emoji = 4000 chars, 2000 code points.
        String emoji = "\uD83D\uDE00";
        int count = SendMessage.MAX_CONTENT_CODE_POINTS / 2;

        Result<Message> result = send(useCase, "user", "conversation", repeat(emoji, count));

        assertTrue(result.isSuccess());
        assertNotNull(result.value());
    }

    @Test
    public void sendMessageStoresTrimmedContent() {
        RecordingMessages messages = new RecordingMessages();
        SendMessage useCase = new SendMessage(messages);

        send(useCase, "user", "conversation", "  hello \n");

        assertEquals("hello", messages.sent.get(0));
    }

    // ---- Read use cases -------------------------------------------------

    @Test
    public void getConversationsRejectsMissingAccountWithoutQueryingStorage() {
        RecordingConversations conversations = new RecordingConversations();
        GetConversations useCase = new GetConversations(conversations);

        Result<List<Conversation>> result = capture(callback -> useCase.execute("  ", callback));

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.INVALID_INPUT, result.error());
        assertEquals(0, conversations.queries);
    }

    @Test
    public void getConversationsPassesRepositoryRowsThrough() {
        RecordingConversations conversations = new RecordingConversations();
        conversations.result = Result.success(Collections.singletonList(
                new Conversation("id", "Title", ConversationType.DIRECT, "last")));
        GetConversations useCase = new GetConversations(conversations);

        Result<List<Conversation>> result = capture(callback -> useCase.execute("user", callback));

        assertTrue(result.isSuccess());
        assertEquals(1, result.value().size());
        assertEquals("Title", result.value().get(0).title());
        assertEquals("last", result.value().get(0).lastMessage());
    }

    @Test
    public void getMessagesRejectsBlankConversationWithoutQueryingStorage() {
        RecordingMessages messages = new RecordingMessages();
        GetMessages useCase = new GetMessages(messages);

        Result<List<Message>> result = capture(callback -> useCase.execute("", callback));

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.INVALID_INPUT, result.error());
        assertEquals(0, messages.queries);
    }

    // ---- AddFriend ------------------------------------------------------

    @Test
    public void addFriendRejectsBlankEmailWithoutQueryingStorage() {
        RecordingUsers users = new RecordingUsers();
        RecordingConversations conversations = new RecordingConversations();
        AddFriend useCase = new AddFriend(users, new RecordingFriends(), conversations);

        Result<User> result = add(useCase, "me", "   ");

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.INVALID_INPUT, result.error());
        assertEquals(0, users.queries);
        assertEquals(0, conversations.creates);
    }

    @Test
    public void addFriendReportsUnknownEmailAsNotFound() {
        RecordingUsers users = new RecordingUsers();
        users.result = Result.failure(ErrorCode.NOT_FOUND);
        AddFriend useCase = new AddFriend(users, new RecordingFriends(),
                new RecordingConversations());

        Result<User> result = add(useCase, "me", "ghost@example.invalid");

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.NOT_FOUND, result.error());
    }

    @Test
    public void addFriendRefusesAddingYourself() {
        RecordingUsers users = new RecordingUsers();
        users.result = Result.success(new User("me", "me@example.invalid", "Me"));
        RecordingConversations conversations = new RecordingConversations();
        AddFriend useCase = new AddFriend(users, new RecordingFriends(), conversations);

        Result<User> result = add(useCase, "me", "me@example.invalid");

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.SELF_ACTION, result.error());
        assertEquals(0, conversations.creates);
    }

    @Test
    public void addFriendRefusesAnExistingFriendAndCreatesNoConversation() {
        RecordingUsers users = new RecordingUsers();
        users.result = Result.success(new User("friend", "friend@example.invalid", "Friend"));
        RecordingFriends friends = new RecordingFriends();
        friends.result = Result.success(Collections.singletonList(
                new User("friend", "friend@example.invalid", "Friend")));
        RecordingConversations conversations = new RecordingConversations();
        AddFriend useCase = new AddFriend(users, friends, conversations);

        Result<User> result = add(useCase, "me", "friend@example.invalid");

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.ALREADY_EXISTS, result.error());
        assertEquals(0, conversations.creates);
    }

    @Test
    public void addFriendCreatesExactlyOneDirectConversation() {
        RecordingUsers users = new RecordingUsers();
        users.result = Result.success(new User("friend", "friend@example.invalid", "Friend"));
        RecordingFriends friends = new RecordingFriends();
        friends.result = Result.success(Collections.<User>emptyList());
        RecordingConversations conversations = new RecordingConversations();
        AddFriend useCase = new AddFriend(users, friends, conversations);

        Result<User> result = add(useCase, "me", "friend@example.invalid");

        assertTrue(result.isSuccess());
        assertEquals("friend", result.value().getId());
        assertEquals(1, friends.links);
        assertEquals(1, conversations.creates);
        assertEquals("me", conversations.lastUserId);
        assertEquals("friend", conversations.lastOtherUserId);
    }

    @Test
    public void addFriendDoesNotCreateConversationWhenTheLinkFails() {
        RecordingUsers users = new RecordingUsers();
        users.result = Result.success(new User("friend", "friend@example.invalid", "Friend"));
        RecordingFriends friends = new RecordingFriends();
        friends.result = Result.success(Collections.<User>emptyList());
        friends.linkResult = Result.failure(ErrorCode.STORAGE);
        RecordingConversations conversations = new RecordingConversations();
        AddFriend useCase = new AddFriend(users, friends, conversations);

        Result<User> result = add(useCase, "me", "friend@example.invalid");

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.STORAGE, result.error());
        assertEquals(0, conversations.creates);
    }

    @Test
    public void addFriendPropagatesConversationStorageFailure() {
        RecordingUsers users = new RecordingUsers();
        users.result = Result.success(new User("friend", "friend@example.invalid", "Friend"));
        RecordingConversations conversations = new RecordingConversations();
        conversations.createResult = Result.failure(ErrorCode.STORAGE);
        AddFriend useCase = new AddFriend(users, new RecordingFriends(), conversations);

        Result<User> result = add(useCase, "me", "friend@example.invalid");

        assertFalse(result.isSuccess());
        assertEquals(ErrorCode.STORAGE, result.error());
        assertNull(result.value());
    }

    // ---- helpers and fakes ----------------------------------------------

    private static Result<Message> send(SendMessage useCase, String userId, String conversation,
            String content) {
        return capture(callback -> useCase.execute(userId, conversation, content, callback));
    }

    private static Result<User> add(AddFriend useCase, String userId, String email) {
        return capture(callback -> useCase.execute(userId, email, callback));
    }

    /** Invokes the use case and returns the callback result, failing if it never completes. */
    @SuppressWarnings("unchecked")
    private static <T> Result<T> capture(Consumer<Callback<T>> invocation) {
        final Result<T>[] holder = new Result[1];
        invocation.accept(result -> holder[0] = result);
        if (holder[0] == null) throw new AssertionError("Use case never completed");
        return holder[0];
    }

    private static String repeat(String value, int times) {
        StringBuilder builder = new StringBuilder(value.length() * times);
        for (int i = 0; i < times; i++) builder.append(value);
        return builder.toString();
    }

    private static String repeat(char value, int times) {
        return repeat(String.valueOf(value), times);
    }

    private static final class RecordingMessages implements MessageRepositoryPort {
        private final List<String> sent = new ArrayList<>();
        private int queries;
        private Result<List<Message>> result = Result.success(Collections.<Message>emptyList());

        @Override
        public void messagesOf(String conversationId, Callback<List<Message>> callback) {
            queries++;
            callback.onResult(result);
        }

        @Override
        public void send(String senderId, String conversationId, String content,
                Callback<Message> callback) {
            sent.add(content);
            callback.onResult(Result.success(new Message("id", senderId, content, 0L)));
        }
    }

    private static final class RecordingConversations implements ConversationRepositoryPort {
        private int queries;
        private int creates;
        private String lastUserId;
        private String lastOtherUserId;
        private Result<List<Conversation>> result =
                Result.success(Collections.<Conversation>emptyList());
        private Result<Conversation> createResult = Result.success(
                new Conversation("id", "Title", ConversationType.DIRECT, ""));

        @Override
        public void conversationsOf(String userId, Callback<List<Conversation>> callback) {
            queries++;
            callback.onResult(result);
        }

        @Override
        public void createDirect(String userId, String otherUserId,
                Callback<Conversation> callback) {
            creates++;
            lastUserId = userId;
            lastOtherUserId = otherUserId;
            callback.onResult(createResult);
        }
    }

    private static final class RecordingUsers implements UserRepositoryPort {
        private int queries;
        private Result<User> result = Result.failure(ErrorCode.NOT_FOUND);

        @Override
        public void findByEmail(String email, Callback<User> callback) {
            queries++;
            callback.onResult(result);
        }

        @Override
        public void findById(String userId, Callback<User> callback) {
            queries++;
            callback.onResult(result);
        }
    }

    private static final class RecordingFriends implements FriendRepositoryPort {
        private int links;
        private Result<List<User>> result = Result.success(Collections.<User>emptyList());
        private Result<Void> linkResult = Result.success(null);

        @Override
        public void friendsOf(String userId, Callback<List<User>> callback) {
            callback.onResult(result);
        }

        @Override
        public void link(String userId, String friendId, Callback<Void> callback) {
            links++;
            callback.onResult(linkResult);
        }
    }
}
