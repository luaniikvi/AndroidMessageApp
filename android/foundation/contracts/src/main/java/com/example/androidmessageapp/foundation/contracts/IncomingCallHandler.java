package com.example.androidmessageapp.foundation.contracts;

import java.util.Map;

/** N3 dispatcher delegates only call.incoming/call.ended; no media is started here. */
public interface IncomingCallHandler { void handle(Map<String, String> pushPayload); }
