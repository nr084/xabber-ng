/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

import android.content.Context;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

import io.realm.DynamicRealm;
import io.realm.Realm;
import io.realm.RealmConfiguration;
import io.realm.RealmObjectSchema;

/**
 * Opens encrypted local Realms and atomically upgrades a local plaintext Realm.
 * Call once, off the UI thread, before handing out any Realm instances.
 */
public final class EncryptedRealm {
    public interface ConfigurationFactory { RealmConfiguration.Builder create(String name); }
    private EncryptedRealm() { }

    public static synchronized RealmConfiguration prepare(Context context, String name,
                                                           ConfigurationFactory factory) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new StorageSecurityException("Encrypted storage must be initialized on a background thread");
        }
        if (context.isDeviceProtectedStorage()) {
            throw new StorageSecurityException("Encrypted storage requires the first device unlock");
        }
        if (!name.matches("[A-Za-z0-9_-]+\\.realm")) {
            throw new IllegalArgumentException("Invalid database name");
        }
        File lockDirectory = new File(context.getNoBackupFilesDir(), "ng-storage");
        if (!lockDirectory.isDirectory() && !lockDirectory.mkdirs()) {
            throw new StorageSecurityException("Cannot initialize private storage");
        }
        try (RandomAccessFile lockFile = new RandomAccessFile(new File(lockDirectory, name + ".bootstrap.lock"), "rw");
             FileChannel channel = lockFile.getChannel(); FileLock ignored = channel.lock()) {
            return prepareLocked(context, name, factory);
        } catch (IOException e) {
            throw new StorageSecurityException("Cannot lock encrypted storage. Original data was preserved.", e);
        }
    }

    private static RealmConfiguration prepareLocked(Context context, String name, ConfigurationFactory factory) {
        RealmKeyStore keyStore = new RealmKeyStore(context, name);
        File originalFile = new File(context.getFilesDir(), name);
        if (Files.isSymbolicLink(originalFile.toPath())) {
            throw new StorageSecurityException("Unexpected database file type; no files were changed");
        }
        if (!keyStore.hasRecord() && originalFile.exists()) {
            // Missing wrapped key + an encrypted/corrupt database is a recovery error, not
            // permission to generate replacement keys. Only a proven plaintext source can migrate.
            try {
                openAndClose(factory.create(name).directory(context.getFilesDir()).build());
            } catch (RuntimeException e) {
                throw new StorageSecurityException("Database key metadata is missing. Existing data was preserved; no replacement key was created.", e);
            }
        }
        try (RealmKeyStore.Record record = keyStore.loadOrCreate()) {
            RealmConfiguration encrypted = factory.create(name).directory(context.getFilesDir())
                    .encryptionKey(record.key).build();
            File target = new File(encrypted.getPath());
            File staging = new File(target.getParentFile(), name + ".encrypting");
            if (Files.isSymbolicLink(target.toPath()) || Files.isSymbolicLink(staging.toPath())) {
                throw new StorageSecurityException("Unexpected database file type; no files were changed");
            }
            if (!target.exists()) {
                if (record.ready) {
                    throw new StorageSecurityException("The encrypted database is missing. A replacement was not created.");
                }
                if (staging.exists()) {
                    throw new StorageSecurityException("An interrupted database migration needs recovery. Staging data was preserved.");
                }
                openAndClose(encrypted);
                DurableFiles.syncDirectory(target.getParentFile());
                keyStore.markReady(record.key);
                return encrypted;
            }

            if (record.ready) {
                // An authenticated READY record forbids any plaintext fallback or key regeneration.
                try { openAndClose(encrypted); }
                catch (RuntimeException e) {
                    throw new StorageSecurityException("Cannot unlock the encrypted database. No reset or plaintext fallback was attempted.", e);
                }
                return encrypted;
            }

            // Recover a crash after the atomic rename but before the READY record was committed.
            boolean alreadyEncrypted;
            try {
                openAndClose(encrypted);
                alreadyEncrypted = true;
            } catch (RuntimeException expectedWhileUpgradingPlaintext) {
                alreadyEncrypted = false;
            }
            if (!alreadyEncrypted) {
                RealmConfiguration plaintext = factory.create(name).directory(context.getFilesDir()).build();
                RealmConfiguration stagingConfiguration = factory.create(staging.getName())
                        .directory(context.getFilesDir()).encryptionKey(record.key).build();
                try {
                    // A valid plaintext Realm is mandatory. Encrypted/corrupt unknown files are never erased.
                    try (Realm original = Realm.getInstance(plaintext)) {
                        if (!staging.exists()) original.writeEncryptedCopyTo(staging, record.key);
                    }
                    openAndClose(stagingConfiguration);
                    if (!counts(plaintext).equals(counts(stagingConfiguration))) {
                        throw new StorageSecurityException("Encrypted migration verification failed. Both files were preserved.");
                    }
                    try (RandomAccessFile output = new RandomAccessFile(staging, "rw")) {
                        output.getFD().sync();
                    }
                    // The source is closed and the replacement has been reopened and verified.
                    // ATOMIC_MOVE is required: there is no non-atomic/delete-and-rename fallback.
                    Files.move(staging.toPath(), target.toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    DurableFiles.syncDirectory(target.getParentFile());
                    openAndClose(encrypted);
                } catch (IOException | RuntimeException e) {
                    throw new StorageSecurityException("Cannot complete encrypted database migration. Existing data was preserved for recovery.", e);
                }
            }
            keyStore.markReady(record.key);
            return encrypted;
        }
    }

    private static void openAndClose(RealmConfiguration configuration) {
        try (Realm ignored = Realm.getInstance(configuration)) { }
    }

    private static Map<String, Long> counts(RealmConfiguration configuration) {
        Map<String, Long> counts = new HashMap<>();
        try (DynamicRealm realm = DynamicRealm.getInstance(configuration)) {
            for (RealmObjectSchema schema : realm.getSchema().getAll()) {
                counts.put(schema.getClassName(), realm.where(schema.getClassName()).count());
            }
        }
        return counts;
    }
}
