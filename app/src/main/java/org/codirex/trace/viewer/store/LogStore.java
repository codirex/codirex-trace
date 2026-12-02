package org.codirex.trace.viewer.store;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import org.codirex.trace.viewer.data.LogItem;
import org.codirex.trace.viewer.data.LogRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Saves every received log to a local database, grouped into sessions, and reads old sessions
 * back. Writing happens on its own thread and never blocks the UI; if the disk can't keep up
 * under a flood, the oldest waiting batches are dropped rather than growing memory.
 *
 * <p>History is bounded: at most {@link #MAX_SESSIONS} sessions and {@link #MAX_ROWS} lines in total.
 */
public final class LogStore implements LogRepository.Sink {

    /** One session as shown in the history list. */
    public static final class SessionInfo {
        public final long id;
        public final long startedAt;
        public final long endedAt;
        public final int lineCount;
        public final String packages;

        SessionInfo(SessionEntity s, String packages) {
            this.id = s.id;
            this.startedAt = s.startedAt;
            this.endedAt = s.endedAt;
            this.lineCount = s.lineCount;
            this.packages = packages;
        }
    }

    public interface Callback<T> {
        void onResult(T value);
    }

    /** Most lines loaded from one session into the viewer (its newest ones). */
    public static final int MAX_OPEN = 50_000;

    private static final int MAX_SESSIONS = 30;
    private static final int MAX_ROWS = 400_000;
    private static final long TRIM_CHECK_EVERY_MS = 30_000;
    private static final String PREFS = "trace_history";
    private static final String KEY_ENABLED = "enabled";

    private static LogStore instance;

    /** Call once from Application.onCreate. */
    public static synchronized void init(@NonNull Context context) {
        if (instance != null) return;
        instance = new LogStore(context.getApplicationContext());
        LogRepository.get().setSink(instance);
    }

    public static synchronized LogStore get() {
        return instance;
    }

    private final SharedPreferences prefs;
    private final LogDao dao;
    private final Handler main = new Handler(Looper.getMainLooper());
    // Batches of new logs; under pressure the oldest waiting batch is dropped.
    private final ExecutorService writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(256), new ThreadPoolExecutor.DiscardOldestPolicy());
    private final ExecutorService reader = Executors.newSingleThreadExecutor();

    private volatile boolean enabled;
    private volatile boolean newSessionNext = true;
    private long sessionId = -1;  // writer thread only
    private long lastTrimCheck;   // writer thread only

    private LogStore(Context context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        enabled = prefs.getBoolean(KEY_ENABLED, true);
        dao = LogDatabase.get(context).dao();
    }

    // ---- settings ----

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean on) {
        enabled = on;
        newSessionNext = true; // turning it back on starts a fresh session
        prefs.edit().putBoolean(KEY_ENABLED, on).apply();
    }

    // ---- LogRepository.Sink (main thread) ----

    @Override
    public void onBatch(List<LogItem> batch) {
        if (!enabled || batch.isEmpty()) return;
        final List<LogItem> copy = new ArrayList<>(batch);
        writer.execute(() -> write(copy));
    }

    @Override
    public void onClear() {
        newSessionNext = true; // what comes after Clear is a new session
    }

    // ---- writing (writer thread) ----

    private void write(List<LogItem> items) {
        try {
            writeBatch(items);
        } catch (RuntimeException first) {
            // e.g. the session was deleted from the history screen while it was still running
            sessionId = -1;
            try {
                writeBatch(items);
            } catch (RuntimeException ignored) {
                // drop this batch; history is best effort
            }
        }
    }

    private void writeBatch(List<LogItem> items) {
        long now = System.currentTimeMillis();
        if (newSessionNext) {
            newSessionNext = false;
            sessionId = -1;
        }
        if (sessionId < 0) {
            sessionId = dao.insertSession(SessionEntity.startedNow(now));
            dao.deleteEmptyExcept(sessionId);
            dao.pruneSessions(MAX_SESSIONS);
        }
        List<LogEntity> rows = new ArrayList<>(items.size());
        for (LogItem item : items) rows.add(LogEntity.from(sessionId, item));
        dao.append(sessionId, rows, now);
        trimIfNeeded(now);
    }

    /** Keeps the whole history under {@link #MAX_ROWS} lines by dropping the oldest data first. */
    private void trimIfNeeded(long now) {
        if (now - lastTrimCheck < TRIM_CHECK_EVERY_MS) return;
        lastTrimCheck = now;
        int total = dao.logCount();
        for (int guard = 0; total > MAX_ROWS && guard < 20; guard++) {
            if (dao.deleteOldestExcept(sessionId) == 0) { // only the running session is left
                dao.trimSession(sessionId, total - MAX_ROWS);
                return;
            }
            total = dao.logCount();
        }
    }

    // ---- reading and deleting (callbacks on the main thread) ----

    public void loadSessions(@NonNull Callback<List<SessionInfo>> callback) {
        reader.execute(() -> {
            List<SessionInfo> out = new ArrayList<>();
            try {
                for (SessionEntity s : dao.sessions()) {
                    out.add(new SessionInfo(s, String.join(", ", dao.packages(s.id))));
                }
            } catch (RuntimeException ignored) {
                // show what we have
            }
            main.post(() -> callback.onResult(out));
        });
    }

    /** Loads the newest {@link #MAX_OPEN} lines of a session as viewer items (with fresh ids). */
    public void loadSession(long id, @NonNull Callback<List<LogItem>> callback) {
        reader.execute(() -> {
            List<LogItem> items = new ArrayList<>();
            try {
                List<LogEntity> rows = dao.newest(id, MAX_OPEN);
                Collections.reverse(rows); // oldest first
                long base = LogRepository.get().reserveIds(rows.size());
                for (int i = 0; i < rows.size(); i++) items.add(rows.get(i).toItem(base + i));
            } catch (RuntimeException ignored) {
                // empty result
            }
            main.post(() -> callback.onResult(items));
        });
    }

    public void deleteSession(long id, @NonNull Runnable done) {
        reader.execute(() -> {
            try {
                dao.deleteSession(id);
            } catch (RuntimeException ignored) {
            }
            main.post(done);
        });
    }

    public void clearHistory(@NonNull Runnable done) {
        reader.execute(() -> {
            try {
                dao.deleteAll();
            } catch (RuntimeException ignored) {
            }
            newSessionNext = true;
            main.post(done);
        });
    }
}
