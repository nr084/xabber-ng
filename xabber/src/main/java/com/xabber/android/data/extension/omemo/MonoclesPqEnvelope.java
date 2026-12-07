/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jxmpp.jid.EntityBareJid;

final class MonoclesPqEnvelope {
    private static final String NS = MonoclesPqDeviceList.NAMESPACE;

    record WrappedKey(int device, boolean keyExchange, byte[] ciphertext) {}
    record HandshakeProof(byte[] pqIdentity, byte[] pqSignature, byte[] classicalSignature) {}

    private MonoclesPqEnvelope() {}

    static StandardExtensionElement encrypted(int senderDevice, Map<EntityBareJid, List<WrappedKey>> recipients,
            HandshakeProof proof, MonoclesPqPayload.Encrypted payload) {
        if (senderDevice <= 0 || recipients.isEmpty()) throw new IllegalArgumentException("Invalid PQ header");
        var header = element("header").addAttribute("sid", Integer.toString(senderDevice));
        if (proof != null) header.addElement(proofElement(proof));
        boolean requiresProof = false;
        for (var recipient : recipients.entrySet()) {
            var keys = element("keys").addAttribute("jid", recipient.getKey().toString());
            var seen = new HashSet<Integer>();
            if (recipient.getValue().isEmpty()) throw new IllegalArgumentException("Missing PQ recipient keys");
            for (var wrapped : recipient.getValue()) {
                if (wrapped.device() <= 0 || wrapped.ciphertext().length == 0 || !seen.add(wrapped.device())) {
                    throw new IllegalArgumentException("Invalid PQ recipient key");
                }
                var key = encoded("key", wrapped.ciphertext()).addAttribute("rid", Integer.toString(wrapped.device()));
                if (wrapped.keyExchange()) {
                    key.addAttribute("kex", "true");
                    requiresProof = true;
                }
                keys.addElement(key.build());
            }
            header.addElement(keys.build());
        }
        if (requiresProof && proof == null) throw new IllegalArgumentException("Missing PQ handshake proof");
        var encrypted = element("encrypted").addElement(header.build());
        if (payload != null) {
            if (payload.commitment().length != 64 || payload.ciphertext().length < 16) {
                throw new IllegalArgumentException("Invalid PQ payload");
            }
            encrypted.addElement(encoded("payload", payload.ciphertext()).build());
            encrypted.addElement(encoded("commit", payload.commitment()).build());
        }
        return encrypted.build();
    }

    record RecipientKeys(String wireJid, List<WrappedKey> keys) {}
    record Incoming(int senderDevice, List<RecipientKeys> recipients,
                    HandshakeProof proof, MonoclesPqPayload.Encrypted payload) {}

    static byte[] verifyHandshake(EntityBareJid sender, Incoming incoming,
            MonoclesPqBundle.VerifiedIdentity pinned) throws IOException {
        HandshakeProof proof = incoming.proof();
        if (proof == null || pinned.classical().length != 32
                || !MessageDigest.isEqual(pinned.postQuantum(), proof.pqIdentity())) {
            throw new IOException("Unexpected Monocles PQ handshake identity");
        }
        byte[] signalIdentity = new byte[33];
        signalIdentity[0] = 5;
        System.arraycopy(pinned.classical(), 0, signalIdentity, 1, 32);
        var exchanges = new ArrayList<MonoclesPqBundleTranscript.ExchangeKey>();
        for (RecipientKeys recipient : incoming.recipients()) {
            for (WrappedKey key : recipient.keys()) {
                if (key.keyExchange()) {
                    exchanges.add(new MonoclesPqBundleTranscript.ExchangeKey(
                            recipient.wireJid(), key.device(), key.ciphertext()));
                }
            }
        }
        if (exchanges.isEmpty()) throw new IOException("Missing Monocles PQ exchange keys");
        byte[] transcript = MonoclesPqBundleTranscript.exchange(sender.toString(),
                incoming.senderDevice(), signalIdentity, proof.pqIdentity(), exchanges);
        if (!MonoclesPqBundleTranscript.verifyClassicalSignature(
                    transcript, pinned.classical(), proof.classicalSignature())
                || !MonoclesPqBundleTranscript.verifyPqSignature(
                    transcript, pinned.postQuantum(), proof.pqSignature())) {
            throw new IOException("Invalid Monocles PQ handshake signatures");
        }
        return signalIdentity;
    }

