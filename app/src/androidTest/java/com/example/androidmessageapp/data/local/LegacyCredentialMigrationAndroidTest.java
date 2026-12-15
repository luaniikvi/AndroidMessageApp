package com.example.androidmessageapp.data.local;

import android.content.Context;
import android.database.Cursor;
import androidx.room.Room;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.platform.app.InstrumentationRegistry;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Upgrades exported Room schemas with real foreign key cascades and schema validation. */
public class LegacyCredentialMigrationAndroidTest {
    @Test public void backupAndTransferOnlyAllowReservedAppearanceFile() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        for (String resource : new String[]{"backup_rules", "data_extraction_rules"}) {
            int id = context.getResources().getIdentifier(resource, "xml", context.getPackageName());
            assertNotEquals(0, id);
            int includes = 0;
            try (android.content.res.XmlResourceParser xml = context.getResources().getXml(id)) {
                while (xml.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (xml.getEventType() != org.xmlpull.v1.XmlPullParser.START_TAG) continue;
                    assertNotEquals("exclude", xml.getName());
                    if ("include".equals(xml.getName())) {
                        includes++;
                        assertEquals("sharedpref", xml.getAttributeValue(null, "domain"));
                        assertEquals("backup_appearance.xml", xml.getAttributeValue(null, "path"));
                    }
                }
            }
            assertEquals(resource.equals("backup_rules") ? 1 : 2, includes);
        }
    }

    static SupportSQLiteOpenHelper createDatabase(Context context, String name, int version) {
        context.deleteDatabase(name);
        return new FrameworkSQLiteOpenHelperFactory().create(
                SupportSQLiteOpenHelper.Configuration.builder(context).name(name)
                .callback(new SupportSQLiteOpenHelper.Callback(version) {
                    @Override public void onConfigure(SupportSQLiteDatabase db) {
                        db.setForeignKeyConstraintsEnabled(true);
                    }
                    @Override public void onCreate(SupportSQLiteDatabase db) {
                        try (java.io.InputStream input = InstrumentationRegistry.getInstrumentation()
                                .getContext().getAssets().open(
                                "com.example.androidmessageapp.data.local.AppDatabase/" + version + ".json")) {
                            JSONObject schema = new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8))
                                    .getJSONObject("database");
                            JSONArray entities = schema.getJSONArray("entities");
                            for (int i = 0; i < entities.length(); i++) {
                                JSONObject entity = entities.getJSONObject(i);
                                db.execSQL(entity.getString("createSql").replace("${TABLE_NAME}", entity.getString("tableName")));
                                JSONArray indices = entity.optJSONArray("indices");
                                if (indices != null) for (int j = 0; j < indices.length(); j++)
                                    db.execSQL(indices.getJSONObject(j).getString("createSql")
                                            .replace("${TABLE_NAME}", entity.getString("tableName")));
                            }
                        } catch (Exception failure) { throw new IllegalStateException(failure); }
                    }
                    @Override public void onUpgrade(SupportSQLiteDatabase db, int oldVersion, int newVersion) {
                        throw new AssertionError("Fixture only");
                    }
                }).build());
    }

    @Test public void upgradeRemovesCredentialsAndPreservesEveryRelatedRow() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String name = "legacy-credential-migration-test.db";
        String marker = "synthetic-legacy-secret-marker";
        SupportSQLiteOpenHelper helper = createDatabase(context, name, 1);
        AppDatabase upgraded = null;
        try {
            helper.setWriteAheadLoggingEnabled(true);
            SupportSQLiteDatabase old = helper.getWritableDatabase();
            old.execSQL("INSERT INTO users VALUES ('alice','alice@example.invalid',?,'Alice')", new Object[]{marker});
            old.execSQL("INSERT INTO users VALUES ('bob','bob@example.invalid',?,'Bob')", new Object[]{marker});
            old.execSQL("INSERT INTO conversations VALUES ('room','Retained room','GROUP')");
            old.execSQL("INSERT INTO messages VALUES ('message','alice','room','Retained message',123)");
            old.execSQL("INSERT INTO conversation_members VALUES ('room','alice'),('room','bob')");
            old.execSQL("INSERT INTO friends VALUES ('alice','bob',456)");
            old.execSQL("INSERT INTO friend_requests VALUES ('request','bob','alice','PENDING',789)");
            helper.close();
            upgraded = Room.databaseBuilder(context, AppDatabase.class, name)
                    .addMigrations(LegacyCredentialMigration.FROM_1_TO_2,
                            LegacyCredentialMigration.FROM_2_TO_3).build();
            SupportSQLiteDatabase db = upgraded.getOpenHelper().getWritableDatabase();
            LegacyCredentialMigration.truncateJournal(db);
            assertEquals(4, db.getVersion());
            assertEquals("alice|alice@example.invalid|Alice;bob|bob@example.invalid|Bob", rows(db, "SELECT id,email,name FROM users ORDER BY id"));
            assertEquals("room|Retained room|GROUP", rows(db, "SELECT * FROM conversations"));
            assertEquals("message|alice|room|Retained message|123", rows(db, "SELECT * FROM messages"));
            assertEquals("room|alice;room|bob", rows(db, "SELECT * FROM conversation_members ORDER BY user_id"));
            assertEquals("alice|bob|456", rows(db, "SELECT * FROM friends"));
            assertEquals("request|bob|alice|PENDING|789", rows(db, "SELECT * FROM friend_requests"));
            assertEquals("", rows(db, "PRAGMA foreign_key_check"));
            try (Cursor columns = db.query("PRAGMA table_info(users)")) {
                while (columns.moveToNext()) assertNotEquals("password", columns.getString(1));
            }
            // Credentials must also disappear from free pages, not just the SQL projection.
            for (String suffix : new String[]{"", "-wal", "-shm", "-journal"}) {
                java.io.File file = context.getDatabasePath(name + suffix);
                if (file.exists()) assertFalse("Credential bytes in " + suffix,
                        new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1).contains(marker));
            }
            // The preserved foreign keys still enforce their original semantics.
            db.execSQL("DELETE FROM users WHERE id='alice'");
            assertEquals("", rows(db, "SELECT * FROM messages"));
            assertEquals("room|bob", rows(db, "SELECT * FROM conversation_members"));
            assertEquals("", rows(db, "PRAGMA foreign_key_check"));
        } finally {
            helper.close();
            if (upgraded != null) upgraded.close();
            context.deleteDatabase(name);
        }
    }

    private static String rows(SupportSQLiteDatabase db, String sql) {
        StringBuilder result = new StringBuilder();
        try (Cursor cursor = db.query(sql)) {
            while (cursor.moveToNext()) {
                if (result.length() > 0) result.append(';');
                for (int i = 0; i < cursor.getColumnCount(); i++) {
                    if (i > 0) result.append('|');
                    result.append(cursor.getString(i));
                }
            }
        }
        return result.toString();
    }
}
