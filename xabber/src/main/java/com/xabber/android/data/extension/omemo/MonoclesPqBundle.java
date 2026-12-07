/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.pubsub.Item;
import org.jivesoftware.smackx.pubsub.ItemsExtension;
import org.jivesoftware.smackx.pubsub.PayloadItem;
import org.jivesoftware.smackx.pubsub.PubSubElementType;
import org.jivesoftware.smackx.pubsub.packet.PubSub;
import org.jxmpp.jid.EntityBareJid;

final class MonoclesPqBundle {
    static final String NODE = MonoclesPqDeviceList.NAMESPACE + ":bundles";
    private static final int MAX_XML_SIZE = 1024 * 1024;

    private MonoclesPqBundle() {}

    static StandardExtensionElement fetch(XMPPConnection connection, EntityBareJid peer, int device)
            throws Exception {
        IQ response = connection.createStanzaCollectorAndSend(request(peer, device)).nextResultOrThrow();
        if (!(response instanceof PubSub pubsub) || !peer.equals(response.getFrom())) {
            throw new IOException("Unexpected Monocles PQ bundle response");
        }
        var bundle = parse(pubsub.getExtension(PubSubElementType.ITEMS), device);
        verifyIdentity(bundle);
        return bundle;
    }

    static PubSub request(EntityBareJid peer, int device) {
        if (device <= 0) throw new IllegalArgumentException("Invalid Monocles PQ device ID");
        var items = new ItemsExtension(ItemsExtension.ItemsElementType.items,
                NODE, List.of(new Item(Integer.toString(device))));
        return PubSub.createPubsubPacket(peer, IQ.Type.get, items);
    }

    // Checks the requested bundle envelope. Callers must still validate its signatures and keys.
    static StandardExtensionElement parse(ItemsExtension response, int device) throws Exception {
        if (device <= 0 || response == null || !NODE.equals(response.getNode())
                || response.getItems() == null || response.getItems().size() != 1
                || !(response.getItems().get(0) instanceof PayloadItem<?> item)
                || !Integer.toString(device).equals(item.getId()) || item.getPayload() == null) {
            throw new IOException("Unexpected Monocles PQ bundle item");
        }
        var xml = item.getPayload().toXML();
        if (xml.length() > MAX_XML_SIZE) throw new IOException("Monocles PQ bundle is too large");
        var parser = PacketParserUtils.getParserFor(xml.toString());
        if (!"bundle".equals(parser.getName())
                || !MonoclesPqDeviceList.NAMESPACE.equals(parser.getNamespace())
                || !"4".equals(parser.getAttributeValue("", "rev"))) {
            throw new IOException("Unsupported Monocles PQ bundle format");
        }
        return StandardExtensionElementProvider.INSTANCE.parse(parser, parser.getDepth(), XmlEnvironment.EMPTY);
    }

    // These are wire-format checks. Authenticity requires both transcript signatures.
    static void validateHybridFields(StandardExtensionElement bundle) throws IOException {
        var identity = requiredField(bundle, "pq-ik");
        if (!"ML-DSA-87".equals(identity.getAttributeValue("type"))) {
            throw new IOException("Unsupported Monocles PQ identity type");
        }
        checkSize(identity, 2592);
        checkSize(requiredField(bundle, "pq-sig"), 4627);
        checkSize(requiredField(bundle, "ik-sig"), 64);
        checkSize(requiredField(bundle, "kem-spks"), 64);
        var kem = checkSize(requiredField(bundle, "kem-spk"), 1569);
        if (kem[0] != 0x0a) throw new IOException("Unsupported Monocles PQ KEM key type");
    }

    record VerifiedIdentity(byte[] classical, byte[] postQuantum) {}

    static VerifiedIdentity verifyIdentity(StandardExtensionElement bundle) throws IOException {
        return verify(bundle).identity();
    }

    private record VerifiedBundle(VerifiedIdentity identity, int signedId, byte[] signed,
            MonoclesPqBundleTranscript.KemKey lastResort, List<MonoclesPqBundleTranscript.KemKey> oneTime) {}

