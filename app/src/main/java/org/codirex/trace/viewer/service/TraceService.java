package org.codirex.trace.viewer.service;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.sdk.protocol.Protocol;
import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.TraceApp;
import org.codirex.trace.viewer.data.LogRepository;
import org.codirex.trace.viewer.ui.activity.MainActivity;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Foreground service that listens on the loopback port and feeds every connected app's logs
 * into {@link LogRepository}. Apps using the SDK start it automatically.
 */
public class TraceService extends Service {

    public static final String ACTION_STOP = "org.codirex.trace.viewer.action.STOP";
    private static final int NOTIFICATION_ID = 1;

    private final LogRepository repo = LogRepository.get();
    private final AtomicInteger clients = new AtomicInteger();
    private final Set<Socket> sockets = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private volatile ServerSocket server;
    private volatile boolean stopping;
    private volatile String error;

    @Override
    public void onCreate() {
        super.onCreate();
        int type = Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0;
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type);

        Thread t = new Thread(this::serve, "trace-accept");
        t.setDaemon(true);
        t.start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) stopSelf();
        // Not sticky: the SDK (or the user) starts us again when needed.
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        stopping = true;
        closeQuietly(server);
        for (Socket s : sockets) closeQuietly(s);
        repo.setConnectedCount(0);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // ---- server ----

    private void serve() {
        try {
            ServerSocket s = new ServerSocket();
            s.setReuseAddress(true);
            s.bind(new InetSocketAddress(InetAddress.getByName(Protocol.HOST), Protocol.PORT));
            server = s;
            repo.setServerError(null);
            while (!s.isClosed()) {
                Socket client = s.accept();
                sockets.add(client);
                Thread t = new Thread(() -> handle(client), "trace-client");
                t.setDaemon(true);
                t.start();
            }
        } catch (IOException e) {
            if (!stopping) {
                error = getString(R.string.port_unavailable, Protocol.PORT);
                repo.setServerError(error);
                updateNotification();
            }
        }
    }

    private void handle(Socket client) {
        String packageName = "unknown";
        boolean counted = false;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                JSONObject json;
                try {
                    json = new JSONObject(line);
                } catch (JSONException bad) {
                    continue;
                }
                if (Protocol.TYPE_HELLO.equals(json.optString("type"))) {
                    packageName = json.optString("package", "unknown");
                    repo.registerPackage(packageName);
                    if (!counted) {
                        counted = true;
                        onClientCountChanged(clients.incrementAndGet());
                    }
                } else {
                    LogEntry entry = Protocol.decodeLog(json);
                    if (entry != null) repo.post(packageName, entry);
                }
            }
        } catch (IOException ignored) {
            // client went away
        } finally {
            closeQuietly(client);
            sockets.remove(client);
            if (counted) onClientCountChanged(clients.decrementAndGet());
        }
    }

    private void onClientCountChanged(int count) {
        repo.setConnectedCount(count);
        updateNotification();
    }

    // ---- notification ----

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification());
    }

    private Notification buildNotification() {
        int n = clients.get();
        String text = error != null ? error
                : n == 0 ? getString(R.string.notif_listening, Protocol.PORT)
                : getString(R.string.notif_connected, n);

        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, TraceService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        return new NotificationCompat.Builder(this, TraceApp.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_trace)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .addAction(0, getString(R.string.notif_stop), stop)
                .build();
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try {
            c.close();
        } catch (IOException ignored) {
        }
    }
}
