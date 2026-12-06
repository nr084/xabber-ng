package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.junit.Test;
import org.jxmpp.jid.FullJid;
import org.jxmpp.jid.impl.JidCreate;

import java.util.Base64;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class JingleFileNegotiationTest {
    private final FullJid sender = JidCreate.entityFullFromOrThrowUnchecked("sender@example.test/phone");
    private final FullJid receiver = JidCreate.entityFullFromOrThrowUnchecked("receiver@example.test/laptop");
    private final JingleFileOffer file = new JingleFileOffer("notes.txt", "text/plain", 10,
            Base64.getEncoder().encodeToString(new byte[32]));
    private final JingleFileNegotiation original = new JingleFileNegotiation("call-id", "file", "stream-id", 8192, file);

    @Test public void decodesOfferAndAcceptanceOnWire() throws Exception {
        JingleFileNegotiation.installProviders();
        var offer = original.initiate(sender, receiver);
        offer.setFrom(sender);
        var received = JingleFileNegotiation.readOffer(parse(offer), receiver);
        assertEquals(original, received);
        var acceptance = received.accept(receiver, sender);
        acceptance.setFrom(receiver);
        assertEquals(4096, original.readAcceptance(parse(acceptance), sender, receiver));
    }

    @Test public void rejectsWrongResourceOrAlteredTransport() {
        var acceptance = original.accept(receiver, sender);
        acceptance.setFrom(JidCreate.entityFullFromOrThrowUnchecked("receiver@example.test/other"));
        assertThrows(IllegalArgumentException.class, () -> original.readAcceptance(acceptance, sender, receiver));

        var changed = new JingleFileNegotiation("call-id", "file", "other-stream", 4096, file)
                .accept(receiver, sender);
        changed.setFrom(receiver);
        assertThrows(IllegalArgumentException.class, () -> original.readAcceptance(changed, sender, receiver));
    }

    @Test public void rejectsMessageModeWithProductionProviders() throws Exception {
        JingleFileNegotiation.installProviders();
        var offer = original.initiate(sender, receiver);
        offer.setFrom(sender);
        var xml = offer.toXML().toString().replace("stanza='iq'", "stanza='message'");
        org.junit.Assert.assertNotEquals(offer.toXML().toString(), xml);
        var incoming = (Jingle) PacketParserUtils.parseStanza(xml);
        assertThrows(IllegalArgumentException.class, () -> JingleFileNegotiation.readOffer(incoming, receiver));
    }

    private static Jingle parse(Jingle stanza) throws Exception {
        return (Jingle) PacketParserUtils.parseStanza(stanza.toXML().toString());
    }
}
