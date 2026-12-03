/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

/**
 * App-wide AndroidKeyStore-backed AES-GCM. Only database bootstrap may create
 * the wrapping key; consumers fail closed when it is missing or invalidated.
 * Call off the main thread. The caller must erase returned sensitive bytes
 * once they are no longer needed; this API cannot protect a compromised process.
 */
public final class KeystoreCipher {
    private static final AndroidKeystoreBox BOX = new AndroidKeystoreBox("org.xabber.ng.local-storage.v1");
    private KeystoreCipher() { }

    public static byte[] seal(byte[] plaintext, String purpose) {
        return BOX.seal(plaintext, purpose, false);
    }

    static byte[] seal(byte[] plaintext, String purpose, boolean allowCreate) {
        return BOX.seal(plaintext, purpose, allowCreate);
    }

    public static byte[] open(byte[] encoded, String purpose) {
        return BOX.open(encoded, purpose);
    }
}
