package com.xabber.android.data.call;

import java.util.UUID;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.hints.element.StoreHint;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.FullJid;
import org.jxmpp.jid.Jid;

/** XEP-0353 messages exchanged before either device starts the media session. */
public final class JingleInvitation {
    public static final String NAMESPACE = "urn:xmpp:jingle-message:0";
    public static final String RTP = "urn:xmpp:jingle:apps:rtp:1";

    private JingleInvitation() {}

    public static Message propose(EntityBareJid contact, boolean audio, boolean video) {
        if (!audio && !video) throw new IllegalArgumentException("Missing call media");
        StandardExtensionElement.Builder proposal = element("propose", UUID.randomUUID().toString());
        if (audio) proposal.addElement(description("audio"));
        if (video) proposal.addElement(description("video"));
        return message(contact, proposal);
    }

    public static Message ringing(FullJid initiator, String sessionId) {
        return message(initiator, element("ringing", sessionId));
    }

    public static Message proceed(FullJid initiator, String sessionId) {
        return message(initiator, element("proceed", sessionId));
    }

    public static Message retract(EntityBareJid contact, String sessionId) {
        return message(contact, element("retract", sessionId));
    }

    private static StandardExtensionElement description(String media) {
        return StandardExtensionElement.builder("description", RTP).addAttribute("media", media).build();
    }

    private static StandardExtensionElement.Builder element(String action, String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) throw new IllegalArgumentException("Missing call ID");
        return StandardExtensionElement.builder(action, NAMESPACE).addAttribute("id", sessionId);
    }

    private static Message message(Jid recipient, StandardExtensionElement.Builder action) {
        if (recipient == null) throw new IllegalArgumentException("Missing call recipient");
        Message message = new Message();
        message.setType(Message.Type.chat);
        message.setTo(recipient);
        message.addExtension(action.build());
        message.addExtension(StoreHint.INSTANCE);
        return message;
    }
}
