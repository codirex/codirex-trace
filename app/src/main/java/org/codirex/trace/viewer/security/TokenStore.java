package org.codirex.trace.viewer.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import androidx.annotation.NonNull;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Per-app connection tokens. A token is HMAC-SHA256(secret, packageName) with a random secret that
 * lives in the viewer's private storage, so nothing has to be stored per app and tokens survive
 * restarts. Only the viewer can compute them, and {@link TokenProvider} only hands one to the app
 * it was computed for.
 */
public final class TokenStore {

    private static final String PREFS = "trace_auth";
    private static final String KEY_SECRET = "secret";
    private static final String HMAC = "HmacSHA256";

    private static TokenStore instance;

    private final byte[] secret;

    public static synchronized TokenStore get(@NonNull Context context) {
        if (instance == null) instance = new TokenStore(context.getApplicationContext());
        return instance;
    }

    private TokenStore(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String stored = prefs.getString(KEY_SECRET, null);
        byte[] bytes = stored == null ? null : Base64.decode(stored, Base64.NO_WRAP);
        if (bytes == null || bytes.length < 32) {
            bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            prefs.edit().putString(KEY_SECRET, Base64.encodeToString(bytes, Base64.NO_WRAP)).commit();
        }
        secret = bytes;
    }

    @NonNull
    public String tokenFor(@NonNull String packageName) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(secret, HMAC));
            byte[] digest = mac.doFinal(packageName.getBytes(StandardCharsets.UTF_8));
            return Base64.encodeToString(digest, Base64.NO_WRAP | Base64.URL_SAFE);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e); // HmacSHA256 is always available on Android
        }
    }

    /** Constant-time check that {@code token} is the one issued for {@code packageName}. */
    public boolean verify(@NonNull String packageName, @NonNull String token) {
        if (packageName.isEmpty() || token.isEmpty()) return false;
        byte[] expected = tokenFor(packageName).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, token.getBytes(StandardCharsets.UTF_8));
    }
}
