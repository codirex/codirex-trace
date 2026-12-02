package org.codirex.trace.viewer.store;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {SessionEntity.class, LogEntity.class}, version = 1, exportSchema = false)
public abstract class LogDatabase extends RoomDatabase {

    public abstract LogDao dao();

    private static volatile LogDatabase instance;

    static LogDatabase get(Context context) {
        LogDatabase db = instance;
        if (db == null) {
            synchronized (LogDatabase.class) {
                db = instance;
                if (db == null) {
                    db = Room.databaseBuilder(context.getApplicationContext(), LogDatabase.class, "trace-history.db").build();
                    instance = db;
                }
            }
        }
        return db;
    }
}
