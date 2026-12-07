/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.util.List;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.packet.XmlEnvironment;
import java.util.Map;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class MonoclesPqEnvelopeTest {
    @Test
    public void buildsMonoclesHeaderAndPayloadForFirstMessage() throws Exception {
        var recipients = Map.of(JidCreate.entityBareFrom("bob@example.test"),
                List.of(new MonoclesPqEnvelope.WrappedKey(23, true, new byte[]{1, 2})));
        var proof = new MonoclesPqEnvelope.HandshakeProof(new byte[2592], new byte[4627], new byte[64]);
        var payload = new MonoclesPqPayload.Encrypted(new byte[16], new byte[64]);
        var encrypted = MonoclesPqEnvelope.encrypted(42, recipients, proof, payload);
        assertEquals(MonoclesPqDeviceList.NAMESPACE, encrypted.getNamespace());
        String xml = encrypted.toXML().toString();
        assertTrue(xml.contains("<header sid='42'>"));
        assertTrue(xml.contains("<keys jid='bob@example.test'>"));
        assertTrue(xml.contains("<key rid='23' kex='true'>AQI=</key>"));
        assertTrue(xml.contains("<pq-auth>"));
        assertTrue(xml.contains("<commit>"));
        assertThrows(IllegalArgumentException.class,
                () -> MonoclesPqEnvelope.encrypted(42, recipients, null, payload));
    }

    @Test
    public void rejectsDuplicateKeysForTheSameRecipientDevice() throws Exception {
        var key = new MonoclesPqEnvelope.WrappedKey(23, false, new byte[]{1});
        var recipients = Map.of(JidCreate.entityBareFrom("bob@example.test"), List.of(key, key));
        assertThrows(IllegalArgumentException.class,
                () -> MonoclesPqEnvelope.encrypted(42, recipients, null, null));
    }
    @Test
    public void preservesRecipientBlocksAndRejectsAnUnprovedKeyExchange() throws Exception {
        String ns = MonoclesPqDeviceList.NAMESPACE;
        String group = "<keys jid='Bob@example.test'><key rid='23'>AQI=</key></keys>";
        String xml = "<encrypted xmlns='" + ns + "'><header sid='42'>" + group + group + "</header></encrypted>";
        var parsed = parse(xml);
        assertEquals(42, parsed.senderDevice());
        assertEquals(2, parsed.recipients().size());
        assertEquals("Bob@example.test", parsed.recipients().get(0).wireJid());
        assertThrows(IOException.class, () -> parse(xml.replace("rid='23'", "rid='23' kex='true'")));
        assertThrows(IOException.class, () -> parse(xml.replace(ns, "urn:xmpp:omemo:2")));
    }

    @Test
    public void selectsOnlyOneKeyForTheExactAccountAndDevice() throws Exception {
        var account = JidCreate.entityBareFrom("bob@example.test");
        var sender = JidCreate.entityBareFrom("alice@example.test");
        var key = new MonoclesPqEnvelope.WrappedKey(23, false, new byte[]{1});
        var own = new MonoclesPqEnvelope.RecipientKeys(account.toString(), List.of(key));
        var other = new MonoclesPqEnvelope.RecipientKeys(sender.toString(), List.of(key));
        var packet = new MonoclesPqEnvelope.Incoming(42, List.of(other, own), null, null);
        assertEquals(key, MonoclesPqReceive.keyForDevice(account, 23, packet));
        assertThrows(IOException.class, () -> MonoclesPqReceive.keyForDevice(account, 24, packet));
        assertThrows(IOException.class, () -> MonoclesPqReceive.keyForDevice(account, 23,
                new MonoclesPqEnvelope.Incoming(42, List.of(own, own), null, null)));
        var address = new MonoclesPqReceive.Address(account, sender, 23, 42);
        var session = new MonoclesPqReceive.Session(address, null);
        var wrongDevice = new MonoclesPqReceive.Address(account, sender, 23, 43);
        assertThrows(IOException.class, () -> MonoclesPqReceive.openNext(session, wrongDevice, packet, null));
    }

    private static MonoclesPqEnvelope.Incoming parse(String xml) throws Exception {
        var parser = PacketParserUtils.getParserFor(xml);
        return MonoclesPqEnvelope.parse(StandardExtensionElementProvider.INSTANCE.parse(
                parser, parser.getDepth(), XmlEnvironment.EMPTY));
    }

    @Test
    public void rejectsSendingWithSessionFromAnotherAccountOrDevice() throws Exception {
        var account = JidCreate.entityBareFrom("bob@example.test");
        var peer = JidCreate.entityBareFrom("alice@example.test");
        var other = JidCreate.entityBareFrom("other@example.test");
        var session = new MonoclesPqReceive.Session(new MonoclesPqReceive.Address(account, peer, 23, 42), null);
        assertThrows(IOException.class, () -> MonoclesPqSend.seal(session,
                new MonoclesPqReceive.Address(other, peer, 23, 42), null, new byte[]{1}));
        assertThrows(IOException.class, () -> MonoclesPqSend.seal(session,
                new MonoclesPqReceive.Address(account, peer, 23, 43), null, new byte[]{1}));
    }
}
