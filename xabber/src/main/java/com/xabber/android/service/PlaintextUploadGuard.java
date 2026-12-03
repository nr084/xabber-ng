/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** A transfer cannot resume in plaintext once encryption was required during that transfer. */
public final class PlaintextUploadGuard {
    private final BooleanSupplier encryptionRequired;
    private final AtomicBoolean blocked = new AtomicBoolean();

    public PlaintextUploadGuard(BooleanSupplier encryptionRequired) {
        this.encryptionRequired = encryptionRequired;
    }

    public void requireEncryption() { blocked.set(true); }
    public boolean isBlocked() { return blocked.get(); }

    public void check() throws EncryptionRequiredException {
        if (blocked.get() || encryptionRequired.getAsBoolean()) {
            blocked.set(true);
            throw new EncryptionRequiredException();
        }
    }

    /** Checks the current policy before every bounded write, including the first byte. */
    public void copy(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[16 * 1024];
        while (true) {
            check();
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Upload cancelled");
            int count = input.read(buffer);
            if (count < 0) return;
            check();
            output.write(buffer, 0, count);
        }
    }

    public static final class EncryptionRequiredException extends IOException {
        EncryptionRequiredException() {
            super("Encrypted attachments are not available. Plaintext upload was stopped.");
        }
    }
}
