package com.xabber.android.data.database;


import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import com.xabber.android.data.security.EncryptedRealm;
import com.xabber.android.data.security.StorageSecurityException;
import java.util.Objects;
import android.os.Looper;

import com.xabber.android.data.Application;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.database.messagerealm.ForwardId;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.database.messagerealm.SyncInfo;
import com.xabber.android.data.database.realm.ContactGroup;
import com.xabber.android.data.database.realm.ContactRealm;
import com.xabber.android.data.database.sqlite.MessageTable;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.log.LogManager;

import org.jxmpp.stringprep.XmppStringprepException;

import java.lang.reflect.Field;
import java.util.Date;

import io.realm.DynamicRealm;
import io.realm.DynamicRealmObject;
import io.realm.FieldAttribute;
import io.realm.Realm;
import io.realm.RealmConfiguration;
import io.realm.RealmMigration;
import io.realm.RealmObjectSchema;
import io.realm.RealmQuery;
import io.realm.RealmResults;
import io.realm.RealmSchema;
import io.realm.Sort;
import io.realm.annotations.RealmModule;

public class MessageDatabaseManager {
    private static final String REALM_MESSAGE_DATABASE_NAME = "xabber.realm";
    static final int REALM_MESSAGE_DATABASE_VERSION = 35;
    private volatile RealmConfiguration realmConfiguration;

    private static MessageDatabaseManager instance;

    private Realm realmUiThread;

    public static synchronized MessageDatabaseManager getInstance() {
        if (instance == null) {
            instance = new MessageDatabaseManager();
        }

        return instance;
    }

    private MessageDatabaseManager() {
        Realm.init(Application.getInstance());
    }

    /** Called by DatabaseManager on its initialization worker before data is exposed to the UI. */
    void prepareEncryptedStorage() { configuration(); }

    void recoverInterruptedUploads() {
        try (Realm realm = getNewBackgroundRealm()) {
            var pending = realm.where(MessageItem.class)
                    .equalTo(MessageItem.Fields.INCOMING, false)
                    .equalTo(MessageItem.Fields.IS_IN_PROGRESS, true).findAll();
            if (pending.isEmpty()) return;
            String error = Application.getInstance().getString(com.xabber.android.R.string.ng_upload_interrupted);
            realm.executeTransaction(db -> {
                for (MessageItem message : new java.util.ArrayList<>(pending)) {
                    message.setInProgress(false);
                    boolean sent = message.getOriginalStanza() != null || message.isDelivered()
                            || message.isDisplayed() || message.isReceivedFromMessageArchive();
                    message.setSent(sent);
                    if (!sent) {
                        message.setError(true);
                        message.setErrorDescription(error);
                    }
                }
            });
        }
    }

    private synchronized RealmConfiguration configuration() {
        if (realmConfiguration == null) {
            realmConfiguration = EncryptedRealm.prepare(Application.getInstance(),
                    REALM_MESSAGE_DATABASE_NAME, this::createRealmConfigurationBuilder);
        }
        return realmConfiguration;
    }

