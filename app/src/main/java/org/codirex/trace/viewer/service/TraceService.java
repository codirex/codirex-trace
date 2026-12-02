package org.codirex.trace.viewer.service;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.Process;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.sdk.protocol.Protocol;
import org.codirex.trace.viewer.R;
import org.codirex.trace.viewer.TraceApp;
import org.codirex.trace.viewer.data.LogRepository;
import org.codirex.trace.viewer.security.TokenStore;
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
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Foreground service that listens on the loopback port and feeds every connected app's logs
 * into {@link LogRepository}. Apps using the SDK start it automatically.
 *
 * <p>A connection must open with a valid hello frame within a few seconds (see {@link
 * #authorize}); after that each connection is rate limited, and no frame may exceed a fixed size.
 */
public class TraceService extends Service {

    public static final String ACTION_STOP = "org.codirex.trace.viewer.action.STOP";
    private static final int NOTIFICATION_ID = 1;

    /** Accept SDKs older than protocol 2, which can't authenticate. Off: they are rejected with a notice. */
    private static final boolean ALLOW_LEGACY_CLIENTS = false;

    private static final int HELLO_TIMEOUT_MS = 5_000;
    private static final int MAX_FRAME_CHARS = 128 * 1024;
    private static final int MAX_LINES_PER_SECOND = 3_000;
    private static final int MAX_BURST = 6_000;
    private static final long NOTICE_EVERY_MS = 1_000;
    private static final long REJECT_NOTICE_EVERY_MS = 30_000;

    private final LogRepository repo = LogRepository.get();
    private final AtomicInteger clients = new AtomicInteger();
    private final Set<Socket> sockets = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, Long> lastRejectNotice = new ConcurrentHashMap<>();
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
        String packageName = null; // set once the hello frame has been authorized
        boolean counted = false;
        long dropped = 0;
        long lastNotice = SystemClock.elapsedRealtime();
        RateLimiter limiter = new RateLimiter(MAX_LINES_PER_SECOND, MAX_BURST);
        StringBuilder frame = new StringBuilder(512);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))) {
            client.setSoTimeout(HELLO_TIMEOUT_MS); // a client that never says hello is dropped
            String line;
            while ((line = readFrame(reader, frame)) != null) {
                JSONObject json;
                try {
                    json = new JSONObject(line);
                } catch (JSONException bad) {
                    if (packageName == null) break; // the first frame must be a hello
                    continue;
                }

                if (packageName == null) {
                    if (!Protocol.TYPE_HELLO.equals(json.optString("type"))) break;
                    String claimed = json.optString("package", "");
                    if (!authorize(claimed, json)) break;
                    packageName = claimed;
                    client.setSoTimeout(0); // an idle app is fine once it is known
                    repo.registerPackage(packageName);
                    counted = true;
                    onClientCountChanged(clients.incrementAndGet());
                    continue;
                }

                LogEntry entry = Protocol.decodeLog(json);
                if (entry == null) continue;
                if (limiter.tryAcquire()) {
                    repo.post(packageName, entry);
                } else {
                    dropped++;
                }

                long now = SystemClock.elapsedRealtime();
                if (dropped > 0 && now - lastNotice >= NOTICE_EVERY_MS) {
                    postNotice(getString(R.string.notice_rate_limited, dropped, packageName, MAX_LINES_PER_SECOND));
                    dropped = 0;
                    lastNotice = now;
                }
            }
        } catch (IOException ignored) {
            // client went away, sent an oversized frame, or never said hello
        } finally {
            if (dropped > 0 && packageName != null) {
                postNotice(getString(R.string.notice_rate_limited, dropped, packageName, MAX_LINES_PER_SECOND));
            }
            closeQuietly(client);
            sockets.remove(client);
            if (counted) onClientCountChanged(clients.decrementAndGet());
        }
    }

    /**
     * The hello frame must carry the token issued for exactly the package it claims. SDKs older than
     * protocol 2 send none; they are turned away unless {@link #ALLOW_LEGACY_CLIENTS} is on.
     */
    private boolean authorize(String claimedPackage, JSONObject hello) {
        if (claimedPackage.isEmpty()) return false;
        String token = hello.optString("token", "");
        if (TokenStore.get(this).verify(claimedPackage, token)) return true;

        boolean legacy = token.isEmpty() && hello.optInt("protocol", 1) < 2;
        if (legacy && ALLOW_LEGACY_CLIENTS) return true;

        // SDKs retry every few seconds; say it once in a while instead of on every attempt.
        long now = SystemClock.elapsedRealtime();
        Long last = lastRejectNotice.get(claimedPackage);
        if (last == null || now - last >= REJECT_NOTICE_EVERY_MS) {
            lastRejectNotice.put(claimedPackage, now);
            postNotice(getString(legacy ? R.string.notice_rejected_legacy : R.string.notice_rejected_token,
                    claimedPackage));
        }
        return false;
    }

    /**
     * Reads one newline-terminated frame, refusing anything longer than {@link #MAX_FRAME_CHARS}
     * so a peer can't make us buffer without bound.
     *
     * @return the frame, or null at the end of the stream
     */
    private static String readFrame(BufferedReader reader, StringBuilder buffer) throws IOException {
        buffer.setLength(0);
        int c;
        while ((c = reader.read()) != -1) {
            if (c == '\n') return buffer.toString();
            if (buffer.length() >= MAX_FRAME_CHARS) throw new IOException("frame too long");
            buffer.append((char) c);
        }
        return buffer.length() > 0 ? buffer.toString() : null;
    }

    /**
     * A line from the viewer itself, attributed to the viewer's package (never to a client's, so a
     * rejected app can't plant messages under someone else's name).
     */
    private void postNotice(String message) {
        repo.post(getPackageName(), new LogEntry(System.currentTimeMillis(), Process.myPid(),
                Process.myTid(), LogEntry.WARN, "TraceViewer", message));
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
