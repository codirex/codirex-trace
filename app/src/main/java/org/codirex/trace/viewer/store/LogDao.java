package org.codirex.trace.viewer.store;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

@Dao
public abstract class LogDao {

    @Insert
    public abstract long insertSession(SessionEntity session);

    @Insert
    abstract void insertLogs(List<LogEntity> rows);

    @Query("UPDATE sessions SET endedAt = :end, lineCount = lineCount + :added WHERE id = :id")
    abstract void bumpSession(long id, long end, int added);

    @Query("UPDATE sessions SET lineCount = lineCount - :removed WHERE id = :id")
    abstract void shrinkCount(long id, int removed);

    /** Writes a batch and updates the session's counters in one transaction. */
    @Transaction
    public void append(long sessionId, List<LogEntity> rows, long now) {
        insertLogs(rows);
        bumpSession(sessionId, now, rows.size());
    }

    @Query("SELECT * FROM sessions ORDER BY startedAt DESC")
    public abstract List<SessionEntity> sessions();

    @Query("SELECT DISTINCT packageName FROM logs WHERE sessionId = :id LIMIT 3")
    public abstract List<String> packages(long id);

    /** The newest {@code limit} lines of a session, newest first. */
    @Query("SELECT * FROM logs WHERE sessionId = :id ORDER BY id DESC LIMIT :limit")
    public abstract List<LogEntity> newest(long id, int limit);

    @Query("DELETE FROM sessions WHERE id = :id")
    public abstract void deleteSession(long id);

    @Query("DELETE FROM sessions")
    public abstract void deleteAll();

    @Query("SELECT COUNT(*) FROM logs")
    public abstract int logCount();

    /** Keeps the {@code keep} newest sessions. */
    @Query("DELETE FROM sessions WHERE id IN (SELECT id FROM sessions ORDER BY startedAt DESC LIMIT -1 OFFSET :keep)")
    public abstract int pruneSessions(int keep);

    @Query("DELETE FROM sessions WHERE lineCount = 0 AND id != :keepId")
    public abstract int deleteEmptyExcept(long keepId);

    /** @return how many sessions were deleted (0 or 1) */
    @Query("DELETE FROM sessions WHERE id = (SELECT id FROM sessions WHERE id != :keepId ORDER BY startedAt ASC LIMIT 1)")
    public abstract int deleteOldestExcept(long keepId);

    @Query("DELETE FROM logs WHERE id IN (SELECT id FROM logs WHERE sessionId = :id ORDER BY id ASC LIMIT :count)")
    abstract int deleteOldestLines(long id, int count);

    /** Drops the oldest {@code count} lines of one session and fixes its counter. */
    @Transaction
    public void trimSession(long id, int count) {
        shrinkCount(id, deleteOldestLines(id, count));
    }
}
