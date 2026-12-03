package org.codirex.trace.viewer.store;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import org.codirex.trace.sdk.model.LogEntry;
import org.codirex.trace.viewer.data.LogItem;

/** A stored log line. Deleting its session deletes it too. */
@Entity(
        tableName = "logs",
        foreignKeys = @ForeignKey(
                entity = SessionEntity.class,
                parentColumns = "id",
                childColumns = "sessionId",
                onDelete = ForeignKey.CASCADE),
        indices = {@Index("sessionId")})
public class LogEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;
    public long sessionId;
    public String packageName;
    public long ts;
    public int pid;
    public int tid;
    public int level;
    public String tag;
    public String msg;
    /** Structured fields as a JSON object (see {@link FieldsJson}); null for most lines. */
    public String fields;

    public static LogEntity from(long sessionId, LogItem item) {
        LogEntry e = item.entry;
        LogEntity row = new LogEntity();
        row.sessionId = sessionId;
        row.packageName = item.packageName;
        row.ts = e.timestampMillis();
        row.pid = e.pid();
        row.tid = e.tid();
        row.level = e.level();
        row.tag = e.tag();
        row.msg = e.message();
        row.fields = FieldsJson.encode(e.fields());
        return row;
    }

    public LogItem toItem(long id) {
        return new LogItem(id, packageName, new LogEntry(ts, pid, tid, level,
                tag == null ? "" : tag, msg == null ? "" : msg, FieldsJson.decode(fields)));
    }
}
