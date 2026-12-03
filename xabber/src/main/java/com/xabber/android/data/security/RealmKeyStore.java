/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

import android.content.Context;
import android.util.AtomicFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Arrays;

/** Only an authenticated, Keystore-wrapped 64-byte Realm key is persisted. */
final class RealmKeyStore {
    private static final int KEY_BYTES = 64;
    private final AtomicFile file;
    private final String purpose;

    static final class Record implements AutoCloseable {
        final byte[] key;
        final boolean ready;
        Record(byte[] key, boolean ready) {
            if (key.length != KEY_BYTES) throw new IllegalArgumentException("Invalid Realm key length");
            this.key = key;
            this.ready = ready;
        }
        @Override public void close() { Arrays.fill(key, (byte) 0); }
    }

    RealmKeyStore(Context context, String databaseName) {
        if (!databaseName.matches("[A-Za-z0-9_-]+\\.realm")) {
            throw new IllegalArgumentException("Invalid Realm database name");
        }
        File directory = new File(context.getNoBackupFilesDir(), "ng-storage");
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new StorageSecurityException("Cannot create private key storage");
        }
        this.file = new AtomicFile(new File(directory, databaseName + ".key"));
        this.purpose = "realm-key:" + databaseName;
    }

    boolean hasRecord() {
        return file.getBaseFile().exists()
                || new File(file.getBaseFile().getPath() + ".bak").exists();
    }

    Record loadOrCreate() {
        if (hasRecord()) {
            try (FileInputStream input = file.openRead()) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[128];
                int size;
                while ((size = input.read(buffer)) != -1) {
                    if (output.size() + size > 256) {
                        throw new StorageSecurityException("Invalid wrapped database key size");
                    }
                    output.write(buffer, 0, size);
                }
                byte[] plaintext = KeystoreCipher.open(output.toByteArray(), purpose);
                try {
                    if (plaintext.length != KEY_BYTES + 1 || (plaintext[0] != 0 && plaintext[0] != 1)) {
                        throw new StorageSecurityException("Invalid wrapped database key record");
                    }
                    return new Record(Arrays.copyOfRange(plaintext, 1, plaintext.length), plaintext[0] == 1);
                } finally {
                    Arrays.fill(plaintext, (byte) 0);
                }
            } catch (IOException e) {
                throw new StorageSecurityException("Cannot read the database key. Original data was preserved.", e);
            }
        }
        byte[] key = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(key);
        try {
            File[] entries = file.getBaseFile().getParentFile().listFiles();
            if (entries == null) throw new StorageSecurityException("Cannot inspect private key storage");
            boolean allowCreate = true;
            for (File entry : entries) {
                if (entry.getName().endsWith(".key") || entry.getName().endsWith(".key.bak")
                        || entry.getName().endsWith(".key.new")) {
                    allowCreate = false;
                    break;
                }
            }
            // Another wrapped record requires the existing shared Keystore key; never replace it.
            save(key, false, allowCreate);
            return new Record(key, false);
        } catch (RuntimeException e) {
            Arrays.fill(key, (byte) 0);
            throw e;
        }
    }

    void markReady(byte[] key) { save(key, true, false); }

    private void save(byte[] key, boolean ready, boolean allowCreate) {
        byte[] plaintext = new byte[KEY_BYTES + 1];
        plaintext[0] = (byte) (ready ? 1 : 0);
        System.arraycopy(key, 0, plaintext, 1, KEY_BYTES);
        byte[] encoded;
        try {
            encoded = KeystoreCipher.seal(plaintext, purpose, allowCreate);
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            output.write(encoded);
            output.getFD().sync();
            file.finishWrite(output);
            DurableFiles.syncDirectory(file.getBaseFile().getParentFile());
            // AtomicFile.finishWrite logs some failures instead of throwing. Confirm its commit
            // before a database is ever encrypted with this key.
            try (FileInputStream persisted = file.openRead()) {
                byte[] observed = new byte[encoded.length + 1];
                int total = 0;
                int read;
                while (total < observed.length && (read = persisted.read(observed, total, observed.length - total)) > 0) {
                    total += read;
                }
                if (total != encoded.length || !Arrays.equals(encoded, Arrays.copyOf(observed, total))) {
                    throw new StorageSecurityException("Encrypted key persistence verification failed");
                }
            }
        } catch (IOException e) {
            if (output != null) file.failWrite(output);
            throw new StorageSecurityException("Cannot persist the encrypted database key. Data was preserved.", e);
        }
    }
}
