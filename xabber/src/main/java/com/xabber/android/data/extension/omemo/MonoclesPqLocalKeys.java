/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.jxmpp.jid.EntityBareJid;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.whispersystems.curve25519.Curve25519;
import org.whispersystems.curve25519.Curve25519KeyPair;

final class MonoclesPqLocalKeys {
    private static final int VERSION = 1;
    private static final int RECORD_SIZE = 8 + 5 * 32 + 64;

    record EcIdentity(byte[] publicKey, byte[] privateKey) {
        EcIdentity(Curve25519KeyPair pair) {
            this(pair.getPublicKey(), pair.getPrivateKey());
        }
    }

    record Keys(int device, EcIdentity identity, EcIdentity signed, byte[] kemSeed, byte[] pqSeed) {
        MLDSAPrivateKeyParameters pqIdentity() {
            return new MLDSAPrivateKeyParameters(MLDSAParameters.ml_dsa_87, pqSeed);
        }

        StandardExtensionElement bundle() throws Exception {
            return MonoclesPqLocalBundle.create(identity, pqIdentity(),
                    new MonoclesPqLocalBundle.EcKey(1, signed.publicKey()), List.of(),
                    new MonoclesPqBundleTranscript.KemKey(1, MonoclesRust.kemPublic(kemSeed)), List.of());
        }
    }

    private MonoclesPqLocalKeys() {}

    static Keys loadOrCreate(EncryptedOmemoStore store, EntityBareJid account, SecureRandom random)
            throws IOException {
        String path = "monocles-pq/local/" + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(account.toString().getBytes(StandardCharsets.UTF_8));
        synchronized (store) {
            byte[] stored = store.read(path);
            if (stored != null) {
                try {
                    return decode(stored);
                } finally {
                    Arrays.fill(stored, (byte) 0);
                }
            }
            var curve = Curve25519.getInstance(Curve25519.JAVA);
            var keys = new Keys(random.nextInt(Integer.MAX_VALUE) + 1,
                    new EcIdentity(curve.generateKeyPair()), new EcIdentity(curve.generateKeyPair()),
                    secret(random, 64), secret(random, 32));
            byte[] encoded = encode(keys);
            try {
                store.write(path, encoded);
            } finally {
                Arrays.fill(encoded, (byte) 0);
            }
            return keys;
        }
    }

    static byte[] encode(Keys keys) {
        return ByteBuffer.allocate(RECORD_SIZE).putInt(VERSION).putInt(keys.device())
                .put(keys.identity().publicKey()).put(keys.identity().privateKey())
                .put(keys.signed().publicKey()).put(keys.signed().privateKey())
                .put(keys.kemSeed()).put(keys.pqSeed()).array();
    }

    static Keys decode(byte[] record) throws IOException {
        if (record.length != RECORD_SIZE) throw new IOException("Invalid Monocles PQ local key record length");
        var input = ByteBuffer.wrap(record);
        int version = input.getInt();
        int device = input.getInt();
        if (version != VERSION || device <= 0) throw new IOException("Invalid Monocles PQ local key record");
        var identity = new EcIdentity(read(input, 32), read(input, 32));
        var signed = new EcIdentity(read(input, 32), read(input, 32));
        return new Keys(device, identity, signed, read(input, 64), read(input, 32));
    }

    private static byte[] secret(SecureRandom random, int size) {
        byte[] value = new byte[size];
        random.nextBytes(value);
        return value;
    }

    private static byte[] read(ByteBuffer input, int size) {
        byte[] value = new byte[size];
        input.get(value);
        return value;
    }
}
