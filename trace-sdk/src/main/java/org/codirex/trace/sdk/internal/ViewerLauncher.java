package org.codirex.trace.sdk.internal;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.codirex.trace.sdk.protocol.Protocol;

/** Best-effort start of the viewer's background service so the user doesn't have to open it first. */
final class ViewerLauncher {

    private ViewerLauncher() {}

    static void tryStart(Context context) {
        try {
            Intent intent = new Intent()
                    .setComponent(new ComponentName(Protocol.VIEWER_PACKAGE, Protocol.VIEWER_SERVICE));
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception ignored) {
            // Viewer not installed, background-start restrictions, or no visibility: just keep retrying the socket.
        }
    }
}