    record VerifiedPreKeys(byte[] identity, int signedId, byte[] signed, byte[] signedSignature,
            int oneTimeId, byte[] oneTime, int kemId, byte[] kem, byte[] kemSignature,
            byte[] pqIdentity, byte[] pqSignature, byte[] bindingSignature, byte[] kemBinding) {}

    static VerifiedPreKeys selectPreKeys(EncryptedOmemoStore store, EntityBareJid account,
            EntityBareJid peer, int device, StandardExtensionElement bundle, SecureRandom random) throws IOException {
        var verified = verify(bundle);
        if (!store.hasMonoclesDevicePin(account, peer, device, verified.identity())) {
            throw new IOException("Monocles PQ recipient identity has not been verified");
        }
        var kem = verified.oneTime().isEmpty() ? verified.lastResort()
                : verified.oneTime().get(random.nextInt(verified.oneTime().size()));
        byte[] kemSignature = checkSize(requiredField(bundle, "kem-spks"), 64);
        var ids = new HashSet<Integer>();
        var candidates = new ArrayList<StandardExtensionElement>();
        boolean found = false;
        for (var field : bundle.getElements()) {
            if ("kem-prekeys".equals(field.getElementName()) && !verified.oneTime().isEmpty()) {
                for (var key : field.getElements()) {
                    if (keyId(key) == kem.id()) {
                        kemSignature = decodeField(key.getAttributeValue("sig"), 64, "kem-pk sig");
                        break;
                    }
                }
            }
            if (!"prekeys".equals(field.getElementName())) continue;
            if (found || !MonoclesPqDeviceList.NAMESPACE.equals(field.getNamespace())) {
                throw new IOException("Invalid Monocles PQ EC prekey list");
            }
            found = true;
            for (var key : field.getElements()) {
                if (!"pk".equals(key.getElementName()) || !MonoclesPqDeviceList.NAMESPACE.equals(key.getNamespace())
                        || !key.getElements().isEmpty() || !ids.add(keyId(key))) {
                    throw new IOException("Invalid Monocles PQ EC prekey");
                }
                candidates.add(key);
            }
        }
        var selected = candidates.isEmpty() ? null : candidates.get(random.nextInt(candidates.size()));
        return new VerifiedPreKeys(signalPublicKey(verified.identity().classical()),
                verified.signedId(), verified.signed(), checkSize(requiredField(bundle, "spks"), 64),
                selected == null ? 0 : keyId(selected),
                selected == null ? null : signalPublicKey(checkSize(selected, 32)),
                kem.id(), kem.publicKey(), kemSignature, verified.identity().postQuantum(),
                checkSize(requiredField(bundle, "pq-sig"), 4627),
                checkSize(requiredField(bundle, "ik-sig"), 64),
                MonoclesPqBundleTranscript.kemBinding(verified.lastResort(), verified.oneTime()));
    }

