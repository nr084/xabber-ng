/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.HexFormat;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class MonoclesPqPayloadTest {
    @Test
    public void reproducesMonoclesCommitmentAndPayloadKeyVectors() throws Exception {
        byte[] key = messageKey();
        byte[] context = binding(42);
        assertEquals("e04e685382db88563a43d2a5d55218bf917b5b57989b377636d88cf7f479bfc5"
                        + "31b5a1a87a4eeef2909d8510a27f0b83e9f183361686ad5a3b00194794bde224",
                HexFormat.of().formatHex(MonoclesPqPayload.commitment(key, context)));
        assertEquals("91d133b399016d8ed75e9e585ecdcd7ffb1c95b9b364e188784ccbab610d97e7"
                        + "058b5c01dd3d1eac0e564269",
                HexFormat.of().formatHex(MonoclesPqPayload.payloadKeys(key, context)));
    }

    @Test
    public void authenticatesCiphertextAndMessageContext() throws Exception {
        byte[] key = messageKey();
        byte[] context = binding(42);
        byte[] plaintext = {1, 2, 3};
        var encrypted = MonoclesPqPayload.encrypt(key, context, plaintext);
        assertArrayEquals(plaintext, MonoclesPqPayload.decrypt(key, context, encrypted));
        assertThrows(GeneralSecurityException.class, () -> MonoclesPqPayload.decrypt(key, binding(43), encrypted));
        encrypted.ciphertext()[0] ^= 1;
        assertThrows(GeneralSecurityException.class, () -> MonoclesPqPayload.decrypt(key, context, encrypted));
    }

    private static byte[] binding(int device) throws Exception {
        return MonoclesPqPayload.binding(JidCreate.entityBareFrom("alice@example.com"),
                JidCreate.entityBareFrom("bob@example.com"), device);
    }

    private static byte[] messageKey() {
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) 7);
        return key;
    }
}
