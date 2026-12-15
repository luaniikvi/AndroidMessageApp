package com.example.androidmessageapp.di;

import java.lang.annotation.*;

/** Opt in through the isolated HTTPS/backend harness only. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface LiveMainOnly { }
