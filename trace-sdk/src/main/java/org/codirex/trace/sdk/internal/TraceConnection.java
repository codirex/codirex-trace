package org.codirex.trace.sdk.internal;

import android.content.Context;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.sdk.protocol.Protocol;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Client side of the viewer link. Buffers frames (bounded, oldest dropped first) and keeps
 * reconnecting, so logs produced before the viewer is up are still delivered once it is.
 * Every connection starts with a fresh token from the viewer, so a viewer reinstall just works.
 */
public final class TraceConnection {

    /** Gives the token for the next connection attempt; null while the viewer is not available. */
    interface TokenSource {
        String fetch();
    }

    private static final int MAX_BUFFERED = 5_000;
    private static final int BATCH = 256;
    private static final int CONNECT_TIMEOUT_MS = 1_000;

    private final TokenSource tokens;
    private final Runnable wakeViewer;
    private final String host;
    private final int port;
    private final String packageName;
    private final int pid;
    private final String sdkVersion;
    private final FrameBuffer buffer = new FrameBuffer(MAX_BUFFERED);
    private volatile boolean running;
    private volatile Socket socket;
    private Thread thread;

    public TraceConnection(Context appContext, String packageName, int pid, String sdkVersion) {
        this(() -> TokenClient.fetch(appContext), () -> ViewerLauncher.tryStart(appContext),
                Protocol.HOST, Protocol.PORT, packageName, pid, sdkVersion);
    }

    /** Everything the connection needs from the outside, so it can be exercised against a fake viewer. */
    TraceConnection(TokenSource tokens, Runnable wakeViewer, String host, int port,
                    String packageName, int pid, String sdkVersion) {
        this.tokens = tokens;
        this.wakeViewer = wakeViewer;
        this.host = host;
        this.port = port;
        this.packageName = packageName;
        this.pid = pid;
        this.sdkVersion = sdkVersion;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::loop, "codirex-trace-link");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        closeQuietly(socket);
        if (thread != null) thread.interrupt();
    }

    /** Never blocks the logcat reader: when full, the oldest buffered frame is dropped. */
    public void offer(LogEntry entry) {
        buffer.offer(Protocol.encodeLog(entry));
    }

    private void loop() {
        long backoff = 300;
        int failures = 0;
        while (running) {
            // Asking the provider also starts the viewer's process if it isn't running.
            String token = tokens.fetch();
            if (token != null) {
                Socket s = new Socket();
                try {
                    s.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
                    s.setTcpNoDelay(true);
                    socket = s;
                    failures = 0;
                    backoff = 300;
                    pump(s, Protocol.encodeHello(packageName, pid, sdkVersion, token));
                } catch (IOException e) {
                    // fall through to retry
                } finally {
                    closeQuietly(s);
                    socket = null;
                }
            }
            if (!running) break;

            // Wake the viewer on the first failure and then every ~10 attempts.
            if (failures % 10 == 0) wakeViewer.run();
            failures++;
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException e) {
                break;
            }
            backoff = Math.min(backoff * 2, 3_000);
        }
    }

    private void pump(Socket s, String helloFrame) throws IOException {
        BufferedWriter out = new BufferedWriter(
                new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), 16 * 1024);
        out.write(helloFrame);
        out.write('\n');
        out.flush();

        List<String> batch = new ArrayList<>(BATCH);
        while (running) {
            String first;
            try {
                first = buffer.poll(500, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                return;
            }
            if (first == null) continue;
            batch.clear();
            batch.add(first);
            buffer.drainTo(batch, BATCH - 1);
            for (String frame : batch) {
                out.write(frame);
                out.write('\n');
            }
            out.flush(); // throws if the viewer went away -> caller reconnects
        }
    }

    private static void closeQuietly(Socket s) {
        if (s == null) return;
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }
}
