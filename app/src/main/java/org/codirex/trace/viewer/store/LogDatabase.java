package org.codirex.trace.viewer.store;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

@Database(entities = {SessionEntity.class, LogEntity.class}, version = 2, exportSchema = false)
public abstract class LogDatabase extends RoomDatabase {

    /** Version 2 stores the structured fields of a log line. */
    private static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE logs ADD COLUMN fields TEXT");
        }
    };

    public abstract LogDao dao();

    private static volatile LogDatabase instance;

    static LogDatabase get(Context context) {
        LogDatabase db = instance;
        if (db == null) {
            synchronized (LogDatabase.class) {
                db = instance;
                if (db == null) {
                    db = Room.databaseBuilder(context.getApplicationContext(), LogDatabase.class, "trace-history.db")
                            .addMigrations(MIGRATION_1_2)
                            .build();
                    instance = db;
                }
            }
        }
        return db;
    }
}
