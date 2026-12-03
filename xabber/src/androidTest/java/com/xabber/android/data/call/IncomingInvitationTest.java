package com.xabber.android.data.call;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.junit.Test;
import static org.junit.Assert.*;

public class IncomingInvitationTest {
    private static Message proposal(String from, String namespace) throws Exception {
        return PacketParserUtils.parseStanza("<message from='" + from + "' type='chat'>"
                + "<propose xmlns='urn:xmpp:jingle-message:0' id='peer-session'>"
                + "<description xmlns='" + namespace + "' media='video'/></propose></message>");
    }

    @Test public void identifiesPeerResourceAndRequestedMedia() throws Exception {
        JingleInvitation.Incoming call = JingleInvitation.incoming(proposal("jane@example.org/phone", JingleInvitation.RTP));
        assertNotNull(call);
        assertEquals("jane@example.org/phone", call.caller.toString());
        assertEquals("peer-session", call.sessionId);
        assertTrue(call.video);
        assertFalse(call.audio);
        assertNull(JingleInvitation.incoming(proposal("jane@example.org", JingleInvitation.RTP)));
        assertNull(JingleInvitation.incoming(proposal("jane@example.org/phone", "urn:example:unsupported")));
    }
}