    static Incoming parse(StandardExtensionElement message) throws IOException {
        if (!"encrypted".equals(message.getElementName()) || !NS.equals(message.getNamespace())) {
            throw new IOException("Unexpected Monocles PQ envelope");
        }
        var header = single(message, "header");
        if (header == null) throw new IOException("Missing Monocles PQ header");
        int senderDevice = deviceId(header, "sid");
        var auth = single(header, "pq-auth");
        HandshakeProof proof = auth == null ? null : parseProof(auth);
        List<RecipientKeys> recipients = new ArrayList<>();
        boolean requiresProof = false;
        int keyCount = 0;
        for (var child : header.getElements()) {
            if (!"keys".equals(child.getElementName())) continue;
            String jid = child.getAttributeValue("jid");
            if (!NS.equals(child.getNamespace()) || jid == null || jid.isBlank() || jid.length() > 3071) {
                throw new IOException("Invalid Monocles PQ recipient");
            }
            List<WrappedKey> keys = new ArrayList<>();
            for (var field : child.getElements()) {
                if (!"key".equals(field.getElementName()) || !NS.equals(field.getNamespace()) || ++keyCount > 1024) {
                    throw new IOException("Invalid Monocles PQ key list");
                }
                String kex = field.getAttributeValue("kex");
                if (kex != null && !List.of("true", "false", "0", "1").contains(kex)) {
                    throw new IOException("Invalid Monocles PQ kex flag");
                }
                boolean exchange = "true".equals(kex) || "1".equals(kex);
                requiresProof |= exchange;
                keys.add(new WrappedKey(deviceId(field, "rid"), exchange, decode(field, 1, 64 * 1024)));
            }
            if (keys.isEmpty()) throw new IOException("Empty Monocles PQ recipient key list");
            recipients.add(new RecipientKeys(jid, List.copyOf(keys)));
        }
        if (recipients.isEmpty() || (requiresProof && proof == null)) {
            throw new IOException("Incomplete Monocles PQ header");
        }
        var payload = single(message, "payload");
        var commit = single(message, "commit");
        if ((payload == null) != (commit == null)) throw new IOException("Incomplete Monocles PQ payload");
        return new Incoming(senderDevice, List.copyOf(recipients), proof, payload == null ? null
                : new MonoclesPqPayload.Encrypted(decode(payload, 16, 1024 * 1024), decode(commit, 64, 64)));
    }

    private static HandshakeProof parseProof(StandardExtensionElement auth) throws IOException {
        var identity = single(auth, "pq-ik");
        if (identity == null) throw new IOException("Missing Monocles PQ handshake identity");
        String type = identity.getAttributeValue("type");
        if (type != null && !"ML-DSA-87".equals(type)) {
            throw new IOException("Unsupported Monocles PQ handshake identity");
        }
        return new HandshakeProof(decode(identity, 2592, 2592),
                decode(single(auth, "pq-sig"), 4627, 4627),
                decode(single(auth, "ik-sig"), 64, 64));
    }

    private static StandardExtensionElement single(StandardExtensionElement parent, String name) throws IOException {
        StandardExtensionElement result = null;
        for (var child : parent.getElements()) {
            if (!name.equals(child.getElementName())) continue;
            if (result != null || !NS.equals(child.getNamespace())) {
                throw new IOException("Invalid Monocles PQ field: " + name);
            }
            result = child;
        }
        return result;
    }

    private static int deviceId(StandardExtensionElement field, String attribute) throws IOException {
        try {
            int id = Integer.parseInt(field.getAttributeValue(attribute));
            if (id > 0) return id;
        } catch (NumberFormatException ignored) {
            // Invalid or absent device identifiers cannot address a session.
        }
        throw new IOException("Invalid Monocles PQ device ID");
    }

    private static byte[] decode(StandardExtensionElement field, int min, int max) throws IOException {
        if (field == null || !field.getElements().isEmpty() || field.getText() == null
                || field.getText().length() > ((max + 2) / 3) * 4) {
            throw new IOException("Invalid Monocles PQ binary field");
        }
        try {
            byte[] binary = Base64.getDecoder().decode(field.getText().trim());
            if (binary.length >= min && binary.length <= max) return binary;
        } catch (IllegalArgumentException ignored) {
            // Malformed base64 is a protocol error.
        }
        throw new IOException("Invalid Monocles PQ binary field");
    }

    private static StandardExtensionElement proofElement(HandshakeProof proof) {
        if (proof.pqIdentity().length != 2592 || proof.pqSignature().length != 4627
                || proof.classicalSignature().length != 64) {
            throw new IllegalArgumentException("Invalid PQ handshake proof");
        }
        return element("pq-auth")
                .addElement(encoded("pq-ik", proof.pqIdentity()).addAttribute("type", "ML-DSA-87").build())
                .addElement(encoded("pq-sig", proof.pqSignature()).build())
                .addElement(encoded("ik-sig", proof.classicalSignature()).build())
                .build();
    }

    private static StandardExtensionElement.Builder element(String name) {
        return StandardExtensionElement.builder(name, NS);
    }

    private static StandardExtensionElement.Builder encoded(String name, byte[] value) {
        return element(name).setText(Base64.getEncoder().encodeToString(value));
    }
}
