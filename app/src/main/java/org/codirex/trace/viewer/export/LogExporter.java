package org.codirex.trace.viewer.export;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.viewer.data.LogItem;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Writes logs to a text file in the app cache (off the main thread) and exposes it through FileProvider. */
public final class LogExporter {

    public interface Callback {
        void onExported(@NonNull Uri uri, int count);
        void onFailed(@NonNull Exception error);
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private LogExporter() {}

    /**
     * @param items a private copy of the logs to write (it is read on a background thread)
     */
    public static void export(@NonNull Context context, @NonNull List<LogItem> items, @NonNull Callback callback) {
        final Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                File dir = new File(app.getCacheDir(), "exports");
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Can't create " + dir);
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
                    f.delete(); // keep only the latest export

                Date now = new Date();
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now);
                File file = new File(dir, "codirex-trace-" + stamp + ".txt");
                write(file, items, now);

                Uri uri = FileProvider.getUriForFile(app, app.getPackageName() + ".fileprovider", file);
                MAIN.post(() -> callback.onExported(uri, items.size()));
            } catch (Exception e) {
                MAIN.post(() -> callback.onFailed(e));
            }
        });
    }

    private static void write(File file, List<LogItem> items, Date now) throws IOException {
        SimpleDateFormat time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
        try (BufferedWriter out = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8), 64 * 1024)) {
            out.write("# Codirex Trace export\n");
            out.write("# Exported: " + time.format(now) + "\n");
            out.write("# Lines: " + items.size() + "\n");
            out.write("# Format: time pid-tid level/tag (app): message  {key=value, ...}\n\n");

            Date date = new Date();
            for (LogItem item : items) {
                LogEntry e = item.entry;
                date.setTime(e.timestampMillis());
                out.write(time.format(date));
                out.write(' ');
                out.write(Integer.toString(e.pid()));
                out.write('-');
                out.write(Integer.toString(e.tid()));
                out.write(' ');
                out.write(e.levelLetter());
                out.write('/');
                out.write(e.tag());
                out.write(" (");
                out.write(item.packageName);
                out.write("): ");
                out.write(e.message());
                if (!e.fields().isEmpty()) { // structured fields from the Trace API
                    out.write("  {");
                    out.write(item.fieldsText());
                    out.write('}');
                }
                out.write('\n');
            }
        }
    }
}
