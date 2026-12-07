/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.util.Arrays;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.impl.JidCreate;

final class MonoclesPqReceive {
    private MonoclesPqReceive() {}

    record Address(EntityBareJid account, EntityBareJid sender, int localDevice, int senderDevice) {}
    record Session(Address address, byte[] ratchet) {}
    record Received(Session session, byte[] plaintext) {}

    // The caller supplies the bundle fetched for the sender's advertised device
    // after checking that Monocles PQ is enabled for this chat.
    static Received openFirst(EncryptedOmemoStore store, EntityBareJid account, EntityBareJid sender,
            int localDevice, StandardExtensionElement senderBundle, MonoclesPqEnvelope.Incoming incoming,
            MonoclesPqLocalKeys.Keys localKeys, Session existing) throws Exception {
        var recipient = keyForDevice(account, localDevice, incoming);
        if (!recipient.keyExchange()) throw new IOException("Missing Monocles PQ session setup");

        var identity = MonoclesPqBundle.verifyIdentity(senderBundle);
        if (!store.hasMonoclesDevicePin(account, sender, incoming.senderDevice(), identity)) {
            throw new IOException("Monocles PQ sender identity has not been verified");
        }
        byte[] verified = MonoclesPqEnvelope.verifyHandshake(sender, incoming, identity);
        var address = new Address(account, sender, localDevice, incoming.senderDevice());
        if (existing != null && !existing.address().equals(address)) {
            throw new IOException("Monocles PQ packet does not match the current session");
        }
        var step = MonoclesRust.unpack(MonoclesRust.receiveFirst(
                existing == null ? null : existing.ratchet(), localKeys.identity().privateKey(),
                localKeys.signed().privateKey(), localKeys.kemSeed(), account.toString(), localDevice,
                sender.toString(), incoming.senderDevice(), verified, recipient.ciphertext()));
        return authenticate(address, incoming, step);
    }

    static Received openNext(Session session, Address address, MonoclesPqEnvelope.Incoming incoming,
            byte[] privateKey)
            throws Exception {
        if (!session.address().equals(address) || incoming.senderDevice() != address.senderDevice()) {
            throw new IOException("Monocles PQ packet does not match the current session");
        }
        var recipient = keyForDevice(address.account(), address.localDevice(), incoming);
        if (recipient.keyExchange()) throw new IOException("Monocles PQ packet requires a verified handshake");
        return authenticate(address, incoming, MonoclesRust.step(session, privateKey, recipient.ciphertext(), true));
    }

    private static Received authenticate(Address address, MonoclesPqEnvelope.Incoming incoming,
            MonoclesRust.Step step) throws Exception {
        byte[] key = step.data();
        try {
            byte[] plaintext = incoming.payload() == null ? null : MonoclesPqPayload.decrypt(key,
                    MonoclesPqPayload.binding(address.sender(), address.account(), address.senderDevice()),
                    incoming.payload());
            return new Received(new Session(address, step.next()), plaintext);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    static MonoclesPqEnvelope.WrappedKey keyForDevice(EntityBareJid account, int localDevice,
            MonoclesPqEnvelope.Incoming incoming) throws IOException {
        MonoclesPqEnvelope.WrappedKey selected = null;
        for (var recipient : incoming.recipients()) {
            if (!account.equals(JidCreate.entityBareFrom(recipient.wireJid()))) continue;
            for (var key : recipient.keys()) {
                if (key.device() != localDevice) continue;
                if (selected != null) throw new IOException("Duplicate Monocles PQ recipient device");
                selected = key;
            }
        }
        if (selected == null) throw new IOException("Monocles PQ envelope has no key for this device");
        return selected;
    }
}
