package com.example.androidmessageapp.domain;

/** Stable failure vocabulary the UI maps to one message; no Android type leaks into domain. */
public enum ErrorCode {
    /** The requested record does not exist. */
    NOT_FOUND,
    /** Input failed a use-case rule (empty, too long, malformed). */
    INVALID_INPUT,
    /** The action targets the acting user itself. */
    SELF_ACTION,
    /** The relation already exists. */
    ALREADY_EXISTS,
    /** Room/SQLite failed while reading or writing. */
    STORAGE,
    /** Anything unexpected; never used to hide a known failure. */
    UNKNOWN
}
