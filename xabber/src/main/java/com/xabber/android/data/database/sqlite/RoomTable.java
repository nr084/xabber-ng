/**
 * Copyright (c) 2013, Redsolution LTD. All rights reserved.
 *
 * This file is part of Xabber project; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License, Version 3.
 *
 * Xabber is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License,
 * along with this program. If not, see http://www.gnu.org/licenses/.
 */
package com.xabber.android.data.database.sqlite;

import android.database.Cursor;
import android.content.ContentValues;
import com.xabber.android.data.security.RoomPasswordCipher;
import com.xabber.android.data.security.StorageSecurityException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteStatement;

import com.xabber.android.data.database.DatabaseManager;

/**
 * Storage with settings for the chat rooms.
 *
 * @author alexander.ivanov
 */
public class RoomTable extends AbstractAccountTable {

    private static final class Fields implements AbstractAccountTable.Fields {

        private Fields() {
        }

        /**
         * Bare jid of chat room.
         */
        public static final String ROOM = "room";

        /**
         * Nick in chat room.
         */
        public static final String NICKNAME = "nickname";

        /**
         * Password.
         */
        public static final String PASSWORD = "password";
        public static final String PASSWORD_ENCRYPTED = "password_encrypted";

        /**
         * Join on launch.
         */
        public static final String NEED_JOIN = "need_join";

    }

    private static final String NAME = "rooms";
    private static final String[] PROJECTION = new String[]{ Fields._ID,
            Fields.ACCOUNT, Fields.ROOM, Fields.NICKNAME, Fields.PASSWORD, Fields.NEED_JOIN, Fields.PASSWORD_ENCRYPTED };

    private final DatabaseManager databaseManager;
    private SQLiteStatement writeStatement;
    private final Object writeLock;

    private static RoomTable instance;

    public static RoomTable getInstance() {
        if (instance == null) {
            instance = new RoomTable(DatabaseManager.getInstance());
        }

        return instance;
    }

    private RoomTable(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
        writeStatement = null;
        writeLock = new Object();
    }

    @Override
    public void create(SQLiteDatabase db) {
        String sql;
        sql = "CREATE TABLE " + NAME + " (" + Fields._ID
                + " INTEGER PRIMARY KEY," + Fields.ACCOUNT + " TEXT,"
                + Fields.ROOM + " TEXT," + Fields.NICKNAME + " TEXT,"
                + Fields.PASSWORD + " TEXT," + Fields.NEED_JOIN + " INTEGER,"
                + Fields.PASSWORD_ENCRYPTED + " INTEGER NOT NULL DEFAULT 1);";
        DatabaseManager.execSQL(db, sql);
        sql = "CREATE UNIQUE INDEX " + NAME + "_list ON " + NAME + " ("
                + Fields.ACCOUNT + ", " + Fields.ROOM + ");";
        DatabaseManager.execSQL(db, sql);
    }

    @Override
    public void migrate(SQLiteDatabase db, int toVersion) {
        super.migrate(db, toVersion);
        String sql;
        switch (toVersion) {
            case 24:
                sql = "CREATE TABLE rooms (_id INTEGER PRIMARY KEY,"
                        + "account TEXT," + "room TEXT," + "nickname TEXT,"
                        + "password TEXT," + "timestamp INTEGER);";
                DatabaseManager.execSQL(db, sql);
                sql = "CREATE UNIQUE INDEX rooms_list ON rooms (account, room);";
                DatabaseManager.execSQL(db, sql);
                break;
            case 25:
                DatabaseManager.dropTable(db, "rooms");
                sql = "CREATE TABLE rooms (_id INTEGER PRIMARY KEY,"
                        + "account TEXT," + "room TEXT," + "nickname TEXT,"
                        + "password TEXT," + "need_join INTEGER);";
                DatabaseManager.execSQL(db, sql);
                sql = "CREATE UNIQUE INDEX rooms_list ON rooms (account, room);";
                DatabaseManager.execSQL(db, sql);
                break;
            case 71:
                DatabaseManager.execSQL(db, "ALTER TABLE rooms ADD COLUMN password_encrypted INTEGER NOT NULL DEFAULT 0;");
                break;
            default:
                break;
        }
    }

