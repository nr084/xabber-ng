/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import org.bouncycastle.crypto.generators.MLDSAKeyPairGenerator;
import org.bouncycastle.crypto.params.MLDSAKeyGenerationParameters;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithContext;
import org.bouncycastle.crypto.signers.MLDSASigner;
import org.junit.Test;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jxmpp.jid.impl.JidCreate;
import org.whispersystems.curve25519.Curve25519;

import static org.junit.Assert.assertArrayEquals;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class MonoclesPqBundleTranscriptTest {
    @Test
    public void matchesPublishedRevisionFourTranscriptVector() throws Exception {
        byte[] identity = repeated(33, 0x11);
        byte[] preKey = repeated(33, 0x33);
        identity[0] = preKey[0] = 0x05;
        byte[] encoded = MonoclesPqBundleTranscript.encode(
                identity, repeated(2592, 0x22), 7, preKey, repeated(64, 0x44));
        assertEquals("51006cbeb032541274a0222b2b2e6ef68250803ccd9f8921ffcd8a93b4be7028"
                        + "dec4c46f0dfb1d50a3add5593871157dd0c1ce958d5aa35f320ffbdafcfd621a",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA3-512").digest(encoded)));
    }

    @Test
    public void matchesPublishedKemBindingVector() throws Exception {
        byte[] binding = MonoclesPqBundleTranscript.kemBinding(
                new MonoclesPqBundleTranscript.KemKey(1, repeated(4, 0xaa)),
                List.of(new MonoclesPqBundleTranscript.KemKey(2, repeated(3, 0xbb)),
                        new MonoclesPqBundleTranscript.KemKey(3, repeated(5, 0xcc))));
        assertEquals("7f93e76279a9e5c4dffe34e20c809fb2d1ef8dafaebf26742725aa4a1eba4d0f"
                        + "fac892689509fa655a04fb8a6d6c0beff91f757ab714b6cb8c8cd3303c8c98f2",
                HexFormat.of().formatHex(binding));
    }

    @Test
    public void verifiesMlDsa87WithTheMonoclesContext() throws Exception {
        var generator = new MLDSAKeyPairGenerator();
        generator.init(new MLDSAKeyGenerationParameters(new SecureRandom(), MLDSAParameters.ml_dsa_87));
        var pair = generator.generateKeyPair();
        byte[] publicKey = ((MLDSAPublicKeyParameters) pair.getPublic()).getEncoded();
        byte[] transcript = {1, 2, 3};
        var signer = new MLDSASigner();
        byte[] context = "monocles:omemo2:pqid:v1".getBytes(StandardCharsets.US_ASCII);
        signer.init(true, new ParametersWithContext(pair.getPrivate(), context));
        signer.update(transcript, 0, transcript.length);
        byte[] signature = signer.generateSignature();
        assertTrue(MonoclesPqBundleTranscript.verifyPqSignature(transcript, publicKey, signature));
        assertFalse(MonoclesPqBundleTranscript.verifyPqSignature(new byte[]{1, 2, 4}, publicKey, signature));
        signer.init(true, pair.getPrivate());
        signer.update(transcript, 0, transcript.length);
        assertFalse(MonoclesPqBundleTranscript.verifyPqSignature(transcript, publicKey, signer.generateSignature()));
    }

    @Test
    public void verifiesClassicalSignatureAndRejectsTampering() {
        var curve = Curve25519.getInstance(Curve25519.JAVA);
        var pair = curve.generateKeyPair();
        byte[] transcript = {3, 2, 1};
        byte[] signature = curve.calculateSignature(pair.getPrivateKey(), transcript);
        assertTrue(MonoclesPqBundleTranscript.verifyClassicalSignature(
                transcript, pair.getPublicKey(), signature));
        assertFalse(MonoclesPqBundleTranscript.verifyClassicalSignature(
                new byte[]{3, 2, 2}, pair.getPublicKey(), signature));
        signature[0] ^= 1;
        assertFalse(MonoclesPqBundleTranscript.verifyClassicalSignature(
                transcript, pair.getPublicKey(), signature));
    }

    @Test
    public void verifiesBothIdentitySignaturesAndRejectsReplacingKemKey() throws Exception {
        var curve = Curve25519.getInstance(Curve25519.JAVA);
        var classical = curve.generateKeyPair();
        var signed = curve.generateKeyPair().getPublicKey();
        var generator = new MLDSAKeyPairGenerator();
        generator.init(new MLDSAKeyGenerationParameters(new SecureRandom(), MLDSAParameters.ml_dsa_87));
        var pq = generator.generateKeyPair();
        var pqPublic = ((MLDSAPublicKeyParameters) pq.getPublic()).getEncoded();
        byte[] kem = repeated(1569, 0x11);
        byte[] oneTime = repeated(1569, 0x22);
        kem[0] = oneTime[0] = 0x0a;
        byte[] binding = MonoclesPqBundleTranscript.kemBinding(
                new MonoclesPqBundleTranscript.KemKey(11, kem),
                List.of(new MonoclesPqBundleTranscript.KemKey(12, oneTime)));
        byte[] transcript = MonoclesPqBundleTranscript.encode(
                signalKey(classical.getPublicKey()), pqPublic, 7, signalKey(signed), binding);
        var signer = new MLDSASigner();
        signer.init(true, new ParametersWithContext(pq.getPrivate(),
                "monocles:omemo2:pqid:v1".getBytes(StandardCharsets.US_ASCII)));
        signer.update(transcript, 0, transcript.length);
        byte[] pqSignature = signer.generateSignature();
        byte[] ikSignature = curve.calculateSignature(classical.getPrivateKey(), transcript);
        byte[] kemSignature = curve.calculateSignature(classical.getPrivateKey(), kem);
        byte[] spkSignature = curve.calculateSignature(classical.getPrivateKey(), signalKey(signed));
        byte[] oneTimeSignature = curve.calculateSignature(classical.getPrivateKey(), oneTime);
        MonoclesPqBundle.verifyIdentity(bundle(classical.getPublicKey(), signed, kem,
                oneTime, kemSignature, spkSignature, oneTimeSignature, pqPublic, pqSignature, ikSignature));
        oneTime[1] ^= 1;
        assertThrows(IOException.class, () -> MonoclesPqBundle.verifyIdentity(bundle(
                classical.getPublicKey(), signed, kem, oneTime, kemSignature, spkSignature, oneTimeSignature,
                pqPublic, pqSignature, ikSignature)));
        byte[] replacementSignature = curve.calculateSignature(classical.getPrivateKey(), oneTime);
        assertThrows(IOException.class, () -> MonoclesPqBundle.verifyIdentity(bundle(
                classical.getPublicKey(), signed, kem, oneTime, kemSignature, spkSignature,
                replacementSignature, pqPublic, pqSignature, ikSignature)));
        oneTime[1] ^= 1;
        ikSignature[0] ^= 1;
        assertThrows(IOException.class, () -> MonoclesPqBundle.verifyIdentity(bundle(
                classical.getPublicKey(), signed, kem, oneTime, kemSignature, spkSignature, oneTimeSignature,
                pqPublic, pqSignature, ikSignature)));
    }

    private static StandardExtensionElement bundle(byte[] ik, byte[] signed, byte[] kem,
            byte[] oneTime, byte[] kemSignature, byte[] spkSignature, byte[] oneTimeSignature,
            byte[] pq, byte[] pqSignature, byte[] ikSignature) {
        String ns = MonoclesPqDeviceList.NAMESPACE;
        return StandardExtensionElement.builder("bundle", ns)
                .addElement(field("ik", ik).build())
                .addElement(field("spk", signed).addAttribute("id", "7").build())
                .addElement(field("spks", spkSignature).build())
                .addElement(field("kem-spk", kem).addAttribute("id", "11").build())
                .addElement(StandardExtensionElement.builder("kem-prekeys", ns)
                        .addElement(field("kem-pk", oneTime).addAttribute("id", "12")
                                .addAttribute("sig", Base64.getEncoder().encodeToString(oneTimeSignature)).build()).build())
                .addElement(field("kem-spks", kemSignature).build())
                .addElement(field("pq-ik", pq).addAttribute("type", "ML-DSA-87").build())
                .addElement(field("pq-sig", pqSignature).build())
                .addElement(field("ik-sig", ikSignature).build())
                .build();
    }

    private static StandardExtensionElement.Builder field(String name, byte[] bytes) {
        return StandardExtensionElement.builder(name, MonoclesPqDeviceList.NAMESPACE)
                .setText(Base64.getEncoder().encodeToString(bytes));
    }

    @Test public void handshakeProofBindsSenderAndEveryExchangeKey() throws Exception {
        var sender = JidCreate.entityBareFrom("sender@example.test");
        var curve = Curve25519.getInstance(Curve25519.JAVA);
        var identity = curve.generateKeyPair();
        var generator = new MLDSAKeyPairGenerator();
        generator.init(new MLDSAKeyGenerationParameters(new SecureRandom(), MLDSAParameters.ml_dsa_87));
        var pq = generator.generateKeyPair();
        byte[] pqPublic = ((MLDSAPublicKeyParameters) pq.getPublic()).getEncoded();
        byte[] ciphertext = {1, 2, 3};
        String recipient = "peer@example.test";
        byte[] tagged = signalKey(identity.getPublicKey());
        byte[] transcript = MonoclesPqBundleTranscript.exchange(sender.toString(), 12, tagged, pqPublic,
                List.of(new MonoclesPqBundleTranscript.ExchangeKey(recipient, 7, ciphertext)));
        var signer = new MLDSASigner();
        signer.init(true, new ParametersWithContext(pq.getPrivate(),
                "monocles:omemo2:pqid:v1".getBytes(StandardCharsets.US_ASCII)));
        signer.update(transcript, 0, transcript.length);
        var proof = new MonoclesPqEnvelope.HandshakeProof(pqPublic, signer.generateSignature(),
                curve.calculateSignature(identity.getPrivateKey(), transcript));
        var incoming = new MonoclesPqEnvelope.Incoming(12, List.of(
                new MonoclesPqEnvelope.RecipientKeys(recipient, List.of(
                        new MonoclesPqEnvelope.WrappedKey(7, true, ciphertext)))), proof, null);
        var pinned = new MonoclesPqBundle.VerifiedIdentity(identity.getPublicKey(), pqPublic);
        assertArrayEquals(tagged, MonoclesPqEnvelope.verifyHandshake(sender, incoming, pinned));
        assertThrows(IOException.class, () -> MonoclesPqEnvelope.verifyHandshake(
                JidCreate.entityBareFrom("other@example.test"), incoming, pinned));
        ciphertext[0] ^= 1;
        assertThrows(IOException.class, () -> MonoclesPqEnvelope.verifyHandshake(sender, incoming, pinned));
    }

    @Test public void localBundlePassesHybridVerification() throws Exception {
        var curve = Curve25519.getInstance(Curve25519.JAVA);
        var identity = curve.generateKeyPair();
        var generator = new MLDSAKeyPairGenerator();
        generator.init(new MLDSAKeyGenerationParameters(new SecureRandom(), MLDSAParameters.ml_dsa_87));
        var pq = (org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters) generator.generateKeyPair().getPrivate();
        byte[] lastResort = new byte[1569];
        lastResort[0] = 0x0a;
        byte[] oneTime = lastResort.clone();
        oneTime[1] = 1;
        var bundle = MonoclesPqLocalBundle.create(new MonoclesPqLocalKeys.EcIdentity(identity), pq,
                new MonoclesPqLocalBundle.EcKey(7, curve.generateKeyPair().getPublicKey()),
                List.of(new MonoclesPqLocalBundle.EcKey(8, curve.generateKeyPair().getPublicKey())),
                new MonoclesPqBundleTranscript.KemKey(9, lastResort),
                List.of(new MonoclesPqBundleTranscript.KemKey(10, oneTime)));
        var verified = MonoclesPqBundle.verifyIdentity(bundle);
        assertArrayEquals(identity.getPublicKey(), verified.classical());
        assertArrayEquals(pq.getPublicKey(), verified.postQuantum());
    }

    @Test public void localRecordRestoresTheSameIdentityAndRejectsTruncation() throws Exception {
        var curve = Curve25519.getInstance(Curve25519.JAVA);
        var local = new MonoclesPqLocalKeys.Keys(42, new MonoclesPqLocalKeys.EcIdentity(curve.generateKeyPair()),
                new MonoclesPqLocalKeys.EcIdentity(curve.generateKeyPair()), new byte[64], new byte[32]);
        byte[] record = MonoclesPqLocalKeys.encode(local);
        var restored = MonoclesPqLocalKeys.decode(record);
        assertEquals(local.device(), restored.device());
        assertArrayEquals(record, MonoclesPqLocalKeys.encode(restored));
        assertArrayEquals(local.pqIdentity().getPublicKey(), restored.pqIdentity().getPublicKey());
        assertThrows(IOException.class, () -> MonoclesPqLocalKeys.decode(Arrays.copyOf(record, record.length - 1)));
    }

    private static byte[] signalKey(byte[] raw) {
        byte[] key = new byte[33];
        key[0] = 0x05;
        System.arraycopy(raw, 0, key, 1, raw.length);
        return key;
    }

    @Test
    public void matchesPublishedHandshakeVectorWithUnsortedRecipientKeys() throws Exception {
        byte[] identity = repeated(33, 0x11);
        identity[0] = 0x05;
        byte[] transcript = MonoclesPqBundleTranscript.exchange("Alice@Example.com", 42, identity,
                repeated(2592, 0x22), List.of(
                        new MonoclesPqBundleTranscript.ExchangeKey("Bob@Example.org", 12, repeated(40, 0x55)),
                        new MonoclesPqBundleTranscript.ExchangeKey("alice@example.com", 7, repeated(50, 0x66)),
                        new MonoclesPqBundleTranscript.ExchangeKey("alice@example.com", 3, repeated(30, 0x77))));
        assertEquals("281cdeaf99a47eadaa3d51a49ae09c743afc7478b943d9995f7db71ef0533679"
                        + "988c4923ebf5ed8c1e1407c199fe6a0dee8439c6f2385cbb527b924bb9859248",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA3-512").digest(transcript)));
    }

    private static byte[] repeated(int size, int value) {
        byte[] result = new byte[size];
        Arrays.fill(result, (byte) value);
        return result;
    }
}
