package com.example.member3.network;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.security.spec.AlgorithmParameterSpec;
import java.time.Instant;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

public final class SessionStore {
    private final SharedPreferences prefs;
    private final CopyOnWriteArrayList<Runnable> cleanup = new CopyOnWriteArrayList();
    private final MutableLiveData<String> observedUser = new MutableLiveData<>();
    private JSONObject session;
    private long generation;
    private long identityEpoch;

    public LiveData<String> observeSession() {
        return this.observedUser;
    }

    public SessionStore(Context context) {
        this.prefs = context.getSharedPreferences("member3_session", 0);
    }

    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias("member3_session")) {
            KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
            generator.init((AlgorithmParameterSpec)new KeyGenParameterSpec.Builder("member3_session", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes(new String[]{"GCM"}).setEncryptionPaddings(new String[]{"NoPadding"}).build());
            generator.generateKey();
        }
        return (SecretKey)store.getKey("member3_session", null);
    }

    public synchronized void restore() throws Exception {
        String encoded = this.prefs.getString("cipher", null);
        if (encoded == null) {
            return;
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(2, (Key)this.key(), new GCMParameterSpec(128, Base64.decode((String)this.prefs.getString("iv", ""), (int)2)));
            this.session = new JSONObject(new String(cipher.doFinal(Base64.decode((String)encoded, (int)2)), StandardCharsets.UTF_8));
            if (!Instant.parse(session.getString("refreshExpiresAt")).isAfter(Instant.now())) { clear(); return; }
            this.observedUser.postValue(this.userId());
        }
        catch (Exception error) {
            this.clear();
            throw error;
        }
    }

    public synchronized void save(JSONObject value) throws Exception {
        String user = value.getJSONObject("user").getString("id");
        if (!java.util.UUID.fromString(user).toString().equalsIgnoreCase(user)) throw new IllegalArgumentException();
        if (value.getString("accessToken").isEmpty() || value.getString("refreshToken").isEmpty()) {
            throw new IllegalArgumentException();
        }
        Instant.parse(value.getString("accessExpiresAt"));
        Instant.parse(value.getString("refreshExpiresAt"));
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(1, this.key());
        String data = Base64.encodeToString((byte[])cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8)), (int)2);
        if (!this.prefs.edit().putString("cipher", data).putString("iv", Base64.encodeToString((byte[])cipher.getIV(), (int)2)).commit()) {
            throw new IOException();
        }
        if (!java.util.Objects.equals(userId(), user)) identityEpoch++;
        this.session = new JSONObject(value.toString());
        ++this.generation;
        this.observedUser.postValue(this.userId());
    }

    public synchronized boolean replace(long expected, JSONObject value) throws Exception {
        if (expected != this.generation) {
            return false;
        }
        this.save(value);
        return true;
    }

    public synchronized long identityEpoch() { return identityEpoch; }

    public synchronized long generation() {
        return this.generation;
    }

    public synchronized String token() {
        return this.session == null ? null : this.session.optString("accessToken", null);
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
        this.observedUser.postValue(null);
        ++this.generation;
        this.prefs.edit().clear().commit();
        for (Runnable action : this.cleanup) {
            action.run();
        }
    }
}

