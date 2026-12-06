package com.xabber.android.data.extension.chat_markers;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smackx.sid.element.StanzaIdElement;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import static org.junit.Assert.*;

public class DisplayedSynchronizationTest {
    @Test
    public void selectsOnlyTheExpectedArchiveId() throws Exception {
        var archive = JidCreate.entityBareFrom("owner@example.org");
        var foreign = JidCreate.entityBareFrom("foreign@example.org");
        var message = new Message();
        message.addExtension(new StanzaIdElement("untrusted", foreign.toString()));
        assertNull(DisplayedSynchronization.payload(message, archive));
        message.addExtension(new StanzaIdElement("archive-id", archive.toString()));
        var payload = DisplayedSynchronization.payload(message, archive);
        assertEquals("archive-id", DisplayedSynchronization.read(payload, archive));
        assertNull(DisplayedSynchronization.read(payload, foreign));
    }

    @Test
    public void publishesOnlyToOwnerWithWhitelistPrecondition() throws Exception {
        var owner = JidCreate.entityBareFrom("owner@example.org");
        var peer = JidCreate.entityBareFrom("peer@example.org");
        var message = new Message();
        message.addExtension(new StanzaIdElement("archive-id", owner.toString()));
        var mark = DisplayedSynchronization.payload(message, owner);
        var request = DisplayedSynchronization.publishRequest(owner, peer, mark);
        assertEquals(owner, request.getTo());
        String xml = request.toXML().toString();
        assertTrue(xml.contains(DisplayedSynchronization.NODE));
        assertTrue(xml.contains(peer.toString()));
        assertTrue(xml.contains("pubsub#access_model"));
        assertTrue(xml.contains("<value>whitelist</value>"));
        assertTrue(xml.contains("pubsub#persist_items"));
    }
}
