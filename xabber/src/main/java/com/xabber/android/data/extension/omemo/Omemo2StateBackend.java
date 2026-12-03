// SPDX-License-Identifier: GPL-3.0-only
package com.xabber.android.data.extension.omemo;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import com.xabber.android.data.security.KeystoreCipher;
import java.io.File;
import java.io.IOException;
import org.jxmpp.jid.BareJid;
import omemo2.StateBackend;

/** One authenticated snapshot per local bare JID. Revision checks span all connections. */
public final class Omemo2StateBackend extends SQLiteOpenHelper implements StateBackend {
    private final String account;

    public Omemo2StateBackend(Context context, BareJid account) {
        super(context, databaseFile(context).getPath(), null, 1);
        this.account = account.toString();
    }

    private static File databaseFile(Context context) {
        return new File(context.getNoBackupFilesDir(), "omemo2-state.db");
    }

    /** Called after connections and background workers stop during full data erasure. */
    static void wipe(Context context) {
        File file = databaseFile(context);
        if (file.exists() && !SQLiteDatabase.deleteDatabase(file)) {
            throw new IllegalStateException("Could not erase OMEMO2 state");
        }
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE state (account TEXT PRIMARY KEY, revision INTEGER NOT NULL, snapshot BLOB NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int from, int to) {
        throw new IllegalStateException("Unsupported OMEMO2 database version");
    }

    private String purpose(long revision) {
        return "omemo2/state/" + revision + "/" + account;
    }

    @Override public byte[] load() {
        try (Cursor row = getReadableDatabase().query("state", new String[]{"revision", "snapshot"},
                "account=?", new String[]{account}, null, null, null)) {
            if (!row.moveToFirst()) return null;
            return KeystoreCipher.open(row.getBlob(1), purpose(row.getLong(0)));
        }
    }

    @Override public void commit(long expectedRevision, byte[] snapshot) throws Exception {
        if (expectedRevision < 0 || expectedRevision == Long.MAX_VALUE || snapshot == null || snapshot.length == 0)
            throw new IllegalArgumentException("Invalid OMEMO2 snapshot");
        long next = expectedRevision + 1;
        ContentValues values = new ContentValues();
        values.put("revision", next);
        values.put("snapshot", KeystoreCipher.seal(snapshot, purpose(next)));
        SQLiteDatabase db = getWritableDatabase();
        if (expectedRevision == 0) {
            values.put("account", account);
            db.insertOrThrow("state", null, values);
        } else if (db.update("state", values, "account=? AND revision=?",
                new String[]{account, Long.toString(expectedRevision)}) != 1) {
            throw new IOException("Stale OMEMO2 snapshot");
        }
    }
}
