/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.database;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.data.database.realm.AccountRealm;
import com.xabber.android.data.security.EncryptedRealm;
import com.xabber.android.data.security.StorageSecurityException;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import io.realm.Realm;
import io.realm.RealmConfiguration;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class EncryptedRealmInstrumentedTest {
    @Test public void plaintextMigrationKeepsCredentialsAndReopensOnlyWithWrappedKey() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Realm.init(context);
        String name = "ng_test_" + UUID.randomUUID().toString().replace("-", "") + ".realm";
        String password = "secret-" + UUID.randomUUID();
        EncryptedRealm.ConfigurationFactory factory = value -> new RealmConfiguration.Builder()
                .name(value).schemaVersion(29).modules(new RealmManager.RealmDatabaseModule());
        RealmConfiguration plain = factory.create(name).build();
        RealmConfiguration encrypted = null;
        try {
            try (Realm realm = Realm.getInstance(plain)) {
                realm.executeTransaction(transaction -> {
                    AccountRealm account = new AccountRealm("test-account");
                    account.setPassword(password);
                    transaction.copyToRealm(account);
                });
            }
            encrypted = EncryptedRealm.prepare(context, name, factory);
            assertNotNull(encrypted.getEncryptionKey());
            assertEquals(64, encrypted.getEncryptionKey().length);
            try (Realm realm = Realm.getInstance(encrypted)) {
                assertEquals(password, realm.where(AccountRealm.class)
                        .equalTo(AccountRealm.Fields.ID, "test-account").findFirst().getPassword());
            }
            assertThrows(RuntimeException.class, () -> {
                try (Realm ignored = Realm.getInstance(plain)) { }
            });
            RealmConfiguration reopened = EncryptedRealm.prepare(context, name, factory);
            assertArrayEquals(encrypted.getEncryptionKey(), reopened.getEncryptionKey());
            File keyFile = new File(context.getNoBackupFilesDir(), "ng-storage/" + name + ".key");
            byte[] databaseBytes = Files.readAllBytes(new File(encrypted.getPath()).toPath());
            assertFalse(new String(databaseBytes, StandardCharsets.ISO_8859_1).contains(password));
            byte[] keyBytes = Files.readAllBytes(keyFile.toPath());
            assertTrue(keyBytes.length > 64);
            // Corrupt only this throwaway key file; no application database or alias is touched.
            keyBytes[keyBytes.length - 1] ^= 1;
            Files.write(keyFile.toPath(), keyBytes);
            byte[] before = Files.readAllBytes(new File(encrypted.getPath()).toPath());
            assertThrows(StorageSecurityException.class, () -> EncryptedRealm.prepare(context, name, factory));
            assertArrayEquals(before, Files.readAllBytes(new File(encrypted.getPath()).toPath()));
            Files.delete(keyFile.toPath());
            assertThrows(StorageSecurityException.class, () -> EncryptedRealm.prepare(context, name, factory));
            assertFalse(keyFile.exists());
            assertArrayEquals(before, Files.readAllBytes(new File(encrypted.getPath()).toPath()));
        } finally {
            if (encrypted != null) Realm.deleteRealm(encrypted);
            else Realm.deleteRealm(plain);
            File directory = new File(context.getNoBackupFilesDir(), "ng-storage");
            for (String suffix : new String[]{".key", ".key.bak", ".key.new", ".bootstrap.lock"}) {
                Files.deleteIfExists(new File(directory, name + suffix).toPath());
            }
        }
    }
}
