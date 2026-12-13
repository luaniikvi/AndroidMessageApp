package com.example.androidmessageapp.feature.chat.data.remote;

import com.example.androidmessageapp.feature.chat.model.ChatValues;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Transient signaling only. Never log/persist SDP/ICE or treat relay ACK as media connected. */
public final class CallSignal {
    public enum Type { OFFER, ANSWER, ICE }
    public final String signalId, callId, negotiationId, sdp;
    public final Type type;
    public final Candidate candidate;
    public CallSignal(String signalId, String callId, String negotiationId, Type type,
            String sdp, Candidate candidate) {
        this.signalId = ChatValues.id(signalId); this.callId = ChatValues.id(callId);
        this.negotiationId = ChatValues.id(negotiationId); this.type = Objects.requireNonNull(type);
        if (type == Type.ICE ? candidate == null || sdp != null
                : candidate != null || sdp == null || sdp.isEmpty()
                    || sdp.getBytes(StandardCharsets.UTF_8).length > 65536)
            throw new IllegalArgumentException("Invalid signal union/size");
        this.sdp = sdp; this.candidate = candidate;
    }
    public static final class Candidate {
        public final String candidate, sdpMid;
        public final Integer sdpMLineIndex;
        public Candidate(String candidate, String sdpMid, Integer sdpMLineIndex) {
            if (candidate == null || candidate.isEmpty()
                    || candidate.getBytes(StandardCharsets.UTF_8).length > 4096
                    || sdpMLineIndex != null && sdpMLineIndex < 0)
                throw new IllegalArgumentException("Invalid candidate");
            this.candidate = candidate; this.sdpMid = sdpMid; this.sdpMLineIndex = sdpMLineIndex;
        }
    }
}
