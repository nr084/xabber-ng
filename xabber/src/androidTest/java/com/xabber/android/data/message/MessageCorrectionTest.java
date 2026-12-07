package com.xabber.android.data.message;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import static org.junit.Assert.*;

public class MessageCorrectionTest {
    @Test
    public void correctionUsesNewIdAndKeepsOriginalReference() throws Exception {
        Message original = original();
        Message correction = MessageCorrection.build(original, "Corrected");
        correction.setFrom(original.getFrom());
        Message parsed = PacketParserUtils.parseStanza(correction.toXML().toString()
                .replaceFirst("<message ", "<message xmlns='jabber:client' "));
        assertNotEquals(original.getStanzaId(), parsed.getStanzaId());
        assertEquals("original", MessageCorrection.originalId(parsed));
        assertEquals(original.getTo(), parsed.getTo());
        assertEquals(original.getThread(), parsed.getThread());
        assertEquals("Corrected", parsed.getBody());
        assertTrue(MessageCorrection.matchesOriginal(parsed, original));
    }

    @Test
    public void acceptsCorrectionFromDifferentResourceOfSameAccount() throws Exception {
        Message original = original();
        Message correction = MessageCorrection.build(original, "Untrusted replacement");
        correction.setFrom(JidCreate.entityFullFrom("sender@example.org/other"));
        assertTrue(MessageCorrection.matchesOriginal(correction, original));
    }

    @Test
    public void correctionPreservesQuotedMessageReference() throws Exception {
        Message original = original();
        original.addExtension(org.jivesoftware.smack.packet.StandardExtensionElement
                .builder("reply", MessageManager.REPLY_NAMESPACE)
                .addAttribute("id", "quoted-photo")
                .addAttribute("to", "peer@example.org/phone")
                .build());

        Message correction = MessageCorrection.build(original, "Corrected reply");
        assertEquals("Corrected reply", correction.getBody());
        assertEquals(original.getStanzaId(), MessageCorrection.originalId(correction));
        assertEquals(original.getExtension("reply", MessageManager.REPLY_NAMESPACE).toXML().toString(),
                correction.getExtension("reply", MessageManager.REPLY_NAMESPACE).toXML().toString());
    }

    @Test
    public void rejectsCorrectionFromAnotherAccount() throws Exception {
        Message original = original();
        Message correction = MessageCorrection.build(original, "Untrusted replacement");
        correction.setFrom(JidCreate.entityFullFrom("another@example.org/phone"));
        assertFalse(MessageCorrection.matchesOriginal(correction, original));
    }

    private static Message original() throws Exception {
        return PacketParserUtils.parseStanza("<message xmlns='jabber:client' from='sender@example.org/phone' "
                + "to='peer@example.org' type='chat' id='original'>"
                + "<thread>conversation</thread><body>Typo</body></message>");
    }
}
