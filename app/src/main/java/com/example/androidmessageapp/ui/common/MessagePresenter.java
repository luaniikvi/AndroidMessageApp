package com.example.androidmessageapp.ui.common;

import androidx.annotation.NonNull;

import com.example.androidmessageapp.common.TimeFormatter;
import com.example.androidmessageapp.domain.model.Message;

/** Presentation formatting for rows; keeps resource-free formatting out of the adapters. */
public final class MessagePresenter {

    private MessagePresenter() {}

    /** HH:mm in the device time zone, matching the previous mapper output. */
    @NonNull
    public static String time(@NonNull Message message) {
        return TimeFormatter.format(message.sentAt());
    }
}
