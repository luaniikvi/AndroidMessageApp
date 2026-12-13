package com.example.androidmessageapp.feature.chat.data;

import android.content.ContentResolver;
import android.net.Uri;
import java.io.IOException;
import java.io.InputStream;

/** Uses only the picker content grant. No file://, paths, network URLs or persisted grants.
 * Provider metadata is untrusted; transfer enforces actual byte length; server sniffs format.
 */
public final class ContentUriSource implements AttachmentTransfer.Source {
    private final ContentResolver resolver;
    private final Uri uri;
    private final long declaredSize;
    public ContentUriSource(ContentResolver resolver, Uri uri, String mime, long size) {
        if (uri == null || !"content".equals(uri.getScheme()) || uri.getAuthority() == null
                || size < 0 || size > AttachmentTransfer.MAX_BYTES)
            throw new IllegalArgumentException("Unsupported content");
        this.resolver = java.util.Objects.requireNonNull(resolver);
        this.uri = uri;
        AttachmentSecurity.requireMime(mime, com.example.androidmessageapp.feature.chat.model.ChatMessage.Purpose.CHAT);
        this.declaredSize = size;
    }
    @Override public InputStream open() throws IOException {
        InputStream stream = resolver.openInputStream(uri);
        if (stream == null) throw new IOException("Unavailable content");
        return stream;
    }

    public long declaredSize() {
        return declaredSize;
    }
}
