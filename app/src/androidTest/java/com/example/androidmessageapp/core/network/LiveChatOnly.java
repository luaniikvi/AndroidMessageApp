package com.example.androidmessageapp.core.network;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Explicit backend harness opt-in; offline instrumentation excludes this class. */
@Retention(RetentionPolicy.RUNTIME)
public @interface LiveChatOnly { }
