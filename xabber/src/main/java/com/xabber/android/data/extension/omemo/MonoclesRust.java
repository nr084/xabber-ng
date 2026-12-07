/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import androidx.annotation.Keep;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

@Keep
final class MonoclesRust {
    static {
        System.loadLibrary("xabber_monocles_jni");
    }

    record Step(byte[] next, byte[] data) {}

    static native byte[] kemPublic(byte[] seed) throws IOException;

    private MonoclesRust() {}

    static Step step(MonoclesPqReceive.Session session, byte[] privateKey, byte[] input, boolean decrypt)
            throws IOException {
        var address = session.address();
        return unpack(stepSession(session.ratchet(), privateKey, address.account().toString(),
                address.localDevice(), address.sender().toString(), address.senderDevice(), input, decrypt));
    }

    static Step unpack(byte[] packed) throws IOException {
        try {
            if (packed.length < Integer.BYTES) throw new IOException("Missing Monocles PQ result");
            var input = ByteBuffer.wrap(packed);
            int size = input.getInt();
            if (size <= 0 || size >= input.remaining()) throw new IOException("Invalid Monocles PQ result");
            byte[] next = new byte[size];
            input.get(next);
            byte[] data = new byte[input.remaining()];
            input.get(data);
            return new Step(next, data);
        } finally {
            Arrays.fill(packed, (byte) 0);
        }
    }

    static native byte[] startSession(byte[] privateKey, int registrationId, String localName,
            int localDevice, String remoteName, int remoteDevice, byte[] identity, int signedId,
            byte[] signedKey, byte[] signedSignature, int prekeyId, byte[] prekey, int kemId,
            byte[] kemKey, byte[] kemSignature, byte[] pqIdentity, byte[] pqSignature,
            byte[] bindingSignature, byte[] kemBinding, byte[] key) throws IOException;

    static native byte[] receiveFirst(byte[] record, byte[] privateKey, byte[] signedPrivate,
            byte[] kemSeed, String localName, int localDevice, String remoteName,
            int remoteDevice, byte[] verifiedIdentity, byte[] packet) throws IOException;

    static native byte[] stepSession(byte[] record, byte[] privateKey, String localName,
            int localDevice, String remoteName, int remoteDevice, byte[] input, boolean decrypt)
            throws IOException;
}
