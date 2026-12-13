package com.example.member3.network;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/** Explicit backend harness opt-in; offline instrumentation excludes this class. */
@Retention(RetentionPolicy.RUNTIME)
public @interface LiveChatOnly { }
