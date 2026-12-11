package com.zomdroid.steam;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** One opt-in Steam session per installation. Keep it outside both backups and the file picker. */
final class SteamSessionStore {
    private static final String TAG = "Zomdroid/SteamSession";
    private static final String KEY = "zomdroid.steam.session.v1";
    private static final int IV_BYTES = 12;
    private static final int MAX_BYTES = 32 * 1024;

    static final class Session {
        final String account, token;

        Session(String account, String token) {
            if (account == null || account.isEmpty() || token == null || token.isEmpty())
                throw new IllegalArgumentException("Missing Steam session");
            this.account = account;
            this.token = token;
        }
    }

    private static boolean loaded;
    private static long revision;
    private static Session session;

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), "steam-session-v1"));
    }

    static synchronized Session current(Context context) {
        if (loaded) return session;
        AtomicFile file = file(context);
        try (var in = file.openRead()) {
            byte[] bytes = new byte[MAX_BYTES + 1];
            int length = 0;
            while (length < bytes.length) {
                int count = in.read(bytes, length, bytes.length - length);
                if (count == -1) break;
                length += count;
            }
            if (length <= 1 + IV_BYTES + 16 || length > MAX_BYTES || bytes[0] != 1)
                throw new IllegalArgumentException("Invalid session format");
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, bytes, 1, IV_BYTES));
            byte[] clear = cipher.doFinal(bytes, 1 + IV_BYTES, length - 1 - IV_BYTES);
            try {
                JSONObject json = new JSONObject(new String(clear, StandardCharsets.UTF_8));
                session = new Session(json.getString("account"), json.getString("token"));
                loaded = true;
            } finally {
                Arrays.fill(clear, (byte) 0);
            }
        } catch (FileNotFoundException e) {
            loaded = !hasSessionFile(file);
        } catch (Exception e) {
            // A restored or damaged file is unusable. Never log session data or fall back to plaintext.
            Log.w(TAG, "Saved Steam session could not be read: " + e.getClass().getSimpleName());
        }
        return session;
    }

    static synchronized long revision() { return revision; }

    static synchronized boolean remember(Context context, long expected, Session next) {
        // An operation started before Forget or another successful sign-in may not restore it.
        if (revision != expected) return false;
        AtomicFile file = file(context);
        FileOutputStream out = null;
        byte[] clear = null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            clear = new JSONObject().put("account", next.account).put("token", next.token)
                    .toString().getBytes(StandardCharsets.UTF_8);
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(clear);
            if (iv.length != IV_BYTES || 1 + iv.length + encrypted.length > MAX_BYTES)
                throw new IllegalArgumentException("Invalid session size");
            out = file.startWrite();
            out.write(1);
            out.write(iv);
            out.write(encrypted);
            file.finishWrite(out);
            // AtomicFile reports rename/fsync errors to logcat, not to its caller.
            loaded = false;
            session = null;
            Session saved = current(context);
            if (saved == null || !next.account.equals(saved.account) || !next.token.equals(saved.token))
                return false;
            revision++;
            return true;
        } catch (Exception e) {
            if (out != null) file.failWrite(out);
            Log.w(TAG, "Could not save Steam session: " + e.getClass().getSimpleName());
            return false;
        } finally {
            if (clear != null) Arrays.fill(clear, (byte) 0);
        }
    }

    static synchronized boolean forget(Context context) {
        revision++;
        AtomicFile file = file(context);
        file.delete();
        loaded = !hasSessionFile(file);
        session = null;
        return loaded;
    }

    static synchronized void reject(Context context, Session rejected) {
        if (current(context) == rejected) forget(context);
    }

    private static boolean hasSessionFile(AtomicFile file) {
        File base = file.getBaseFile();
        return base.exists() || new File(base.getPath() + ".bak").exists()
                || new File(base.getPath() + ".new").exists();
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey cached = (SecretKey) store.getKey(KEY, null);
        if (cached != null || !create) return cached;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }
}