    private static VerifiedBundle verify(StandardExtensionElement bundle) throws IOException {
        validateHybridFields(bundle);
        byte[] rawIdentity = checkSize(requiredField(bundle, "ik"), 32);
        var signed = requiredField(bundle, "spk");
        byte[] signedPublic = checkSize(signed, 32);
        byte[] pqIdentity = checkSize(requiredField(bundle, "pq-ik"), 2592);
        var signedKem = requiredField(bundle, "kem-spk");
        byte[] signedKemPublic = checkSize(signedKem, 1569);
        requirePreKeySignature(rawIdentity, signalPublicKey(signedPublic),
                checkSize(requiredField(bundle, "spks"), 64));
        requirePreKeySignature(rawIdentity, signedKemPublic, checkSize(requiredField(bundle, "kem-spks"), 64));
        var oneTimeKeys = new ArrayList<MonoclesPqBundleTranscript.KemKey>();
        var ids = new HashSet<Integer>();
        for (var field : bundle.getElements()) {
            if (!"kem-prekeys".equals(field.getElementName())) continue;
            if (!MonoclesPqDeviceList.NAMESPACE.equals(field.getNamespace())
                    || !oneTimeKeys.isEmpty() || field.getElements().isEmpty()) {
                throw new IOException("Invalid Monocles PQ KEM prekey list");
            }
            for (var key : field.getElements()) {
                int id = keyId(key);
                if (!"kem-pk".equals(key.getElementName())
                        || !MonoclesPqDeviceList.NAMESPACE.equals(key.getNamespace())
                        || !key.getElements().isEmpty() || !ids.add(id) || key.getText() == null) {
                    throw new IOException("Invalid Monocles PQ KEM prekey");
                }
                byte[] publicKey = checkSize(key, 1569);
                if (publicKey[0] != 0x0a) throw new IOException("Unexpected Monocles PQ KEM prekey type");
                requirePreKeySignature(rawIdentity, publicKey, decodeField(key.getAttributeValue("sig"), 64, "kem-pk sig"));
                oneTimeKeys.add(new MonoclesPqBundleTranscript.KemKey(id, publicKey));
            }
        }
        int signedId = keyId(signed);
        var lastResort = new MonoclesPqBundleTranscript.KemKey(keyId(signedKem), signedKemPublic);
        byte[] binding = MonoclesPqBundleTranscript.kemBinding(lastResort, oneTimeKeys);
        byte[] transcript = MonoclesPqBundleTranscript.encode(signalPublicKey(rawIdentity), pqIdentity,
                signedId, signalPublicKey(signedPublic), binding);
        if (!MonoclesPqBundleTranscript.verifyPqSignature(
                    transcript, pqIdentity, checkSize(requiredField(bundle, "pq-sig"), 4627))
                || !MonoclesPqBundleTranscript.verifyClassicalSignature(
                    transcript, rawIdentity, checkSize(requiredField(bundle, "ik-sig"), 64))) {
            throw new IOException("Invalid Monocles PQ bundle identity signatures");
        }
        return new VerifiedBundle(new VerifiedIdentity(rawIdentity, pqIdentity), signedId,
                signalPublicKey(signedPublic), lastResort, List.copyOf(oneTimeKeys));
    }

    private static void requirePreKeySignature(byte[] identity, byte[] key, byte[] signature)
            throws IOException {
        if (!MonoclesPqBundleTranscript.verifyClassicalSignature(key, identity, signature)) {
            throw new IOException("Invalid Monocles PQ prekey signature");
        }
    }

    private static int keyId(StandardExtensionElement key) throws IOException {
        try {
            return Integer.parseUnsignedInt(key.getAttributeValue("id"));
        } catch (NumberFormatException invalid) {
            throw new IOException("Invalid Monocles PQ key ID", invalid);
        }
    }

    private static byte[] signalPublicKey(byte[] raw) {
        byte[] encoded = new byte[33];
        encoded[0] = 0x05;
        System.arraycopy(raw, 0, encoded, 1, raw.length);
        return encoded;
    }

    private static StandardExtensionElement requiredField(StandardExtensionElement bundle, String name)
            throws IOException {
        StandardExtensionElement result = null;
        for (var field : bundle.getElements()) {
            if (!name.equals(field.getElementName())) continue;
            if (result != null || !MonoclesPqDeviceList.NAMESPACE.equals(field.getNamespace())
                    || !field.getElements().isEmpty() || field.getText() == null) {
                throw new IOException("Invalid Monocles PQ field: " + name);
            }
            result = field;
        }
        if (result == null) throw new IOException("Missing Monocles PQ field: " + name);
        return result;
    }

    private static byte[] checkSize(StandardExtensionElement field, int size) throws IOException {
        return decodeField(field.getText(), size, field.getElementName());
    }

    private static byte[] decodeField(String value, int size, String name) throws IOException {
        String encoded = value == null ? "" : value.trim();
        if (encoded.length() != ((size + 2) / 3) * 4) {
            throw new IOException("Invalid Monocles PQ field length: " + name);
        }
        try {
            byte[] decoded = Base64.getDecoder().decode(encoded);
            if (decoded.length != size) throw new IllegalArgumentException("Invalid field length");
            return decoded;
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid Monocles PQ field encoding: " + name, invalid);
        }
    }
}
