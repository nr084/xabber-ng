/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

public class PlaintextUploadGuardTest {
    @Test public void requiredMessageNeverWritesEvenWhenCurrentChatPolicyIsOff() throws Exception {
        PlaintextUploadGuard guard = new PlaintextUploadGuard(() -> false);
        guard.requireEncryption(); // Persisted MessageItem.omemoRequired, loaded before the slot request.
        ByteArrayOutputStream sent = new ByteArrayOutputStream();
        try { guard.copy(new ByteArrayInputStream(new byte[64]), sent); fail("Plaintext was accepted"); }
        catch (PlaintextUploadGuard.EncryptionRequiredException expected) { }
        assertEquals(0, sent.size());
    }

    @Test public void enablingEncryptionBetweenChunksStopsTheRestOfTheBody() throws Exception {
        AtomicBoolean required = new AtomicBoolean(false);
        PlaintextUploadGuard guard = new PlaintextUploadGuard(required::get);
        ByteArrayOutputStream sent = new ByteArrayOutputStream();
        OutputStream firstChunkThenEncrypt = new OutputStream() {
            @Override public void write(int value) throws IOException { throw new IOException("Expected bounded block writes"); }
            @Override public void write(byte[] data, int offset, int count) {
                sent.write(data, offset, count);
                required.set(true);
            }
        };
        try { guard.copy(new ByteArrayInputStream(new byte[64 * 1024]), firstChunkThenEncrypt); fail("Upload continued"); }
        catch (PlaintextUploadGuard.EncryptionRequiredException expected) { }
        assertEquals(16 * 1024, sent.size());
        assertTrue(guard.isBlocked());
    }

    @Test public void quickPolicyToggleCannotResumeAnAlreadyCancelledTransfer() throws Exception {
        AtomicBoolean required = new AtomicBoolean(false);
        PlaintextUploadGuard guard = new PlaintextUploadGuard(required::get);
        guard.check();
        required.set(true);
        guard.requireEncryption(); // Immediate cancellation callback also latches the decision.
        required.set(false);
        try { guard.check(); fail("A blocked transfer resumed"); }
        catch (PlaintextUploadGuard.EncryptionRequiredException expected) { }
    }

    @Test public void explicitlyUnencryptedTransferCopiesEveryByte() throws Exception {
        byte[] original = new byte[40_017];
        for (int i = 0; i < original.length; i++) original[i] = (byte) i;
        ByteArrayOutputStream sent = new ByteArrayOutputStream();
        new PlaintextUploadGuard(() -> false).copy(new ByteArrayInputStream(original), sent);
        assertArrayEquals(original, sent.toByteArray());
    }
}
