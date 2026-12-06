package com.xabber.android.data.extension.httpfileupload;

import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** AES-256-GCM cipher suite for XEP-0448. Ciphertext includes the authentication tag. */
final class EncryptedFileCipher {
    static final String NAMESPACE = "urn:xmpp:ciphers:aes-256-gcm-nopadding:0";

    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private EncryptedFileCipher() {}

    static Parameters newParameters() {
        byte[] key = new byte[KEY_BYTES];
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(key);
        RANDOM.nextBytes(iv);
        return new Parameters(key, iv);
    }

    static final class Parameters {
        private final byte[] key;
        private final byte[] iv;

        Parameters(byte[] key, byte[] iv) {
            if (key == null || key.length != KEY_BYTES || iv == null || iv.length != IV_BYTES) {
                throw new IllegalArgumentException("Invalid AES-256-GCM key or IV length");
            }
            this.key = key.clone();
            this.iv = iv.clone();
        }

        byte[] key() {
            return key.clone();
        }

        byte[] iv() {
            return iv.clone();
        }

        Cipher encryptor() throws GeneralSecurityException {
            return cipher(Cipher.ENCRYPT_MODE);
        }

        Cipher decryptor() throws GeneralSecurityException {
            return cipher(Cipher.DECRYPT_MODE);
        }

        private Cipher cipher(int operation) throws GeneralSecurityException {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(operation, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, iv));
            return cipher;
        }
    }
}