    /**
     * Creates new realm instance for use from background thread.
     * Realm should be closed after use.
     *
     * @return new realm instance
     * @throws 'IllegalStateException' if called from UI (main) thread
     */
    public Realm getNewBackgroundRealm() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException("Request background thread message realm from UI thread");
        }

        return Realm.getInstance(configuration());
    }

    /**
     * Returns realm instance for use from UI (main) thread.
     * Do not close realm after use!
     *
     * @return realm instance for UI thread
     * @throws 'IllegalStateException' if called from background thread
     */
    public Realm getRealmUiThread() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            throw new IllegalStateException("Request UI thread message realm from non UI thread");
        }

        if (realmUiThread == null) {
            realmUiThread = Realm.getInstance(configuration());
        }

        return realmUiThread;
    }

    public static RealmResults<MessageItem> getChatMessages(Realm realm, AccountJid accountJid, UserJid userJid) {
        return getChatMessagesQuery(realm, accountJid, userJid)
                .sort(MessageItem.Fields.TIMESTAMP, Sort.ASCENDING).findAll();
    }

    public RealmResults<MessageItem> getChatMessagesAsync(AccountJid accountJid, UserJid userJid) {
        return getChatMessagesQuery(getRealmUiThread(), accountJid, userJid)
                .sort(MessageItem.Fields.TIMESTAMP, Sort.ASCENDING).findAllAsync();
    }

    public static RealmQuery<MessageItem> getChatMessagesQuery(Realm realm, AccountJid accountJid, UserJid userJid) {
        return realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, accountJid.toString())
                .equalTo(MessageItem.Fields.USER, userJid.toString())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .isNotNull(MessageItem.Fields.TEXT);
                //.isNotEmpty(MessageItem.Fields.TEXT);
    }


    void clearAllData() {
        // Clear data transactionally. Deleting a Realm while the UI instance is open is invalid.
        try (Realm realm = getNewBackgroundRealm()) {
            realm.executeTransaction(Realm::deleteAll);
        }
    }

    void clearCache() {
        try (Realm realm = getNewBackgroundRealm()) {
            realm.executeTransaction(transaction -> {
                transaction.delete(MessageItem.class);
                transaction.delete(SyncInfo.class);
                transaction.delete(Attachment.class);
                transaction.delete(ForwardId.class);
                // ContactRealm and ContactGroup persist: clearing cache promises to retain roster data.
            });
        }
    }

    public void removeAccountMessages(final AccountJid account) {
        Realm realm = getNewBackgroundRealm();
        realm.executeTransaction(new Realm.Transaction() {
            @Override
            public void execute(Realm realm) {
                realm.where(MessageItem.class)
                        .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                        .findAll()
                        .deleteAllFromRealm();

                realm.where(SyncInfo.class)
                        .equalTo(SyncInfo.FIELD_ACCOUNT, account.toString())
                        .findAll()
                        .deleteAllFromRealm();
            }
        });
        realm.close();
    }


    @RealmModule(classes = {MessageItem.class, SyncInfo.class, Attachment.class, ForwardId.class,
            ContactRealm.class, ContactGroup.class})
    static class MessageRealmDatabaseModule {
    }

    private RealmConfiguration.Builder createRealmConfigurationBuilder(String name) {
        return new RealmConfiguration.Builder()
                .name(name)
                .allowWritesOnUiThread(true)
                .schemaVersion(REALM_MESSAGE_DATABASE_VERSION)
                .modules(new MessageRealmDatabaseModule())
                .migration(new RealmMigration() {
                    @Override
                    public void migrate(DynamicRealm realm1, long oldVersion, long newVersion) {
                        RealmSchema schema = realm1.getSchema();

                        if (oldVersion == 1) {
                            schema.create(SyncInfo.class.getSimpleName())
                                    .addField(SyncInfo.FIELD_ACCOUNT, String.class, FieldAttribute.INDEXED)
                                    .addField(SyncInfo.FIELD_USER, String.class, FieldAttribute.INDEXED)
                                    .addField(SyncInfo.FIELD_FIRST_MAM_MESSAGE_MAM_ID, String.class)
                                    .addField(SyncInfo.FIELD_FIRST_MAM_MESSAGE_STANZA_ID, String.class)
                                    .addField(SyncInfo.FIELD_LAST_MESSAGE_MAM_ID, String.class)
                                    .addField(SyncInfo.FIELD_REMOTE_HISTORY_COMPLETELY_LOADED, boolean.class);

                            oldVersion++;
                        }

                        if (oldVersion == 2) {
                            schema.create(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.UNIQUE_ID, String.class, FieldAttribute.PRIMARY_KEY)
                                    .addField(MessageItem.Fields.ACCOUNT, String.class, FieldAttribute.INDEXED)
                                    .addField(MessageItem.Fields.USER, String.class, FieldAttribute.INDEXED)
                                    .addField(MessageItem.Fields.RESOURCE, String.class)
                                    .addField(MessageItem.Fields.ACTION, String.class)
                                    .addField(MessageItem.Fields.TEXT, String.class)
                                    .addField(MessageItem.Fields.TIMESTAMP, Long.class, FieldAttribute.INDEXED)
                                    .addField(MessageItem.Fields.DELAY_TIMESTAMP, Long.class)
                                    .addField(MessageItem.Fields.STANZA_ID, String.class)
                                    .addField(MessageItem.Fields.INCOMING, boolean.class)
                                    .addField(MessageItem.Fields.UNENCRYPTED, boolean.class)
                                    .addField(MessageItem.Fields.SENT, boolean.class)
                                    .addField(MessageItem.Fields.READ, boolean.class)
                                    .addField(MessageItem.Fields.DELIVERED, boolean.class)
                                    .addField(MessageItem.Fields.OFFLINE, boolean.class)
                                    .addField(MessageItem.Fields.ERROR, boolean.class)
                                    .addField(MessageItem.Fields.IS_RECEIVED_FROM_MAM, boolean.class)
                                    .addField(MessageItem.Fields.FILE_PATH, String.class)
                                    .addField(MessageItem.Fields.FILE_SIZE, Long.class);

                            oldVersion++;
                        }

                        if (oldVersion == 3) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addIndex(MessageItem.Fields.SENT);
                            oldVersion++;
                        }

                        if (oldVersion == 4) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.FORWARDED, boolean.class);
                            oldVersion++;
                        }

                        if (oldVersion == 5) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.ACKNOWLEDGED, boolean.class);
                            oldVersion++;
                        }

                        if (oldVersion == 6) {
                            schema.create("LogMessage")
                                    .addField("level", int.class)
                                    .addField("tag", Date.class)
                                    .addField("message", String.class)
                                    .addField("datetime", String.class);

                            oldVersion++;
                        }

                        if (oldVersion == 7) {
                            schema.remove("LogMessage");
                            oldVersion++;
                        }

                        if (oldVersion == 8) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.FILE_URL, String.class);
                            oldVersion++;
                        }

                        if (oldVersion == 9) {
                            schema.remove("BlockedContactsForAccount");
                            schema.remove("BlockedContact");
                            oldVersion++;
                        }

                        if (oldVersion == 10) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.IS_IN_PROGRESS, boolean.class);
                            oldVersion++;
                        }

                        if (oldVersion == 11) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.IS_IMAGE, boolean.class);
                            oldVersion++;
                        }

                        if (oldVersion == 12) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.IMAGE_WIDTH, Integer.class)
                                    .addField(MessageItem.Fields.IMAGE_HEIGHT, Integer.class);
                            oldVersion++;
                        }

                        if (oldVersion == 13) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .removeField(MessageItem.Fields.UNENCRYPTED)
                                    .addField(MessageItem.Fields.ENCRYPTED, boolean.class);
                            oldVersion++;
                        }

                        if (oldVersion == 14) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.ERROR_DESCR, String.class);
                            oldVersion++;
                        }

                        if (oldVersion == 15) {
                            schema.create(Attachment.class.getSimpleName())
                                    .addField("uniqueId", String.class,
                                            FieldAttribute.PRIMARY_KEY, FieldAttribute.REQUIRED)
                                    .addField("title", String.class)
                                    .addField("filePath", String.class)
                                    .addField("fileUrl", String.class)
                                    .addField("fileSize", Long.class)
                                    .addField("isImage", boolean.class)
                                    .addField("imageWidth", Integer.class)
                                    .addField("imageHeight", Integer.class)
                                    .addField("duration", Long.class)
                                    .addField("mimeType", String.class);

                            schema.get(MessageItem.class.getSimpleName())
                                    .addRealmListField(MessageItem.Fields.ATTACHMENTS,
                                            schema.get(Attachment.class.getSimpleName()));
                            oldVersion++;
                        }

                        if (oldVersion == 16) {
                            schema.create(ForwardId.class.getSimpleName())
                                    .addField("id", String.class,
                                            FieldAttribute.PRIMARY_KEY, FieldAttribute.REQUIRED)
                                    .addField("forwardMessageId", String.class);

                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.ORIGINAL_STANZA, String.class)
                                    .addField(MessageItem.Fields.ORIGINAL_FROM, String.class)
                                    .addField(MessageItem.Fields.PARENT_MESSAGE_ID, String.class)
                                    .addField(MessageItem.Fields.FROM_MUC, boolean.class)
                                    .addRealmListField(MessageItem.Fields.FORWARDED_IDS,
                                            schema.get(ForwardId.class.getSimpleName()));

                            oldVersion++;
                        }

                        if (oldVersion == 17) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.DISPLAYED, boolean.class);

                            oldVersion++;
                        }

                        if (oldVersion == 18) {
                            schema.get(MessageItem.class.getSimpleName())
                                .transform(new RealmObjectSchema.Function() {
                                    @Override
                                    public void apply(DynamicRealmObject obj) {
                                        obj.setBoolean(MessageItem.Fields.READ, true);
                                    }
                                });
                            oldVersion++;
                        }

                        if (oldVersion == 19) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.PREVIOUS_ID, String.class)
                                    .addField(MessageItem.Fields.ARCHIVED_ID, String.class)
                                    .transform(new RealmObjectSchema.Function() {
                                        @Override
                                        public void apply(DynamicRealmObject obj) {
                                            obj.setString(MessageItem.Fields.PREVIOUS_ID, "legacy");
                                        }
                                    });
                            oldVersion++;
                        }

                        if (oldVersion == 20) {
                            schema.create(ContactGroup.class.getSimpleName())
                                    .addField(ContactGroup.Fields.GROUP_NAME, String.class,
                                            FieldAttribute.PRIMARY_KEY, FieldAttribute.REQUIRED);

                            schema.create(ContactRealm.class.getSimpleName())
                                    .addField(ContactRealm.Fields.ID, String.class, FieldAttribute.PRIMARY_KEY, FieldAttribute.REQUIRED)
                                    .addField(ContactRealm.Fields.ACCOUNT, String.class)
                                    .addField(ContactRealm.Fields.USER, String.class)
                                    .addField(ContactRealm.Fields.NAME, String.class)
                                    .addField(ContactRealm.Fields.ACCOUNT_RESOURCE, String.class)
                                    .addRealmObjectField(ContactRealm.Fields.LAST_MESSAGE, schema.get(MessageItem.class.getSimpleName()))
                                    .addRealmListField(ContactRealm.Fields.GROUPS, schema.get(ContactGroup.class.getSimpleName()));

                            oldVersion++;
                        }

                        if (oldVersion == 21) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.MARKUP_TEXT, String.class);
                            oldVersion++;
                        }

                        if (oldVersion == 22) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.GROUPCHAT_USER_ID, String.class);
                            oldVersion++;
                        }

                        if (oldVersion == 23) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.PACKET_ID, String.class);
                            oldVersion++;
                        }

                        if (oldVersion == 24) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField(MessageItem.Fields.OMEMO_REQUIRED, boolean.class);
                            oldVersion++;
                        }

                        if (oldVersion == 25) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField("replyId", String.class)
                                    .addField("replyTo", String.class);
                            oldVersion++;
                        }
                        if (oldVersion == 26) {
                            schema.get(MessageItem.class.getSimpleName()).addField("reactions", String.class);
                            oldVersion++;
                        }
                        if (oldVersion == 27) {
                            schema.get(MessageItem.class.getSimpleName()).addField("edited", boolean.class);
                            oldVersion++;
                        }
                        if (oldVersion == 28) {
                            schema.get(MessageItem.class.getSimpleName()).addField("editedAt", long.class);
                            oldVersion++;
                        }
                        if (oldVersion == 29) {
                            schema.get(MessageItem.class.getSimpleName()).addField("retracted", boolean.class);
                            oldVersion++;
                        }
                        if (oldVersion == 30) {
                            schema.get(Attachment.class.getSimpleName())
                                    .addField(Attachment.Fields.PROTECTED_SOURCE, byte[].class);
                            oldVersion++;
                        }
                        if (oldVersion == 31) {
                            schema.get(MessageItem.class.getSimpleName()).addField("accountEncryptionPolicy", String.class);
                            oldVersion++;
                        }
                        if (oldVersion == 32) {
                            schema.get(MessageItem.class.getSimpleName())
                                    .addField("ephemeralSeconds", long.class)
                                    .addField("ephemeralDeadline", long.class);
                            oldVersion++;
                        }
                        if (oldVersion == 33) {
                            schema.get(MessageItem.class.getSimpleName()).addField("sticker", boolean.class);
                            oldVersion++;
                        }
                        if (oldVersion == 34) {
                            schema.get(MessageItem.class.getSimpleName()).addField("encryptionProtocol", String.class);
                        }

                    }
                })
                ;
    }

    void copyDataFromSqliteToRealm() {
        SQLiteDatabase sqlite = DatabaseManager.getInstance().getWritableDatabase();
        sqlite.beginTransaction();
        try (Cursor cursor = MessageTable.getInstance().getAllMessages()) {
            int expected = cursor.getCount();
            if (expected > 0) {
                try (Realm destination = getNewBackgroundRealm()) {
                    destination.executeTransaction(transaction -> {
                        while (cursor.moveToNext()) {
                            transaction.copyToRealmOrUpdate(convertLegacyMessage(cursor));
                        }
                    });
                }
                cursor.moveToPosition(-1);
                try (Realm verification = getNewBackgroundRealm()) {
                    while (cursor.moveToNext()) {
                        MessageItem source = convertLegacyMessage(cursor);
                        MessageItem saved = verification.where(MessageItem.class)
                                .equalTo(MessageItem.Fields.UNIQUE_ID, source.getUniqueId()).findFirst();
                        if (saved == null || !Objects.equals(source.getText(), saved.getText())
                                || !Objects.equals(source.getTimestamp(), saved.getTimestamp())
                                || !Objects.equals(source.getStanzaId(), saved.getStanzaId())
                                || !Objects.equals(source.getAccount(), saved.getAccount())
                                || !Objects.equals(source.getUser(), saved.getUser())) {
                            throw new StorageSecurityException("Message migration verification failed. SQLite messages were preserved.");
                        }
                    }
                }
                if (MessageTable.getInstance().removeAllMessages() != expected) {
                    throw new StorageSecurityException("Message migration source changed; removal was rolled back");
                }
            }
            sqlite.setTransactionSuccessful();
        } finally {
            sqlite.endTransaction();
        }
    }

    private static MessageItem convertLegacyMessage(Cursor cursor) {
        try {
            return MessageTable.createMessageItem(cursor);
        } catch (XmppStringprepException | UserJid.UserJidCreateException e) {
            // Do not skip bad rows then delete the source table, as the legacy client did.
            throw new StorageSecurityException("A legacy message cannot be converted. SQLite messages were preserved.");
        }
    }
}
