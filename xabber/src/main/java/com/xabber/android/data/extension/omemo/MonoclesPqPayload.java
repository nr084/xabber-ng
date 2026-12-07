/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.macs.KMAC;
import org.bouncycastle.crypto.params.KeyParameter;
import org.jxmpp.jid.EntityBareJid;

final class MonoclesPqPayload {
    private static final byte[] PREFIX = ascii("OMEMO2");
    private static final byte[] PAYLOAD = ascii("monocles:omemo2:payload:v3");
    private static final byte[] COMMITMENT = ascii("monocles:omemo2:key-commitment:v3");

    record Encrypted(byte[] ciphertext, byte[] commitment) {}

    private MonoclesPqPayload() {}

    static byte[] binding(EntityBareJid sender, EntityBareJid recipient, int senderDevice) {
        if (senderDevice <= 0) throw new IllegalArgumentException("Invalid sender device ID");
        byte[] from = sender.toString().getBytes(StandardCharsets.UTF_8);
        byte[] to = recipient.toString().getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(PREFIX.length + from.length + to.length + 7)
                .put(PREFIX).put((byte) 0).put(from).put((byte) 0)
                .put(to).put((byte) 0).putInt(senderDevice).array();
    }

    // The session layer supplies a fresh, random message key for each send.
    static Encrypted encrypt(byte[] messageKey, byte[] binding, byte[] plaintext)
            throws GeneralSecurityException {
        return new Encrypted(cipher(Cipher.ENCRYPT_MODE, messageKey, binding).doFinal(plaintext),
                commitment(messageKey, binding));
    }

    static byte[] decrypt(byte[] messageKey, byte[] binding, Encrypted encrypted)
            throws GeneralSecurityException {
        if (!MessageDigest.isEqual(commitment(messageKey, binding), encrypted.commitment())) {
            throw new GeneralSecurityException("Invalid Monocles PQ key commitment");
        }
        return cipher(Cipher.DECRYPT_MODE, messageKey, binding).doFinal(encrypted.ciphertext());
    }

    static byte[] commitment(byte[] messageKey, byte[] binding) {
        return derive(messageKey, binding, COMMITMENT, 64);
    }

    static byte[] payloadKeys(byte[] messageKey, byte[] binding) {
        return derive(messageKey, binding, PAYLOAD, 44);
    }

    private static Cipher cipher(int mode, byte[] messageKey, byte[] binding)
            throws GeneralSecurityException {
        byte[] material = payloadKeys(messageKey, binding);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(material, 0, 32, "AES"),
                    new GCMParameterSpec(128, material, 32, 12));
            cipher.updateAAD(binding);
            return cipher;
        } finally {
            Arrays.fill(material, (byte) 0);
        }
    }

    private static byte[] derive(byte[] key, byte[] binding, byte[] customization, int size) {
        if (key.length != 32) throw new IllegalArgumentException("Invalid Monocles PQ message key");
        var mac = new KMAC(256, customization);
        mac.init(new KeyParameter(key));
        mac.update(binding, 0, binding.length);
        byte[] result = new byte[size];
        mac.doFinal(result, 0, size);
        return result;
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
