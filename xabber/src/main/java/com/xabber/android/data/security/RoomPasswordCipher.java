/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.security;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/** Authenticates each saved MUC password against its account and room identity. */
public final class RoomPasswordCipher {
    private static final String PREFIX = "ng:v1:";
    private RoomPasswordCipher() { }

    public static String encrypt(String password, String account, String room) {
        if (password == null || password.isEmpty()) return "";
        byte[] plaintext = password.getBytes(StandardCharsets.UTF_8);
        try {
            if (plaintext.length > 65536) throw new StorageSecurityException("Room password exceeds storage limit");
            return PREFIX + Base64.getEncoder().encodeToString(KeystoreCipher.seal(plaintext, purpose(account, room)));
        } finally {
            Arrays.fill(plaintext, (byte) 0);
        }
    }

    public static String decrypt(String value, String account, String room) {
        if (value == null || value.isEmpty()) return "";
        if (!value.startsWith(PREFIX) || value.length() > 90000) {
            throw new StorageSecurityException("Unsupported protected room password format");
        }
        byte[] plaintext;
        try {
            plaintext = KeystoreCipher.open(Base64.getDecoder().decode(value.substring(PREFIX.length())),
                    purpose(account, room));
        } catch (IllegalArgumentException e) {
            throw new StorageSecurityException("Invalid protected room password format", e);
        }
        try { return new String(plaintext, StandardCharsets.UTF_8); }
        finally { Arrays.fill(plaintext, (byte) 0); }
    }

    static String purpose(String account, String room) {
        if (account == null || room == null) throw new IllegalArgumentException("Missing room identity");
        return "muc-password-v1|" + account.length() + ":" + account + room.length() + ":" + room;
    }
}
