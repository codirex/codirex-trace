package org.codirex.trace.viewer.security;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.codirex.trace.sdk.protocol.Protocol;

/**
 * Hands a connection token to the app that is asking, and only for that app's own package: the
 * caller's identity comes from Binder, not from anything it sends. Apps that aren't debuggable get
 * nothing, because the SDK never runs in them.
 *
 * <p>The provider is exported on purpose (any SDK client must reach it) and has no permission for
 * that reason; the check above is what protects the tokens.
 */
public class TokenProvider extends ContentProvider {

    @Override
    public boolean onCreate() {
        return true;
    }

    @Nullable
    @Override
    public Bundle call(@NonNull String method, @Nullable String arg, @Nullable Bundle extras) {
        if (!Protocol.METHOD_GET_TOKEN.equals(method) || getContext() == null) return null;
        String caller = getCallingPackage();
        if (caller == null || !isDebuggable(caller)) return null;

        Bundle result = new Bundle();
        result.putString(Protocol.KEY_TOKEN, TokenStore.get(getContext()).tokenFor(caller));
        return result;
    }

    private boolean isDebuggable(String packageName) {
        try {
            ApplicationInfo info = getContext().getPackageManager().getApplicationInfo(packageName, 0);
            return (info.flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    // ---- not a data provider ----

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                        @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        return null;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        return null;
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        return null;
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection,
                      @Nullable String[] selectionArgs) {
        return 0;
    }
}