    /**
     * Adds or updates room.
     */
    public void write(String account, String room, String nickname, String password, boolean join) {
        synchronized (writeLock) {
            if (writeStatement == null) {
                SQLiteDatabase db = databaseManager.getWritableDatabase();
                writeStatement = db.compileStatement("INSERT OR REPLACE INTO " + NAME
                                + " (" + Fields.ACCOUNT + ", " + Fields.ROOM
                                + ", " + Fields.NICKNAME + ", "
                                + Fields.PASSWORD + ", " + Fields.NEED_JOIN + ", " + Fields.PASSWORD_ENCRYPTED
                                + ") VALUES (?, ?, ?, ?, ?, ?);");
            }
            writeStatement.bindString(1, account);
            writeStatement.bindString(2, room);
            writeStatement.bindString(3, nickname);
            writeStatement.bindString(4, RoomPasswordCipher.encrypt(password, account, room));
            writeStatement.bindLong(5, join ? 1 : 0);
            writeStatement.bindLong(6, 1);
            writeStatement.execute();
        }
    }

    /**
     * Removes room.
     */
    public void remove(String account, String room) {
        SQLiteDatabase db = databaseManager.getWritableDatabase();
        db.delete(NAME, Fields.ACCOUNT + " = ? AND " + Fields.ROOM + " = ?", new String[]{account, room});
    }

    @Override
    protected String getTableName() {
        return NAME;
    }

    @Override
    protected String[] getProjection() {
        return PROJECTION;
    }

    @Override
    protected String getListOrder() {
        return Fields.NEED_JOIN;
    }

    public static long getId(Cursor cursor) {
        return cursor.getLong(cursor.getColumnIndexOrThrow(Fields._ID));
    }

    public static String getRoom(Cursor cursor) {
        return cursor.getString(cursor.getColumnIndexOrThrow(Fields.ROOM));
    }

    public static String getNickname(Cursor cursor) {
        return cursor.getString(cursor.getColumnIndexOrThrow(Fields.NICKNAME));
    }

    public static String getPassword(Cursor cursor) {
        if (cursor.getInt(cursor.getColumnIndexOrThrow(Fields.PASSWORD_ENCRYPTED)) != 1) {
            throw new StorageSecurityException("Legacy room passwords have not been protected yet");
        }
        return RoomPasswordCipher.decrypt(cursor.getString(cursor.getColumnIndexOrThrow(Fields.PASSWORD)),
                getAccount(cursor), getRoom(cursor));
    }

    /** Called before MUC/account managers load. SQLite commits all rewrites or none. */
    public void encryptLegacyPasswords() {
        SQLiteDatabase db = databaseManager.getWritableDatabase();
        db.beginTransaction();
        try (Cursor cursor = db.query(NAME, PROJECTION, null, null, null, null, null)) {
            while (cursor.moveToNext()) {
                String value = cursor.getString(cursor.getColumnIndexOrThrow(Fields.PASSWORD));
                String account = getAccount(cursor);
                String room = getRoom(cursor);
                if (cursor.getInt(cursor.getColumnIndexOrThrow(Fields.PASSWORD_ENCRYPTED)) == 1) {
                    // Validate existing records first. Missing keys must never be replaced silently.
                    RoomPasswordCipher.decrypt(value, account, room);
                    continue;
                }
                String encrypted = RoomPasswordCipher.encrypt(value, account, room);
                if (!java.util.Objects.equals(value == null ? "" : value,
                        RoomPasswordCipher.decrypt(encrypted, account, room))) {
                    throw new StorageSecurityException("Room password migration verification failed");
                }
                ContentValues fields = new ContentValues();
                fields.put(Fields.PASSWORD, encrypted);
                fields.put(Fields.PASSWORD_ENCRYPTED, 1);
                if (db.update(NAME, fields, Fields._ID + " = ?",
                        new String[]{Long.toString(getId(cursor))}) != 1) {
                    throw new StorageSecurityException("Room password migration source changed");
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public static boolean needJoin(Cursor cursor) {
        return cursor.getLong(cursor.getColumnIndexOrThrow(Fields.NEED_JOIN)) != 0;
    }

}