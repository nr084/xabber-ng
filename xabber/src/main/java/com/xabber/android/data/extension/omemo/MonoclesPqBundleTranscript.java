/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import org.bouncycastle.crypto.digests.SHA3Digest;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithContext;
import org.bouncycastle.crypto.signers.MLDSASigner;
import org.whispersystems.curve25519.Curve25519;

final class MonoclesPqBundleTranscript {
    private MonoclesPqBundleTranscript() {}

    record KemKey(int id, byte[] publicKey) {}

    static byte[] encode(byte[] identity, byte[] pqIdentity, int signedPreKeyId,
            byte[] signedPreKey, byte[] kemBinding) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            output.write(ascii("monocles:omemo2:pq-bundle:v4"));
            field(output, ascii("ML-DSA-87"));
            field(output, identity);
            field(output, pqIdentity);
            output.writeInt(signedPreKeyId);
            field(output, signedPreKey);
            field(output, kemBinding);
        }
        return bytes.toByteArray();
    }

    record ExchangeKey(String recipient, int device, byte[] ciphertext) {}
    private record ExchangeDigest(byte[] recipient, int device, byte[] digest) {}

    static byte[] exchange(String sender, int senderDevice, byte[] identity, byte[] pqIdentity,
            List<ExchangeKey> keys) throws IOException {
        var entries = new ArrayList<ExchangeDigest>(keys.size());
        for (ExchangeKey key : keys) {
            entries.add(new ExchangeDigest(bareLowercase(key.recipient()), key.device(), sha3(key.ciphertext())));
        }
        entries.sort((a, b) -> {
            int order = Arrays.compareUnsigned(a.recipient(), b.recipient());
            if (order == 0) order = Integer.compareUnsigned(a.device(), b.device());
            return order != 0 ? order : Arrays.compareUnsigned(a.digest(), b.digest());
        });
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            output.write(ascii("monocles:omemo2:kex-auth:v1"));
            field(output, ascii("ML-DSA-87"));
            field(output, bareLowercase(sender));
            output.writeInt(senderDevice);
            field(output, identity);
            field(output, pqIdentity);
            output.writeInt(entries.size());
            for (ExchangeDigest entry : entries) {
                field(output, entry.recipient());
                output.writeInt(entry.device());
                field(output, entry.digest());
            }
        }
        return bytes.toByteArray();
    }

    private static byte[] bareLowercase(String jid) {
        int slash = jid.indexOf('/');
        String bare = slash < 0 ? jid : jid.substring(0, slash);
        return bare.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
    }

    static byte[] kemBinding(KemKey signedKey, List<KemKey> oneTimeKeys) throws IOException {
        var manifest = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(manifest)) {
            for (KemKey key : oneTimeKeys) writeKemKey(output, key);
        }
        byte[] manifestHash = oneTimeKeys.isEmpty() ? new byte[64] : sha3(manifest.toByteArray());
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            output.write(ascii("monocles:omemo2:kem-binding:v2"));
            field(output, ascii("ML-KEM-1024"));
            writeKemKey(output, signedKey);
            field(output, manifestHash);
        }
        return sha3(bytes.toByteArray());
    }

    static byte[] hybridFingerprint(byte[] classical, byte[] pq) {
        return sha3(java.nio.ByteBuffer.allocate(ascii("monocles:omemo2:ik:v2").length + 9
                        + classical.length + pq.length)
                .put(ascii("monocles:omemo2:ik:v2")).putInt(classical.length + 1)
                .put((byte) 5).put(classical).putInt(pq.length).put(pq).array());
    }

    static byte[] signPq(byte[] transcript,
            org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters privateKey) throws IOException {
        var signer = new MLDSASigner();
        signer.init(true, new ParametersWithContext(privateKey, ascii("monocles:omemo2:pqid:v1")));
        signer.update(transcript, 0, transcript.length);
        try {
            return signer.generateSignature();
        } catch (org.bouncycastle.crypto.CryptoException failure) {
            throw new IOException("Cannot sign Monocles PQ transcript", failure);
        }
    }

    static boolean verifyPqSignature(byte[] transcript, byte[] publicKey, byte[] signature) {
        if (publicKey.length != 2592 || signature.length != 4627) return false;
        var verifier = new MLDSASigner();
        var key = new MLDSAPublicKeyParameters(MLDSAParameters.ml_dsa_87, publicKey);
        verifier.init(false, new ParametersWithContext(key, ascii("monocles:omemo2:pqid:v1")));
        verifier.update(transcript, 0, transcript.length);
        return verifier.verifySignature(signature);
    }

    static boolean verifyClassicalSignature(byte[] transcript, byte[] rawIdentity, byte[] signature) {
        if (rawIdentity.length != 32 || signature.length != 64) return false;
        return Curve25519.getInstance(Curve25519.JAVA)
                .verifySignature(rawIdentity, transcript, signature);
    }

    private static void writeKemKey(DataOutputStream output, KemKey key) throws IOException {
        output.writeInt(key.id());
        field(output, key.publicKey());
    }

    private static void field(DataOutputStream output, byte[] value) throws IOException {
        output.writeInt(value.length);
        output.write(value);
    }

    private static byte[] ascii(String value) {
        return value.getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] sha3(byte[] input) {
        var digest = new SHA3Digest(512);
        digest.update(input, 0, input.length);
        byte[] result = new byte[digest.getDigestSize()];
        digest.doFinal(result, 0);
        return result;
    }
}
