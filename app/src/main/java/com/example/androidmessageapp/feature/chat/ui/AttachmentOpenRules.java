package com.example.androidmessageapp.feature.chat.ui;

import java.io.File;
import java.io.IOException;

/** Host-independent rules shared by the picker and attachment open path. */
public final class AttachmentOpenRules {
    /** Exact types the server content-sniffs and the client courtesy check accepts. */
    private static final String[] PICKER_MIME_TYPES = {
            "image/jpeg",
            "image/png",
            "audio/aac",
            "application/pdf",
            "text/plain",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/zip"
    };

    public enum Status { READY, MISSING }

    public static final class Target {
        public final Status status;
        public final File file;

        Target(Status status, File file) {
            this.status = status;
            this.file = file;
        }
    }

    private AttachmentOpenRules() { }

    public static String[] pickerMimeTypes() {
        return PICKER_MIME_TYPES.clone();
    }

    /** Canonical file must be a direct child of the supplied private cache dir named .attachment-*. */
    public static File canonicalPrivateAttachment(File file, File privateDirectory) throws IOException {
        File canonical = file.getCanonicalFile();
        File directory = privateDirectory.getCanonicalFile();
        if (!directory.equals(canonical.getParentFile())
                || !canonical.getName().startsWith(".attachment-")) {
            throw new IllegalArgumentException("Private completed attachment required");
        }
        return canonical;
    }

    /** Validates ownership, then reports whether the private cache copy still exists. */
    public static Target inspect(File file, File privateDirectory) throws IOException {
        File canonical = canonicalPrivateAttachment(file, privateDirectory);
        return new Target(canonical.isFile() ? Status.READY : Status.MISSING, canonical);
    }
}
