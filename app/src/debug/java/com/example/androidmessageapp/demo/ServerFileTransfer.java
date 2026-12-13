package com.example.androidmessageapp.demo;

import android.content.ContentResolver;
import android.database.Cursor;
import android.provider.OpenableColumns;
import android.net.Uri;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.IntConsumer;

/** Streams only to and from documents explicitly chosen through Android's system picker. */
public final class ServerFileTransfer {
    private final String base, token;
    private final ContentResolver resolver;
    private volatile HttpURLConnection connection;
    ServerFileTransfer(String base, String token, ContentResolver resolver) {
        this.base = base; this.token = token; this.resolver = resolver;
    }
    public void cancel() { HttpURLConnection current = connection; if (current != null) current.disconnect(); }
    private static void write(OutputStream out, String text) throws Exception { out.write(text.getBytes(StandardCharsets.UTF_8)); }
    public String upload(Uri uri, IntConsumer progress) throws Exception {
        String name = "attachment"; long total = -1;
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0);
                if (!cursor.isNull(1)) total = cursor.getLong(1);
            }
        }
        if (total > 10485760) throw new java.io.IOException("File vượt quá 10 MiB");
        name = name.replaceAll("[\r\n\"\\\\]", "_");
        String boundary = "chat-" + UUID.randomUUID();
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/api/v1/attachments").openConnection();
        connection = c;
        try {
            c.setRequestMethod("POST"); c.setDoOutput(true); c.setChunkedStreamingMode(65536);
            c.setConnectTimeout(5000); c.setReadTimeout(15000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
            try (InputStream input = resolver.openInputStream(uri); OutputStream out = c.getOutputStream()) {
                if (input == null) throw new java.io.IOException("Không mở được file");
                write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"purpose\"\r\n\r\nCHAT\r\n");
                write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"conversationId\"\r\n\r\n"
                        + ServerChatRepository.CONVERSATION + "\r\n");
                write(out, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name
                        + "\"\r\nContent-Type: application/octet-stream\r\n\r\n");
                byte[] bytes = new byte[65536]; int n; long sent = 0; int last = -1;
                while ((n = input.read(bytes)) != -1) {
                    sent += n;
                    if (sent > 10485760) throw new java.io.IOException("File vượt quá 10 MiB");
                    out.write(bytes, 0, n);
                    int percent = total > 0 ? (int) Math.min(99, sent * 100 / total) : 0;
                    if (percent != last) { progress.accept(percent); last = percent; }
                }
                write(out, "\r\n--" + boundary + "--\r\n");
            }
            int status = c.getResponseCode();
            try (InputStream input = status >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (input == null) throw new java.io.IOException("HTTP " + status);
                ByteArrayOutputStream data = new ByteArrayOutputStream(); byte[] buffer = new byte[4096]; int n;
                while ((n = input.read(buffer)) != -1) data.write(buffer, 0, n);
                JSONObject json = new JSONObject(data.toString("UTF-8"));
                if (status >= 400) throw new java.io.IOException(json.getJSONObject("error").getString("code"));
                progress.accept(100); return json.getJSONObject("data").getString("id");
            }
        } finally { connection = null; c.disconnect(); }
    }
    public void download(ServerMessage.Attachment attachment, Uri destination, IntConsumer progress) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/api/v1/attachments/" + attachment.id + "/content").openConnection();
        connection = c;
        try {
            c.setConnectTimeout(5000); c.setReadTimeout(15000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            if (c.getResponseCode() != 200) throw new java.io.IOException("Không tải được file. HTTP " + c.getResponseCode());
            try (InputStream input = c.getInputStream(); OutputStream out = resolver.openOutputStream(destination, "wt")) {
                if (out == null) throw new java.io.IOException("Không mở được nơi lưu");
                byte[] buffer = new byte[65536]; int n; long got = 0; int last = -1;
                while ((n = input.read(buffer)) != -1) {
                    out.write(buffer, 0, n); got += n;
                    int percent = attachment.size > 0 ? (int) Math.min(99, got * 100 / attachment.size) : 0;
                    if (percent != last) { progress.accept(percent); last = percent; }
                }
                if (got != attachment.size) throw new java.io.IOException("File tải chưa đủ, hãy tải lại");
                progress.accept(100);
            }
        } finally { connection = null; c.disconnect(); }
    }
}