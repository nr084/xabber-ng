package com.xabber.android.data.message;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import static org.junit.Assert.*;

public class MessageRetractionTest {
    @Test
    public void verifiesPrivateSenderAndRejectsFallbackCorrection() throws Exception {
        Message original = PacketParserUtils.parseStanza("<message xmlns='jabber:client' type='chat'"
                + " from='alice@example.org/phone' to='bob@example.org' id='first'><body>Hello</body></message>");
        Message request = MessageRetraction.build(original);
        request.setFrom(JidCreate.entityFullFrom("alice@example.org/desktop"));
        request.addExtension(MessageCorrection.replace("first"));
        assertTrue(MessageRetraction.matchesPrivateMessage(request, original));
        assertNull(MessageCorrection.originalId(request));
        Message implicitType = PacketParserUtils.parseStanza("<message xmlns='jabber:client'"
                + " from='alice@example.org/desktop' to='bob@example.org'>"
                + "<retract xmlns='urn:xmpp:message-retract:1' id='first'/></message>");
        assertTrue(MessageRetraction.matchesPrivateMessage(implicitType, original));
        implicitType.setFrom(JidCreate.entityFullFrom("mallory@example.org/phone"));
        assertFalse(MessageRetraction.matchesPrivateMessage(implicitType, original));
        request.setFrom(JidCreate.entityFullFrom("mallory@example.org/phone"));
        assertFalse(MessageRetraction.matchesPrivateMessage(request, original));
    }

    @Test
    public void verifiesRoomAndRoomAssignedId() throws Exception {
        var room = JidCreate.entityBareFrom("room@conference.example.org");
        Message original = PacketParserUtils.parseStanza("<message xmlns='jabber:client' type='groupchat'"
                + " from='room@conference.example.org/alice' id='local-id'>"
                + "<stanza-id xmlns='urn:xmpp:sid:0' by='room@conference.example.org' id='room-id'/></message>");
        Message request = PacketParserUtils.parseStanza("<message xmlns='jabber:client' type='groupchat'"
                + " from='room@conference.example.org'><retract xmlns='urn:xmpp:message-retract:1' id='room-id'>"
                + "<moderated xmlns='urn:xmpp:message-moderate:1' by='room@conference.example.org/moderator'/>"
                + "</retract></message>");
        assertTrue(MessageRetraction.matchesRoomModeration(request, original, room));
        request.setFrom(JidCreate.entityFullFrom("room@conference.example.org/alice"));
        assertFalse(MessageRetraction.matchesRoomModeration(request, original, room));
        var command = MessageRetraction.moderate(room, "room-id");
        assertEquals(room, command.getTo());
        assertTrue(command.toXML().toString().contains("id='room-id'"));
    }
}
