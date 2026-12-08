package com.xabber.android.data.extension.mam;

import com.xabber.android.data.database.messagerealm.MessageItem;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.junit.Test;

import static org.junit.Assert.*;

public class ArchivedContentMetadataTest {
    @Test
    public void archivedIncomingTimerWaitsUntilTheMessageIsRead() throws Exception {
        var item = new MessageItem("incoming");
        item.setIncoming(true);
        item.setRead(true);
        NextMamManager.applyArchivedContentMetadata(item, timedStanza(), true, 40_000);
        assertFalse(item.isRead());
        assertEquals(30, item.getEphemeralSeconds());
        assertEquals(0, item.getEphemeralDeadline());
    }

    @Test
    public void archivedOutgoingTimerUsesOriginalSendTimeAndKeepsExpiredTextDiscarded() throws Exception {
        var item = new MessageItem("outgoing");
        item.setTimestamp(1_000L);
        item.setOriginalStanza(timedStanza().toXML().toString());
        NextMamManager.applyArchivedContentMetadata(item, timedStanza(), true, 20_000);
        assertEquals(31_000, item.getEphemeralDeadline());
        NextMamManager.applyArchivedContentMetadata(item, timedStanza(), true, 40_000);
        assertTrue(item.isRetracted());
        assertNull(item.getOriginalStanza());
    }

    @Test
    public void keepsStickerIdentityWhenReadingTheArchive() throws Exception {
        Message stanza = PacketParserUtils.parseStanza("<message xmlns='jabber:client' type='chat'><body>🚀</body>"
                + "<sticker xmlns='urn:xmpp:stickers:0'/><file-sharing xmlns='urn:xmpp:sfs:0'/>"
                + "</message>");
        var item = new MessageItem("sticker");
        NextMamManager.applyArchivedContentMetadata(item, stanza, true, 40_000);
        assertTrue(item.isSticker());
    }

    private Message timedStanza() throws Exception {
        return PacketParserUtils.parseStanza("<message xmlns='jabber:client' type='chat'><body>Temporary</body>"
                + "<ephemeral xmlns='urn:xmpp:ephemeral:0' timer='30'/></message>");
    }
}
