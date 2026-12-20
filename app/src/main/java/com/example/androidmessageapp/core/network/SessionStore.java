package com.example.androidmessageapp.core.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.androidmessageapp.core.contracts.SessionProvider.SessionState;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.Instant;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

public final class SessionStore {
    interface Persistence {
        JSONObject read() throws Exception;
        void write(JSONObject value) throws Exception;
        void clear() throws Exception;
    }
    private final Persistence persistence;
    private final java.util.function.BooleanSupplier isMainThread;
    private final java.util.concurrent.Executor delivery;
    private final CopyOnWriteArrayList<Runnable> cleanup = new CopyOnWriteArrayList();
    private final MutableLiveData<String> observedUser = new MutableLiveData<>();
    private final MutableLiveData<SessionState> state =
            new MutableLiveData<>(new SessionState(null, null, false));
    private JSONObject session;
    private String sessionId;
    private long generation;
    private long identityEpoch;

    public LiveData<String> observeSession() {
        return this.observedUser;
    }

    public SessionStore(Context context) {
        this(new EncryptedPersistence(context), () -> android.os.Looper.myLooper() == android.os.Looper.getMainLooper(),
                command -> new android.os.Handler(android.os.Looper.getMainLooper()).post(command));
    }

    SessionStore(Persistence persistence) { this(persistence, () -> true, Runnable::run); }
    SessionStore(Persistence persistence, java.util.function.BooleanSupplier isMainThread, java.util.concurrent.Executor delivery) {
        this.persistence = persistence; this.isMainThread = isMainThread; this.delivery = delivery;
    }

    public androidx.lifecycle.LiveData<SessionState> observeState() {
        return state;
    }

    public synchronized SessionState snapshot() {
        return new SessionState(userId(), sessionId, session != null);
    }

    public synchronized String sessionId() { return sessionId; }

    public synchronized void restore() throws Exception {
        try {
            JSONObject restored = persistence.read();
            if (restored == null) return;
            validate(restored);
            if (!Instant.parse(restored.getString("refreshExpiresAt")).isAfter(Instant.now())) { clear(); return; }
            install(restored);
        } catch (Exception error) {
            try { clear(); } catch (RuntimeException cleanupFailure) { error.addSuppressed(cleanupFailure); }
            throw error;
        }
    }

    public synchronized void save(JSONObject value) throws Exception {
        JSONObject copy = new JSONObject(value.toString());
        validate(copy);
        persistence.write(copy);
        install(copy);
    }

    private static void validate(JSONObject value) throws Exception {
        String user = value.getJSONObject("user").getString("id");
        uuid(user);
        if (value.getString("refreshToken").isEmpty()) throw new IllegalArgumentException("Session token");
        Instant.parse(value.getString("accessExpiresAt"));
        Instant.parse(value.getString("refreshExpiresAt"));
        claims(value);
    }

    // Decode identity claims from the server-issued token; authorization remains server-side.
    // The backend Session DTO has no sessionId field: JWT sid is stable across refresh rotation.
    private static JSONObject claims(JSONObject value) throws Exception {
        String[] parts = value.getString("accessToken").split("\\.", -1);
        if (parts.length != 3) throw new IllegalArgumentException("Session token");
        JSONObject payload = new JSONObject(new String(java.util.Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
        uuid(payload.getString("sid"));
        if (!value.getJSONObject("user").getString("id").equals(payload.getString("sub")))
            throw new IllegalArgumentException("Session identity");
        return payload;
    }

    private static void uuid(String value) {
        if (!java.util.UUID.fromString(value).toString().equalsIgnoreCase(value)) throw new IllegalArgumentException("Session id");
    }

    private void install(JSONObject value) throws Exception {
        String nextId = claims(value).getString("sid");
        boolean changed = !java.util.Objects.equals(userId(), value.getJSONObject("user").getString("id"))
                || !java.util.Objects.equals(sessionId, nextId);
        boolean hadSession = session != null;
        session = value;
        sessionId = nextId;
        generation++;
        if (changed) identityEpoch++;
        if (changed && hadSession) cleanScopes();
        publish();
    }

    private static final class EncryptedPersistence implements Persistence {
        private final SharedPreferences prefs;
        EncryptedPersistence(Context context) { prefs = context.getSharedPreferences("member3_session", 0); }
        private SecretKey key() throws Exception {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (!store.containsAlias("member3_session")) {
                KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder("member3_session", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
                generator.generateKey();
            }
            return (SecretKey) store.getKey("member3_session", null);
        }
        public JSONObject read() throws Exception {
            String encoded = prefs.getString("cipher", null);
            if (encoded == null) return null;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(prefs.getString("iv", ""), Base64.NO_WRAP)));
            return new JSONObject(new String(cipher.doFinal(Base64.decode(encoded, Base64.NO_WRAP)), StandardCharsets.UTF_8));
        }
        public void write(JSONObject value) throws Exception {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            String data = Base64.encodeToString(cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
            if (!prefs.edit().putString("cipher", data).putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)).commit())
                throw new IOException("Session persistence");
        }
        public void clear() throws Exception {
            // Delete the wrapping key first: even if the preference wipe below fails, retained
            // ciphertext can no longer be decrypted after process restart.
            try {
                KeyStore store = KeyStore.getInstance("AndroidKeyStore");
                store.load(null);
                if (store.containsAlias("member3_session")) store.deleteEntry("member3_session");
            } catch (Exception ignored) {
                // Preference removal below remains the durable path; surface its failure instead.
            }
            if (!prefs.edit().clear().commit()) throw new IOException("Session persistence");
        }
    }

