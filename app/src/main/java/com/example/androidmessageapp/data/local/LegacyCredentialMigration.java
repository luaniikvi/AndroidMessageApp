package com.example.androidmessageapp.data.local;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Retains profile IDs and all dependent rows; local credentials have no successor. */
public final class LegacyCredentialMigration {
    private LegacyCredentialMigration() { }

    /** Migration commits before this runs; remove pre-upgrade credential pages from WAL too. */
    static void truncateJournal(SupportSQLiteDatabase db) {
        try (android.database.Cursor result = db.query("PRAGMA wal_checkpoint(TRUNCATE)")) {
            if (!result.moveToFirst() || result.getInt(0) != 0)
                throw new IllegalStateException("Legacy database checkpoint incomplete");
        }
    }
    public static final Migration FROM_1_TO_2 = new Migration(1, 2) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            try (android.database.Cursor result = db.query("PRAGMA secure_delete=ON")) {
                if (!result.moveToFirst() || result.getInt(0) != 1)
                    throw new IllegalStateException("Legacy secure deletion unavailable");
            }
            // Foreign keys stay enabled. Dropping users cascades, so snapshot children first.
            String[] children = {"messages", "conversation_members", "friends", "friend_requests"};
            for (String table : children)
                db.execSQL("CREATE TEMP TABLE saved_" + table + " AS SELECT * FROM " + table);
            db.execSQL("CREATE TABLE users_without_credentials (id TEXT NOT NULL PRIMARY KEY, "
                    + "email TEXT NOT NULL, name TEXT NOT NULL)");
            db.execSQL("INSERT INTO users_without_credentials SELECT id, email, name FROM users");
            db.execSQL("DROP TABLE users");
            db.execSQL("ALTER TABLE users_without_credentials RENAME TO users");
            db.execSQL("CREATE UNIQUE INDEX index_users_email ON users(email)");
            for (String table : children) {
                db.execSQL("INSERT OR REPLACE INTO " + table + " SELECT * FROM saved_" + table);
                db.execSQL("DROP TABLE saved_" + table);
            }
        }
    };

    public static final Migration FROM_2_TO_3 = new Migration(2, 3) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("CREATE TABLE chat_cache (serverId TEXT NOT NULL, userId TEXT NOT NULL, "
                    + "cacheKey TEXT NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(serverId, userId, cacheKey))");
        }
    };
}
