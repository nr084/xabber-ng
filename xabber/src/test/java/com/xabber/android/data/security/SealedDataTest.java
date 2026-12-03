/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

import org.junit.Test;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import static org.junit.Assert.*;

public class SealedDataTest {
    private static final byte[] KEY = new byte[32]; // deterministic fixture, never a production key
    private static final byte[] NONCE = new byte[12];
    private static final byte[] AAD = "realm-key:test.realm".getBytes(StandardCharsets.UTF_8);

    private static byte[] encrypt(byte[] plaintext) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY, "AES"), new GCMParameterSpec(128, NONCE));
        cipher.updateAAD(AAD);
        return new SealedData(NONCE, cipher.doFinal(plaintext)).encode();
    }
    private static byte[] decrypt(byte[] encoded, byte[] aad) throws Exception {
        SealedData decoded = SealedData.decode(encoded);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(KEY, "AES"), new GCMParameterSpec(128, decoded.nonce()));
        cipher.updateAAD(aad);
        return cipher.doFinal(decoded.ciphertext());
    }

    @Test public void actualGcmCiphertextRoundTripsThroughVersionedEnvelope() throws Exception {
        byte[] keyRecord = new byte[65];
        for (int i = 0; i < keyRecord.length; i++) keyRecord[i] = (byte) i;
        assertArrayEquals(keyRecord, decrypt(encrypt(keyRecord), AAD));
    }
    @Test public void ciphertextTamperingFailsAuthentication() throws Exception {
        byte[] encoded = encrypt(new byte[64]);
        encoded[encoded.length - 1] ^= 1;
        assertThrows(AEADBadTagException.class, () -> decrypt(encoded, AAD));
    }
    @Test public void nonceTamperingFailsAuthentication() throws Exception {
        byte[] encoded = encrypt(new byte[64]);
        encoded[9] ^= 1;
        assertThrows(AEADBadTagException.class, () -> decrypt(encoded, AAD));
    }
    @Test public void wrappedKeyCannotBeMovedToAnotherDatabaseContext() throws Exception {
        byte[] encoded = encrypt(new byte[64]);
        assertThrows(AEADBadTagException.class, () -> decrypt(encoded,
                "realm-key:other.realm".getBytes(StandardCharsets.UTF_8)));
    }
    @Test public void rejectsTruncatedAndTrailingInput() throws Exception {
        byte[] encoded = encrypt(new byte[64]);
        assertThrows(IllegalArgumentException.class, () -> SealedData.decode(Arrays.copyOf(encoded, encoded.length - 1)));
        assertThrows(IllegalArgumentException.class, () -> SealedData.decode(Arrays.copyOf(encoded, encoded.length + 1)));
    }
    @Test public void rejectsUnknownVersion() throws Exception {
        byte[] encoded = encrypt(new byte[64]);
        encoded[3] = '2';
        assertThrows(IllegalArgumentException.class, () -> SealedData.decode(encoded));
    }
    @Test public void rejectsOversizedAndOverflowingLengthsBeforeAllocation() throws Exception {
        byte[] encoded = encrypt(new byte[64]);
        ByteBuffer.wrap(encoded).putInt(5, Integer.MAX_VALUE);
        assertThrows(IllegalArgumentException.class, () -> SealedData.decode(encoded));
        ByteBuffer.wrap(encoded).putInt(5, -1);
        assertThrows(IllegalArgumentException.class, () -> SealedData.decode(encoded));
    }
    @Test public void rejectsUnexpectedNonceAndShortTag() {
        assertThrows(IllegalArgumentException.class, () -> new SealedData(new byte[8], new byte[16]));
        assertThrows(IllegalArgumentException.class, () -> new SealedData(NONCE, new byte[15]));
    }
    @Test public void doesNotExposeMutableRecordBackingArrays() {
        byte[] nonce = new byte[12];
        byte[] ciphertext = new byte[16];
        SealedData data = new SealedData(nonce, ciphertext);
        nonce[0] = 9;
        ciphertext[0] = 9;
        data.nonce()[0] = 8;
        data.ciphertext()[0] = 8;
        assertEquals(0, data.nonce()[0]);
        assertEquals(0, data.ciphertext()[0]);
    }
}
