package org.codirex.trace.viewer.store;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** One run of collecting logs: starts with the first line after launch or after Clear. */
@Entity(tableName = "sessions")
public class SessionEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;
    public long startedAt;
    public long endedAt;
    public int lineCount;

    public static SessionEntity startedNow(long now) {
        SessionEntity s = new SessionEntity();
        s.startedAt = now;
        s.endedAt = now;
        return s;
    }
}