    public synchronized boolean replace(long expected, JSONObject value) throws Exception {
        if (expected != this.generation) {
            return false;
        }
        this.save(value);
        return true;
    }

    public synchronized void revoke(String expectedSessionId) {
        if (expectedSessionId != null && expectedSessionId.equals(sessionId)) clear();
    }

    public synchronized boolean replaceRefresh(long expected, long expectedIdentity, JSONObject value) throws Exception {
        if (expected != generation || expectedIdentity != identityEpoch || session == null) return false;
        validate(value);
        if (!sessionId.equals(claims(value).getString("sid")) || !userId().equals(value.getJSONObject("user").getString("id")))
            throw new IllegalArgumentException("Refresh identity");
        save(value);
        return true;
    }

    public synchronized long identityEpoch() { return identityEpoch; }

    public synchronized long generation() {
        return this.generation;
    }

    public synchronized String token() {
        return this.session == null ? null : this.session.optString("accessToken", null);
    }

    public synchronized long accessExpiresAtMillis() {
        return session == null ? 0 : Instant.parse(session.optString("accessExpiresAt")).toEpochMilli();
    }

    public synchronized String refreshToken() {
        return this.session == null ? null : this.session.optString("refreshToken", null);
    }

    public synchronized String userId() {
        return this.session == null ? null : this.session.optJSONObject("user").optString("id", null);
    }

    public void addCleanup(Runnable listener) {
        this.cleanup.add(listener);
    }

    public void removeCleanup(Runnable listener) {
        this.cleanup.remove(listener);
    }

    public synchronized void clear() {
        identityEpoch++;
        this.session = null;
        this.sessionId = null;
        ++this.generation;
        Exception failure = null;
        try {
            this.persistence.clear();
        } catch (Exception error) {
            failure = error;
        }
        cleanScopes();
        publish();
        if (failure != null) throw new IllegalStateException("Session persistence", failure);
    }

    /**
     * Synchronously detaches the current identity, closes pending scopes/callbacks and
     * publishes the anonymous state on the caller thread. The durable keystore/prefs wipe
     * is left to {@link #clearDurable(long, java.util.function.Consumer)}, which must run
     * off the main thread. Returns the generation the durable wipe must still own.
     */
    public synchronized long fence() {
        return detach();
    }

    /**
     * Fences only when the current session is still the one captured for logout. A queued
     * clear aimed at a replaced/newer login is refused (returns -1) so it can never wipe it.
     */
    public synchronized long fenceIfCurrent(String expectedSessionId) {
        if (expectedSessionId == null) {
            if (session != null) return -1L;
        } else if (!expectedSessionId.equals(sessionId)) {
            return -1L;
        }
        return detach();
    }

    private long detach() {
        identityEpoch++;
        this.session = null;
        this.sessionId = null;
        ++this.generation;
        cleanScopes();
        publish();
        return generation;
    }

    /**
     * Durable keystore/prefs wipe. Must run off the main thread. Held under the same monitor
     * as save/refresh so a newer login is never wiped; skipped when the generation captured at
     * fence has since changed. Completion receives null on success (including a safe skip) or
     * the persistence failure.
     */
    public void clearDurable(long expectedGeneration, java.util.function.Consumer<RuntimeException> completion) {
        RuntimeException failure = null;
        synchronized (this) {
            if (expectedGeneration >= 0 && generation == expectedGeneration) {
                try {
                    this.persistence.clear();
                } catch (Exception error) {
                    failure = new IllegalStateException("Session persistence", error);
                }
            }
        }
        if (completion != null) completion.accept(failure);
    }

    private void publish() {
        long expected = generation;
        Runnable emit = () -> {
            synchronized (SessionStore.this) {
                if (generation != expected) return;
                observedUser.setValue(userId()); state.setValue(snapshot());
            }
        };
        if (isMainThread.getAsBoolean()) emit.run(); else delivery.execute(emit);
    }

    private void cleanScopes() {
        for (Runnable action : this.cleanup) {
            try {
                action.run();
            } catch (RuntimeException ignored) {
                // A failing scope must not prevent later scopes from closing.
            }
        }
    }
}

