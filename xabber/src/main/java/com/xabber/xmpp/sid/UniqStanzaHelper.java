package com.xabber.xmpp.sid;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smackx.sid.element.OriginIdElement;
import org.jivesoftware.smackx.sid.element.StanzaIdElement;

/** XEP-0359 IDs: sender origin-id and server-assigned IDs have distinct trust scopes. */
public final class UniqStanzaHelper {
    private UniqStanzaHelper() { }

    public static String getStanzaId(Message message) {
        // Without an account/archive context, only a room's own SID is a usable
        // server identity. Never trust an arbitrary first <stanza-id by='...'>.
        if (message.getType() != Message.Type.groupchat || message.getFrom() == null) return null;
        String room = message.getFrom().asBareJid().toString();
        for (ExtensionElement extension : message.getExtensions(StanzaIdElement.ELEMENT, StanzaIdElement.NAMESPACE)) {
            if (extension instanceof StanzaIdElement) {
                StanzaIdElement sid = (StanzaIdElement) extension;
                if (room.equals(sid.getBy())) return sid.getId();
            }
        }
        return null;
    }

    public static String getOriginId(Message message) {
        OriginIdElement origin = OriginIdElement.getOriginId(message);
        return origin == null ? null : origin.getId();
    }
}
