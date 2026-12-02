package org.codirex.trace.viewer;

import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Build;

import org.codirex.trace.viewer.store.FilterPrefs;
import org.codirex.trace.viewer.store.LogStore;

public class TraceApp extends Application {

    public static final String CHANNEL_ID = "trace_listener";

    @Override
    public void onCreate() {
        super.onCreate();
        FilterPrefs.init(this); // hidden tags and saved filters
        LogStore.init(this); // saves received logs to the history database
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW);
            channel.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(channel);
        }
    }
}
