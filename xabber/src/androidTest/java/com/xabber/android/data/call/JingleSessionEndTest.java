package com.xabber.android.data.call;

import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleReason;
import org.jxmpp.jid.FullJid;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import static org.junit.Assert.*;

public class JingleSessionEndTest {
    @Test public void endOnlyMatchingSessionAndResource() throws Exception {
        FullJid local = JidCreate.entityFullFrom("john@example.org/android");
        FullJid peer = JidCreate.entityFullFrom("jane@example.org/phone");
        Jingle iq = JingleSessionEnd.terminate(local, "call-1", JingleReason.Success);
        iq.setFrom(peer);
        Jingle incoming = PacketParserUtils.parseStanza(iq.toXML().toString());
        assertEquals(JingleReason.Reason.success, incoming.getReason().asEnum());
        assertTrue(JingleSessionEnd.endsSession(incoming, peer, "call-1"));
        assertFalse(JingleSessionEnd.endsSession(incoming, peer, "call-2"));
        assertFalse(JingleSessionEnd.endsSession(incoming, JidCreate.entityFullFrom("jane@example.org/desktop"), "call-1"));
    }
}
