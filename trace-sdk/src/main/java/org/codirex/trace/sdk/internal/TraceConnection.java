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
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Client side of the viewer link. Buffers frames (bounded, oldest dropped first) and keeps
 * reconnecting, so logs produced before the viewer is up are still delivered once it is.
 */
public final class TraceConnection {

    private static final int MAX_BUFFERED = 5_000;
    private static final int BATCH = 256;
    private static final int CONNECT_TIMEOUT_MS = 1_000;

    private final Context appContext;
    private final String helloFrame;
    private final BlockingQueue<String> queue = new ArrayBlockingQueue<>(MAX_BUFFERED);
    private volatile boolean running;
    private volatile Socket socket;
    private Thread thread;

    public TraceConnection(Context appContext, String helloFrame) {
        this.appContext = appContext;
        this.helloFrame = helloFrame;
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
        String frame = Protocol.encodeLog(entry);
        while (!queue.offer(frame)) queue.poll();
    }

    private void loop() {
        long backoff = 300;
        int failures = 0;
        while (running) {
            Socket s = new Socket();
            try {
                s.connect(new InetSocketAddress(Protocol.HOST, Protocol.PORT), CONNECT_TIMEOUT_MS);
                s.setTcpNoDelay(true);
                socket = s;
                failures = 0;
                backoff = 300;
                pump(s);
            } catch (IOException e) {
                // fall through to retry
            } finally {
                closeQuietly(s);
                socket = null;
            }
            if (!running) break;

            // Wake the viewer on the first failure and then every ~10 attempts.
            if (failures % 10 == 0) ViewerLauncher.tryStart(appContext);
            failures++;
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException e) {
                break;
            }
            backoff = Math.min(backoff * 2, 3_000);
        }
    }

    private void pump(Socket s) throws IOException {
        BufferedWriter out = new BufferedWriter(
                new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), 16 * 1024);
        out.write(helloFrame);
        out.write('\n');
        out.flush();

        List<String> batch = new ArrayList<>(BATCH);
        while (running) {
            String first;
            try {
                first = queue.poll(500, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                return;
            }
            if (first == null) continue;
            batch.clear();
            batch.add(first);
            queue.drainTo(batch, BATCH - 1);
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
