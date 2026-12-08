package com.xabber.android.data.message;

import com.xabber.android.data.database.messagerealm.Attachment;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;

public final class StickerMessage {
    public static final String NAMESPACE = "urn:xmpp:stickers:0";
    private static final String SHARING = "urn:xmpp:sfs:0";
    private static final String METADATA = "urn:xmpp:file:metadata:0";

    private StickerMessage() {}

    public static boolean isSticker(Message message) {
        return message.hasExtension("sticker", NAMESPACE) && message.hasExtension("file-sharing", SHARING);
    }

    public static String description(Message message) {
        if (!isSticker(message)
                || !(message.getExtension("file-sharing", SHARING) instanceof StandardExtensionElement sharing)) {
            return null;
        }
        var metadata = sharing.getFirstElement("file", METADATA);
        var desc = metadata == null ? null : metadata.getFirstElement("desc", METADATA);
        return desc == null ? null : desc.getText();
    }

    public static void addTo(Message message, Attachment image, String description) {
        message.addExtension(StandardExtensionElement.builder("sticker", NAMESPACE).build());
        var metadata = StandardExtensionElement.builder("file", METADATA)
                .addElement("media-type", image.getMimeType())
                .addElement("desc", description);
        if (image.getTitle() != null) metadata.addElement("name", image.getTitle());
        if (image.getFileSize() != null) metadata.addElement("size", image.getFileSize().toString());
        if (image.getImageWidth() != null && image.getImageHeight() != null) {
            metadata.addElement("width", image.getImageWidth().toString());
            metadata.addElement("height", image.getImageHeight().toString());
        }
        var source = StandardExtensionElement.builder("url-data", "http://jabber.org/protocol/url-data")
                .addAttribute("target", image.getFileUrl()).build();
        message.addExtension(StandardExtensionElement.builder("file-sharing", SHARING)
                .addAttribute("disposition", "inline")
                .addElement(metadata.build())
                .addElement(StandardExtensionElement.builder("sources", SHARING).addElement(source).build())
                .build());
        message.addExtension(StandardExtensionElement.builder("fallback", "urn:xmpp:fallback:0")
                .addAttribute("for", SHARING)
                .addElement(StandardExtensionElement.builder("body", "urn:xmpp:fallback:0").build())
                .build());
    }
}
