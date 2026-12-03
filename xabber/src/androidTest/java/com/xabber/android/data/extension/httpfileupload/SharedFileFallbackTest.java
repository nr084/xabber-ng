package com.xabber.android.data.extension.httpfileupload;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.junit.Test;

import static org.junit.Assert.*;
import static org.jivesoftware.smack.packet.StandardExtensionElement.builder;

public class SharedFileFallbackTest {
    private static final String SFS = "urn:xmpp:sfs:0";
    private static final String URL = "https://example.org/photo.jpg";

    private Message sharedFile(StandardExtensionElement sources) {
        Message message = new Message();
        message.setBody(URL);
        message.addExtension(builder("file-sharing", SFS)
                .addElement(builder("file", "urn:xmpp:file:metadata:0").build())
                .addElement(sources).build());
        return message;
    }

    @Test public void emptySourcesPreserveText() {
        Message message = sharedFile(builder("sources", SFS).build());
        assertTrue(HttpFileUploadManager.parseFileMessage(message).isEmpty());
        assertEquals(URL, HttpFileUploadManager.bodyIncludingFileMessages(message));
    }

    @Test public void emptyFallbackPreservesTextAndAttachment() {
        Message message = sharedFile(builder("sources", SFS)
                .addElement(builder("url-data", "http://jabber.org/protocol/url-data")
                        .addAttribute("target", URL).build()).build());
        message.addExtension(builder("fallback", "urn:xmpp:fallback:0").addAttribute("for", SFS).build());
        assertEquals(URL, HttpFileUploadManager.parseFileMessage(message).get(0).getFileUrl());
        assertEquals(URL, HttpFileUploadManager.bodyIncludingFileMessages(message));
    }
}
