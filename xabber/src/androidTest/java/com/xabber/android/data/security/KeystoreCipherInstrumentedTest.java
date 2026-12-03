/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.UUID;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class KeystoreCipherInstrumentedTest {
    @Test public void keyLifecycleIsRandomizedAuthenticatedAndFailsClosedAfterKeyLoss() throws Exception {
        // Never manipulate the application's real storage alias.
        String alias = "org.xabber.ng.instrumentation." + UUID.randomUUID();
        AndroidKeystoreBox box = new AndroidKeystoreBox(alias);
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        byte[] secret = "test-password-ЖАРВИС".getBytes(StandardCharsets.UTF_8);
        try {
            byte[] first = box.seal(secret, "test:account-one", true);
            byte[] second = box.seal(secret, "test:account-one", false);
            assertFalse(Arrays.equals(first, second));
            assertArrayEquals(secret, box.open(first, "test:account-one"));
            assertNull(store.getKey(alias, null).getEncoded());
            assertThrows(StorageSecurityException.class, () -> box.open(first, "test:account-two"));
            first[first.length - 1] ^= 1;
            assertThrows(StorageSecurityException.class, () -> box.open(first, "test:account-one"));
            store.deleteEntry(alias);
            assertThrows(StorageSecurityException.class, () -> box.open(second, "test:account-one"));
            assertThrows(StorageSecurityException.class, () -> box.seal(secret, "test:account-one", false));
            assertFalse(store.containsAlias(alias));
        } finally {
            Arrays.fill(secret, (byte) 0);
            if (store.containsAlias(alias)) store.deleteEntry(alias);
        }
    }
}
