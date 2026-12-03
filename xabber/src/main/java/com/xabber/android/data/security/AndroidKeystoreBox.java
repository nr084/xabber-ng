/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.io.IOException;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** AES-GCM backed by an app-scoped, non-exportable AndroidKeyStore key. */
final class AndroidKeystoreBox {
    private final String alias;
    private static final String PROVIDER = "AndroidKeyStore";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    AndroidKeystoreBox(String alias) {
        if (alias == null || alias.isEmpty()) throw new IllegalArgumentException("Missing key alias");
        this.alias = alias;
    }

    private synchronized SecretKey key(boolean allowCreate)
            throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(PROVIDER);
        store.load(null);
        if (store.containsAlias(alias)) {
            java.security.Key existing = store.getKey(alias, null);
            if (!(existing instanceof SecretKey)) {
                throw new GeneralSecurityException("Storage key has an unexpected type");
            }
            return (SecretKey) existing;
        }
        if (!allowCreate) {
            throw new GeneralSecurityException("Storage key is unavailable; data was preserved");
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER);
        generator.init(new KeyGenParameterSpec.Builder(alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                // Background XMPP reconnection must work after the first device unlock.
                .setUserAuthenticationRequired(false)
                .build());
        return generator.generateKey();
    }

    byte[] seal(byte[] plaintext, String purpose, boolean allowCreate) {
        if (plaintext == null || plaintext.length > SealedData.MAX_CIPHERTEXT_BYTES - SealedData.TAG_BYTES) {
            throw new IllegalArgumentException("Local secret exceeds the storage limit");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            // No caller-supplied IV: AndroidKeyStore generates a fresh random nonce.
            cipher.init(Cipher.ENCRYPT_MODE, key(allowCreate));
            cipher.updateAAD(aad(purpose));
            return new SealedData(cipher.getIV(), cipher.doFinal(plaintext)).encode();
        } catch (GeneralSecurityException | IOException | IllegalArgumentException e) {
            throw new StorageSecurityException("Cannot encrypt local storage. No plaintext fallback is allowed.", e);
        }
    }

    byte[] open(byte[] encoded, String purpose) {
        try {
            SealedData data = SealedData.decode(encoded);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key(false),
                    new GCMParameterSpec(128, data.nonce()));
            cipher.updateAAD(aad(purpose));
            return cipher.doFinal(data.ciphertext());
        } catch (GeneralSecurityException | IOException | IllegalArgumentException e) {
            throw new StorageSecurityException("Local storage authentication failed. Original data was preserved.", e);
        }
    }

    private static byte[] aad(String purpose) {
        if (purpose == null || purpose.length() > 8192) {
            throw new IllegalArgumentException("Invalid storage context");
        }
        return ("xabber-ng|sealed-v1|" + purpose).getBytes(StandardCharsets.UTF_8);
    }
}
