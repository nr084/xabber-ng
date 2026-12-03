/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

import java.nio.ByteBuffer;

/** Strict, bounded wire format for an AES-GCM result; contains no cryptographic implementation. */
public final class SealedData {
    private static final int MAGIC = 0x584E4731; // XNG1: format version 1
    public static final int NONCE_BYTES = 12;
    public static final int TAG_BYTES = 16;
    public static final int MAX_CIPHERTEXT_BYTES = 1048576;
    private static final int HEADER_BYTES = 9;
    private final byte[] nonce;
    private final byte[] ciphertext;

    public SealedData(byte[] nonce, byte[] ciphertext) {
        if (nonce == null || nonce.length != NONCE_BYTES
                || ciphertext == null || ciphertext.length < TAG_BYTES
                || ciphertext.length > MAX_CIPHERTEXT_BYTES) {
            throw new IllegalArgumentException("Invalid sealed data dimensions");
        }
        this.nonce = nonce.clone();
        this.ciphertext = ciphertext.clone();
    }

    public byte[] nonce() { return nonce.clone(); }
    public byte[] ciphertext() { return ciphertext.clone(); }

    public byte[] encode() {
        return ByteBuffer.allocate(HEADER_BYTES + nonce.length + ciphertext.length)
                .putInt(MAGIC).put((byte) NONCE_BYTES).putInt(ciphertext.length)
                .put(nonce).put(ciphertext).array();
    }

    public static SealedData decode(byte[] encoded) {
        if (encoded == null || encoded.length < HEADER_BYTES + NONCE_BYTES + TAG_BYTES
                || encoded.length > HEADER_BYTES + NONCE_BYTES + MAX_CIPHERTEXT_BYTES) {
            throw new IllegalArgumentException("Invalid sealed data size");
        }
        ByteBuffer buffer = ByteBuffer.wrap(encoded);
        if (buffer.getInt() != MAGIC || (buffer.get() & 0xFF) != NONCE_BYTES) {
            throw new IllegalArgumentException("Unsupported sealed data format");
        }
        int size = buffer.getInt();
        if (size < TAG_BYTES || size > MAX_CIPHERTEXT_BYTES
                || buffer.remaining() != NONCE_BYTES + size) {
            throw new IllegalArgumentException("Invalid sealed data framing");
        }
        byte[] nonce = new byte[NONCE_BYTES];
        byte[] ciphertext = new byte[size];
        buffer.get(nonce).get(ciphertext);
        return new SealedData(nonce, ciphertext);
    }
}
