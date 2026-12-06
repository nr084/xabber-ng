package com.xabber.android.data.call;

import java.net.URI;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.hints.element.StoreHint;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConferenceInvitationTest {
    @Test
    public void preservesConferenceLinkOnWire() throws Exception {
        URI link = URI.create("https://meet.example.org/room?mode=video&lang=en");
        Message outgoing = ConferenceInvitation.create(
                JidCreate.entityBareFrom("room@conference.example.org"), link, true);
        Message incoming = PacketParserUtils.parseStanza(outgoing.toXML().toString());
        assertEquals(Message.Type.groupchat, incoming.getType());
        assertNull(incoming.getBody());
        assertNotNull(StoreHint.from(incoming));
        assertEquals(link, ConferenceInvitation.conferenceAddress(incoming));
    }

    @Test
    public void ignoresNonHttpsConferenceLink() throws Exception {
        Message incoming = PacketParserUtils.parseStanza(
                "<message type='groupchat'><invite xmlns='urn:xmpp:call-invites:0'>"
                + "<external uri='http://meet.example.org/room'/></invite></message>");
        assertNull(ConferenceInvitation.conferenceAddress(incoming));
    }

    @Test
    public void acceptanceAndExitReferenceTheRoomId() throws Exception {
        Message invitation = PacketParserUtils.parseStanza(
                "<message from='room@conference.example.org/host' type='groupchat' id='client-id'>"
                + "<invite xmlns='urn:xmpp:call-invites:0'><external uri='https://meet.example.org/room'/>"
                + "</invite><stanza-id xmlns='urn:xmpp:sid:0' by='room@conference.example.org' id='room-id'/></message>");
        Message accepted = ConferenceInvitation.accept(invitation);
        assertEquals("room@conference.example.org", accepted.getTo().toString());
        assertTrue(accepted.toXML().toString().contains("https://meet.example.org/room"));
        for (Message reply : new Message[]{accepted, ConferenceInvitation.left(invitation)}) {
            assertEquals(Message.Type.groupchat, reply.getType());
            assertTrue(reply.toXML().toString().contains("id='room-id'"));
            assertFalse(reply.toXML().toString().contains("client-id"));
        }
    }
}
