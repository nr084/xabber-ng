package com.xabber.android.data.message;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.util.PacketParserUtils;

public final class SpoilerMessage {
    public static final String NAMESPACE = "urn:xmpp:spoiler:0";
    private static final String ELEMENT = "spoiler";

    private SpoilerMessage() {}

    public static void register() {
        org.jivesoftware.smack.provider.ProviderManager.addExtensionProvider(ELEMENT, NAMESPACE,
                org.jivesoftware.smack.parsing.StandardExtensionElementProvider.INSTANCE);
    }

    public static StandardExtensionElement marker(String hint) {
        return StandardExtensionElement.builder(ELEMENT, NAMESPACE).setText(hint).build();
    }

    /** Null means an ordinary message; an empty string is a spoiler without a hint. */
    public static String hint(String xml) {
        if (xml == null || !xml.contains(NAMESPACE)) return null;
        try {
            if (PacketParserUtils.parseStanza(xml) instanceof Message message) {
                var extension = message.getExtension(ELEMENT, NAMESPACE);
                if (extension instanceof StandardExtensionElement spoiler) {
                    return spoiler.getText() == null ? "" : spoiler.getText();
                }
            }
        } catch (Exception malformed) {
            // Old or malformed local stanzas are not interpreted as spoiler metadata.
        }
        return null;
    }
}
