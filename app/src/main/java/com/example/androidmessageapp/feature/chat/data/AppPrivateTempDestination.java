package com.example.androidmessageapp.feature.chat.data;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Objects;
import java.util.UUID;

/**
 * Random app-private destination for a download attempt. A caller receives a
 * file only after commit(), so a cancelled/failed response cannot be opened as
 * a completed attachment. The untrusted server filename is never used in the path.
 */
public final class AppPrivateTempDestination implements AttachmentTransfer.Destination {
    private final File root;
    private File temporary;
    private File committed;
    private boolean opened;

    public AppPrivateTempDestination(File appPrivateDirectory) {
        root = canonicalDirectory(Objects.requireNonNull(appPrivateDirectory));
        temporary = newTemporary();
        ensureInsideRoot(temporary);
    }

    @Override
    public synchronized OutputStream open() throws IOException {
        if (opened || committed != null) {
            throw new IOException("Destination already used");
        }
        if (!root.exists() && !root.mkdirs()) {
            throw new IOException("Private storage unavailable");
        }
        opened = true;
        return new FileOutputStream(temporary, false);
    }

    /** Atomically renames the complete temporary file to another random private name. */
    public synchronized File commit() throws IOException {
        if (!opened || !temporary.isFile()) {
            throw new IOException("Incomplete download");
        }
        if (committed != null) {
            return committed;
        }
        File target = new File(root, ".attachment-" + UUID.randomUUID().toString());
        ensureInsideRoot(target);
        if (!temporary.renameTo(target)) {
            throw new IOException("Unable to commit download");
        }
        committed = target;
        return target;
    }

    /** Returns only a committed file; callers must not expose the temporary path. */
    public synchronized File committedFile() {
        return committed;
    }

    @Override
    public synchronized void discard() {
        if (committed == null) {
            //noinspection ResultOfMethodCallIgnored
            temporary.delete();
            opened = false;
            temporary = newTemporary();
            ensureInsideRoot(temporary);
        }
    }

    /** Deletes completed private output as well as partial data on session disposal. */
    public synchronized void deletePrivateOutput() {
        if (committed != null) {
            //noinspection ResultOfMethodCallIgnored
            committed.delete();
        }
        //noinspection ResultOfMethodCallIgnored
        temporary.delete();
    }

    private File newTemporary() {
        return new File(root, ".download-" + UUID.randomUUID().toString() + ".part");
    }

    private static File canonicalDirectory(File value) {
        try {
            return value.getCanonicalFile();
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid private directory");
        }
    }

    private void ensureInsideRoot(File child) {
        try {
            String rootPath = root.getCanonicalPath() + File.separator;
            if (!child.getCanonicalPath().startsWith(rootPath)) {
                throw new IllegalArgumentException("Invalid private destination");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid private destination");
        }
    }
}
