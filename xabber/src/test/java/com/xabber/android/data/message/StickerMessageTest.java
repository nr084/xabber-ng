package com.xabber.android.data.message;

import com.xabber.android.data.database.messagerealm.Attachment;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.junit.Test;

import static org.junit.Assert.*;

public class StickerMessageTest {
    @Test
    public void writesStickerMarkerImageSourceAndTextFallback() throws Exception {
        var image = new Attachment();
        image.setMimeType("image/png");
        image.setFileSize(128L);
        image.setFileUrl("https://example.test/sticker.png");
        var sent = new Message();
        sent.setBody("🚀");
        StickerMessage.addTo(sent, image, sent.getBody());

        Message received = PacketParserUtils.parseStanza(sent.toXML().toString());
        assertTrue(StickerMessage.isSticker(received));
        assertEquals("🚀", received.getBody());
        assertEquals("🚀", StickerMessage.description(received));
        var sharing = (StandardExtensionElement) received.getExtension("file-sharing", "urn:xmpp:sfs:0");
        var sources = sharing.getFirstElement("sources", "urn:xmpp:sfs:0");
        var download = sources.getFirstElement("url-data", "http://jabber.org/protocol/url-data");
        assertEquals(image.getFileUrl(), download.getAttributeValue("target"));
        assertTrue(received.hasExtension("fallback", "urn:xmpp:fallback:0"));
    }

    @Test
    public void stickerWithoutSharedImageIsNotAnInlineSticker() {
        var message = new Message();
        message.addExtension(StandardExtensionElement.builder("sticker", StickerMessage.NAMESPACE).build());
        assertFalse(StickerMessage.isSticker(message));
    }
}
