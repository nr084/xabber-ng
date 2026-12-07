/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jxmpp.jid.EntityBareJid;
import org.whispersystems.curve25519.Curve25519;

final class MonoclesPqSend {
    private MonoclesPqSend() {}

    record Prepared(StandardExtensionElement envelope, Map<Integer, MonoclesPqReceive.Session> sessions) {}

    // The caller supplies every eligible device's bundle for this explicitly enabled chat.
    static Prepared first(EncryptedOmemoStore store, EntityBareJid account, EntityBareJid peer,
            int senderDevice, long registrationId, MonoclesPqLocalKeys.EcIdentity identity,
            MLDSAPrivateKeyParameters pqIdentity, List<MonoclesPqDirectory.Device> devices,
            Map<Integer, MonoclesPqReceive.Session> acknowledged,
            byte[] plaintext, SecureRandom random) throws Exception {
        var bundles = MonoclesPqDirectory.verifiedRecipients(store, account, peer, devices);
        byte[] key = new byte[32];
        random.nextBytes(key);
        try {
            var sessions = new HashMap<Integer, MonoclesPqReceive.Session>();
            var wrapped = new ArrayList<MonoclesPqEnvelope.WrappedKey>();
            var exchanges = new ArrayList<MonoclesPqBundleTranscript.ExchangeKey>();
            for (var entry : bundles.entrySet()) {
                int device = entry.getKey();
                var existing = acknowledged.get(device);
                var address = new MonoclesPqReceive.Address(account, peer, senderDevice, device);
                if (existing != null) {
                    if (!existing.address().equals(address)) throw new IOException("Mismatched Monocles PQ session");
                    var step = seal(existing, address, identity.privateKey(), key);
                    wrapped.add(step.wrapped());
                    if (step.wrapped().keyExchange()) {
                        exchanges.add(new MonoclesPqBundleTranscript.ExchangeKey(
                                peer.toString(), device, step.wrapped().ciphertext()));
                    }
                    sessions.put(device, step.session());
                    continue;
                }
                var preKeys = MonoclesPqBundle.selectPreKeys(store, account, peer, device, entry.getValue(), random);
                var step = MonoclesRust.unpack(MonoclesRust.startSession(identity.privateKey(),
                        (int) registrationId, account.toString(), senderDevice, peer.toString(), device,
                        preKeys.identity(), preKeys.signedId(), preKeys.signed(), preKeys.signedSignature(),
                        preKeys.oneTimeId(), preKeys.oneTime(), preKeys.kemId(), preKeys.kem(),
                        preKeys.kemSignature(), preKeys.pqIdentity(), preKeys.pqSignature(),
                        preKeys.bindingSignature(), preKeys.kemBinding(), key));
                byte[] ciphertext = step.data();
                wrapped.add(new MonoclesPqEnvelope.WrappedKey(device, true, ciphertext));
                exchanges.add(new MonoclesPqBundleTranscript.ExchangeKey(peer.toString(), device, ciphertext));
                sessions.put(device, bind(account, peer, senderDevice, device, step.next()));
            }
            MonoclesPqEnvelope.HandshakeProof proof = null;
            if (!exchanges.isEmpty()) {
                byte[] classicalPublic = new byte[33];
                classicalPublic[0] = 5;
                System.arraycopy(identity.publicKey(), 0, classicalPublic, 1, 32);
                byte[] pqPublic = pqIdentity.getPublicKey();
                byte[] transcript = MonoclesPqBundleTranscript.exchange(account.toString(), senderDevice,
                        classicalPublic, pqPublic, exchanges);
                proof = new MonoclesPqEnvelope.HandshakeProof(pqPublic,
                        MonoclesPqBundleTranscript.signPq(transcript, pqIdentity),
                        Curve25519.getInstance(Curve25519.JAVA).calculateSignature(identity.privateKey(), transcript));
            }
            return prepare(account, peer, senderDevice, plaintext, key, wrapped, proof, sessions);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    record Sealed(MonoclesPqReceive.Session session, MonoclesPqEnvelope.WrappedKey wrapped) {}

    static Sealed seal(MonoclesPqReceive.Session session, MonoclesPqReceive.Address address,
            byte[] privateKey, byte[] key) throws IOException {
        if (!session.address().equals(address)) throw new IOException("Mismatched Monocles PQ session");
        var step = MonoclesRust.step(session, privateKey, key, false);
        byte[] packet = step.data();
        if (packet.length < 2 || (packet[0] != 0 && packet[0] != 1)) {
            throw new IOException("Invalid Monocles PQ packet type");
        }
        return new Sealed(new MonoclesPqReceive.Session(address, step.next()),
                new MonoclesPqEnvelope.WrappedKey(address.senderDevice(), packet[0] == 1,
                        Arrays.copyOfRange(packet, 1, packet.length)));
    }

    private static MonoclesPqReceive.Session bind(EntityBareJid account, EntityBareJid peer,
            int senderDevice, int recipientDevice, byte[] ratchet) {
        return new MonoclesPqReceive.Session(
                new MonoclesPqReceive.Address(account, peer, senderDevice, recipientDevice), ratchet);
    }

    private static Prepared prepare(EntityBareJid account, EntityBareJid peer, int senderDevice,
            byte[] plaintext, byte[] key, List<MonoclesPqEnvelope.WrappedKey> wrapped,
            MonoclesPqEnvelope.HandshakeProof proof, Map<Integer, MonoclesPqReceive.Session> sessions)
            throws Exception {
        var binding = MonoclesPqPayload.binding(account, peer, senderDevice);
        var payload = MonoclesPqPayload.encrypt(key, binding, plaintext);
        return new Prepared(MonoclesPqEnvelope.encrypted(senderDevice, Map.of(peer, wrapped), proof, payload),
                Map.copyOf(sessions));
    }
}
