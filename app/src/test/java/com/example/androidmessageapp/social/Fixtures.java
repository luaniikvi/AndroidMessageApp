package com.example.androidmessageapp.social;

import org.json.JSONObject;
import java.io.*;

final class Fixtures {
    static JSONObject load() throws Exception {
        try (InputStream in = Fixtures.class.getResourceAsStream("/social/fixtures.json"); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            if (in == null) throw new FileNotFoundException("social/fixtures.json");
            byte[] buffer = new byte[4096]; int size; while ((size = in.read(buffer)) != -1) bytes.write(buffer, 0, size);
            return new JSONObject(bytes.toString("UTF-8"));
        }
    }
    static String id(int n) { return String.format(java.util.Locale.ROOT, "00000000-0000-4000-8000-%012d", n); }
}
