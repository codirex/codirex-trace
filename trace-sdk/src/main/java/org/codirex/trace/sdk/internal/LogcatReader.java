package org.codirex.trace.sdk.internal;

import android.os.Build;
import android.os.Process;

import org.codirex.trace.sdk.Trace;
import org.codirex.trace.sdk.model.LogEntry;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Runs {@code logcat} through ProcessBuilder and feeds this app's lines to a sink. Restarts if logcat dies. */
public final class LogcatReader {

    private final Consumer<LogEntry> sink;
    private final int myPid = Process.myPid();
    private volatile boolean running;
    private volatile java.lang.Process process;
    private Thread thread;

    public LogcatReader(Consumer<LogEntry> sink) {
        this.sink = sink;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        thread = new Thread(this::loop, "codirex-trace-logcat");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        java.lang.Process p = process;
        if (p != null) p.destroy();
        if (thread != null) thread.interrupt();
    }

    private void loop() {
        long backoff = 500;
        while (running) {
            long startedAt = System.currentTimeMillis();
            try {
                runOnce();
            } catch (IOException ignored) {
                // logcat unavailable or died; retry below
            }
            if (!running) break;
            // Healthy runs reset the backoff; fast failures back off up to 5s.
            backoff = System.currentTimeMillis() - startedAt > 10_000 ? 500 : Math.min(backoff * 2, 5_000);
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private void runOnce() throws IOException {
        List<String> cmd = new ArrayList<>();
        cmd.add("logcat");
        cmd.add("-v");
        cmd.add("threadtime");
        // --pid exists from API 24; below that we filter by pid ourselves (always done, as a safety net).
        if (Build.VERSION.SDK_INT >= 24) cmd.add("--pid=" + myPid);

        java.lang.Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        process = p;
        try (BufferedReader reader =
                     new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (running && (line = reader.readLine()) != null) {
                LogEntry entry = LogcatParser.parse(line, System.currentTimeMillis());
                if (entry == null || entry.pid() != myPid) continue;
                if (Trace.LOG_TAG.equals(entry.tag())) continue; // never forward our own diagnostics
                sink.accept(entry);
            }
        } finally {
            p.destroy();
            process = null;
        }
    }
}
