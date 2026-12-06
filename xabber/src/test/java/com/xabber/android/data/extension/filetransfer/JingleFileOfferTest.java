package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.junit.Test;

import java.util.Base64;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class JingleFileOfferTest {
    private static final String HASH = Base64.getEncoder().encodeToString(new byte[32]);

    @Test public void encodesAndDecodesStandardOffer() {
        var offer = new JingleFileOffer("фото.png", "image/png", 1030, HASH);
        var description = offer.description();
        assertEquals("urn:xmpp:jingle:apps:file-transfer:5", description.getNamespace());
        var file = description.getFirstElement("file", description.getNamespace());
        var hash = file.getFirstElement("hash", "urn:xmpp:hashes:2");
        assertEquals("sha-256", hash.getAttributeValue("algo"));
        assertEquals(offer, JingleFileOffer.parse(description));
    }

    @Test public void sanitizesFilenameAndRejectsOversizeOrInvalidHash() {
        assertEquals("_secret", new JingleFileOffer("../secret", null, 0, HASH).name());
        assertThrows(IllegalArgumentException.class,
                () -> new JingleFileOffer("data", null, Long.MAX_VALUE, HASH));
        assertThrows(IllegalArgumentException.class,
                () -> new JingleFileOffer("data", null, 1, "AQ=="));
        var wrongNamespace = StandardExtensionElement.builder("description", "urn:other").build();
        assertThrows(IllegalArgumentException.class, () -> JingleFileOffer.parse(wrongNamespace));
    }
}
