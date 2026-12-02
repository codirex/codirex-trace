package org.codirex.trace.sdk.internal;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

import org.codirex.trace.sdk.protocol.Protocol;

/** Asks the viewer's token provider for the token that proves this app's package name. */
final class TokenClient {

    private TokenClient() {}

    /** @return the token, or null if the viewer is missing, not reachable, or refuses this app. */
    static String fetch(Context context) {
        try {
            Uri uri = new Uri.Builder().scheme("content").authority(Protocol.TOKEN_AUTHORITY).build();
            Bundle result = context.getContentResolver().call(uri, Protocol.METHOD_GET_TOKEN, null, null);
            return result == null ? null : result.getString(Protocol.KEY_TOKEN);
        } catch (RuntimeException e) {
            return null; // viewer not installed, or the call was refused
        }
    }
}
