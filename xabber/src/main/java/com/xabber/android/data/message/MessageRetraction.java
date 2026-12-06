package com.xabber.android.data.message;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jxmpp.jid.EntityBareJid;

/** Sender and room validation for XEP-0424 and XEP-0425 events. */
public final class MessageRetraction {
    public static final String RETRACT = "urn:xmpp:message-retract:1";
    public static final String MODERATE = "urn:xmpp:message-moderate:1";

    private MessageRetraction() {}

    public static Message build(Message original) {
        if (original.getTo() == null || original.getType() != Message.Type.chat
                || original.getStanzaId() == null || original.getStanzaId().isEmpty()) {
            throw new IllegalArgumentException("Expected a private message with a stable sender ID");
        }
        Message request = new Message(original.getTo());
        request.setType(Message.Type.chat);
        request.setStanzaId(java.util.UUID.randomUUID().toString());
        if (original.getThread() != null) request.setThread(original.getThread());
        request.addExtension(StandardExtensionElement.builder("retract", RETRACT)
                .addAttribute("id", original.getStanzaId()).build());
        request.addExtension(org.jivesoftware.smackx.hints.element.StoreHint.INSTANCE);
        return request;
    }

    public static org.jivesoftware.smack.packet.IQ moderate(EntityBareJid room, String roomId) {
        if (room == null || roomId == null || roomId.isEmpty()) throw new IllegalArgumentException("Missing room ID");
        var request = new org.jivesoftware.smack.packet.IQ("moderate", MODERATE) {
            @Override
            protected IQChildElementXmlStringBuilder getIQChildElementBuilder(IQChildElementXmlStringBuilder xml) {
                xml.attribute("id", roomId).rightAngleBracket();
                xml.append(StandardExtensionElement.builder("retract", RETRACT).build().toXML());
                return xml;
            }
        };
        request.setTo(room);
        request.setType(org.jivesoftware.smack.packet.IQ.Type.set);
        return request;
    }

    private static StandardExtensionElement action(Message message) {
        var actions = message.getExtensions("retract", RETRACT);
        if (actions.size() != 1 || !(actions.get(0) instanceof StandardExtensionElement)) return null;
        return (StandardExtensionElement) actions.get(0);
    }

    public static String targetId(Message message) {
        var action = action(message);
        if (action == null) return null;
        var id = action.getAttributeValue("id");
        return id == null || id.isEmpty() ? null : id;
    }

    public static boolean matchesPrivateMessage(Message request, Message original) {
        var action = action(request);
        return action != null && action.getFirstElement("moderated", MODERATE) == null
                && (request.getType() == Message.Type.chat || request.getType() == Message.Type.normal)
                && original.getType() == Message.Type.chat
                && request.getFrom() != null && request.getFrom().isEntityJid() && original.getFrom() != null
                && request.getFrom().asBareJid().equals(original.getFrom().asBareJid())
                && original.getStanzaId() != null && original.getStanzaId().equals(action.getAttributeValue("id"));
    }

    public static boolean matchesRoomModeration(Message request, Message original, EntityBareJid room) {
        var action = action(request);
        if (action == null || action.getFirstElement("moderated", MODERATE) == null
                || !room.equals(request.getFrom()) || request.getType() != Message.Type.groupchat
                || original.getType() != Message.Type.groupchat || original.getFrom() == null
                || !room.equals(original.getFrom().asBareJid())) return false;
        String id = com.xabber.xmpp.sid.UniqStanzaHelper.getStanzaId(original);
        return id != null && !id.isEmpty() && id.equals(action.getAttributeValue("id"));
    }
}
