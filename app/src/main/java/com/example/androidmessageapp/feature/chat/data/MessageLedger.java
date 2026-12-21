package com.example.androidmessageapp.feature.chat.data;

import com.example.androidmessageapp.feature.chat.model.ChatMessage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Session-local authoritative rows indexed by both identities and server order. */
final class MessageLedger {
    private final String conversationId;
    private final Map<String, ChatMessage> byId = new HashMap<>();
    private final Map<String, String> byClient = new HashMap<>();
    private final TreeMap<Long, String> bySeq = new TreeMap<>();

    MessageLedger(String conversationId) {
        this.conversationId = conversationId;
    }

    void merge(List<ChatMessage> incoming) {
        // Validate the whole batch before committing, including conflicts within the page.
        Map<String, ChatMessage> nextIds = new HashMap<>();
        Map<String, String> nextClients = new HashMap<>();
        Map<Long, String> nextSeq = new HashMap<>();
        for (ChatMessage message : incoming) {
            if (!conversationId.equals(message.conversationId)) {
                throw new IllegalArgumentException("Wrong conversation");
            }
            ChatMessage old = nextIds.getOrDefault(message.id, byId.get(message.id));
            String clientOwner = nextClients.getOrDefault(message.clientKey(), byClient.get(message.clientKey()));
            String seqOwner = nextSeq.getOrDefault(message.seq, bySeq.get(message.seq));
            if ((clientOwner != null && !clientOwner.equals(message.id))
                    || (seqOwner != null && !seqOwner.equals(message.id))
                    || (old != null && (old.seq != message.seq
                            || !old.clientKey().equals(message.clientKey())
                            || old.type != message.type || old.forwarded != message.forwarded
                            || !old.createdAt.equals(message.createdAt)))) {
                throw new IllegalArgumentException("Message identity conflict");
            }
            if (old != null && (old.revision >= message.revision || old.recalled && !message.recalled)) {
                nextIds.put(old.id, old.advanceReceipts(message.receiptCounts));
                continue;
            }
            nextIds.put(message.id, old == null ? message : message.advanceReceipts(old.receiptCounts));
            nextClients.put(message.clientKey(), message.id);
            nextSeq.put(message.seq, message.id);
        }
        byId.putAll(nextIds);
        byClient.putAll(nextClients);
        bySeq.putAll(nextSeq);
    }

    ChatMessage byId(String id) {
        return byId.get(id);
    }

    long oldestSequence() { return bySeq.isEmpty() ? 0 : bySeq.firstKey(); }

    List<ChatMessage> ordered() {
        List<ChatMessage> result = new ArrayList<>(bySeq.size());
        for (String id : bySeq.values()) {
            result.add(byId.get(id));
        }
        return result;
    }
}
