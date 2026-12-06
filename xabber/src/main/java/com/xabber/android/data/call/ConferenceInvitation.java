package com.xabber.android.data.call;

import java.net.URI;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.hints.element.StoreHint;
import org.jxmpp.jid.EntityBareJid;

/** XEP-0482 invitation offering an external HTTPS conference. */
public final class ConferenceInvitation {
    public static final String NAMESPACE = "urn:xmpp:call-invites:0";

    private ConferenceInvitation() {}

    public static Message create(EntityBareJid room, URI conference, boolean video) {
        if (room == null || !isConferenceAddress(conference)) {
            throw new IllegalArgumentException("Expected a room and an HTTPS conference address");
        }
        Message message = new Message();
        message.setTo(room);
        message.setType(Message.Type.groupchat);
        message.addExtension(StandardExtensionElement.builder("invite", NAMESPACE)
                .addAttribute("video", Boolean.toString(video))
                .addElement(StandardExtensionElement.builder("external", NAMESPACE)
                        .addAttribute("uri", conference.toASCIIString()).build())
                .build());
        message.addExtension(StoreHint.INSTANCE);
        return message;
    }

    public static URI conferenceAddress(Message message) {
        if (message.getType() != Message.Type.groupchat) return null;
        if (!(message.getExtension("invite", NAMESPACE) instanceof StandardExtensionElement)) return null;
        StandardExtensionElement invite = (StandardExtensionElement) message.getExtension("invite", NAMESPACE);
        for (StandardExtensionElement element : invite.getElements()) {
            if (!"external".equals(element.getElementName()) || !NAMESPACE.equals(element.getNamespace())) continue;
            String value = element.getAttributeValue("uri");
            if (value == null) continue;
            try {
                URI candidate = URI.create(value);
                if (isConferenceAddress(candidate)) return candidate;
            } catch (IllegalArgumentException ignored) {
                // Another entry may offer a valid conference address.
            }
        }
        return null;
    }

    public static String displayText(Message message) {
        URI address = conferenceAddress(message);
        if (address == null) return null;
        return com.xabber.android.data.Application.getInstance().getString(
                com.xabber.android.R.string.ng_conference_invitation, address.toASCIIString());
    }

    public static Message accept(Message invitation) {
        URI address = conferenceAddress(invitation);
        if (address == null) throw new IllegalArgumentException("No HTTPS conference to accept");
        return reply(invitation, "accept", StandardExtensionElement.builder("external", NAMESPACE)
                .addAttribute("uri", address.toASCIIString()).build());
    }

    public static Message left(Message invitation) {
        return reply(invitation, "left", null);
    }

    private static Message reply(Message invitation, String action, StandardExtensionElement method) {
        String id = com.xabber.xmpp.sid.UniqStanzaHelper.getStanzaId(invitation);
        if (id == null || id.isEmpty() || conferenceAddress(invitation) == null) {
            throw new IllegalArgumentException("Expected a conference invitation with a room-assigned ID");
        }
        Message response = new Message();
        response.setTo(invitation.getFrom().asBareJid());
        response.setType(Message.Type.groupchat);
        StandardExtensionElement.Builder element = StandardExtensionElement.builder(action, NAMESPACE)
                .addAttribute("id", id);
        if (method != null) element.addElement(method);
        response.addExtension(element.build());
        return response;
    }

    private static boolean isConferenceAddress(URI uri) {
        return uri != null && "https".equalsIgnoreCase(uri.getScheme())
                && uri.getHost() != null && uri.getRawUserInfo() == null;
    }
}
