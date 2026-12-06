package com.xabber.android.data.call;

import java.util.UUID;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.delay.packet.DelayInformation;
import org.jivesoftware.smackx.hints.element.StoreHint;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.FullJid;
import org.jxmpp.jid.Jid;

/** XEP-0353 messages exchanged before either device starts the media session. */
public final class JingleInvitation {
    public static final String NAMESPACE = "urn:xmpp:jingle-message:0";
    public static final String RTP = "urn:xmpp:jingle:apps:rtp:1";
    static final long RING_TIMEOUT_MS = 60_000;
    private static final long ALLOWED_CLOCK_SKEW_MS = 5_000;

    private JingleInvitation() {}

    public static final class Incoming {
        public final FullJid caller;
        public final String sessionId;
        public final boolean audio;
        public final boolean video;

        private Incoming(FullJid caller, String sessionId, boolean audio, boolean video) {
            this.caller = caller;
            this.sessionId = sessionId;
            this.audio = audio;
            this.video = video;
        }
    }

    public static Incoming incoming(Message message) {
        if (message.getType() != Message.Type.chat || message.getFrom() == null
                || !message.getFrom().isEntityFullJid()) return null;
        ExtensionElement extension = message.getExtension("propose", NAMESPACE);
        if (!(extension instanceof StandardExtensionElement)) return null;
        StandardExtensionElement proposal = (StandardExtensionElement) extension;
        String id = proposal.getAttributeValue("id");
        if (id == null || id.trim().isEmpty()) return null;
        boolean audio = false;
        boolean video = false;
        for (StandardExtensionElement description : proposal.getElements()) {
            if (!"description".equals(description.getElementName()) || !RTP.equals(description.getNamespace())) continue;
            String media = description.getAttributeValue("media");
            audio |= "audio".equals(media);
            video |= "video".equals(media);
        }
        return audio || video ? new Incoming(message.getFrom().asEntityFullJidIfPossible(), id, audio, video) : null;
    }

    static long remainingRingTime(Message message, long now) {
        ExtensionElement delay = message.getExtension("delay", "urn:xmpp:delay");
        if (delay == null) delay = message.getExtension("x", "jabber:x:delay");
        if (delay == null) return RING_TIMEOUT_MS;
        if (!(delay instanceof DelayInformation)) return 0;
        return remainingRingTime(((DelayInformation) delay).getStamp(), now);
    }

    static long remainingRingTime(java.util.Date delayedAt, long now) {
        if (delayedAt == null || delayedAt.getTime() < now - RING_TIMEOUT_MS
                || delayedAt.getTime() > now + ALLOWED_CLOCK_SKEW_MS) return 0;
        return RING_TIMEOUT_MS - Math.max(0, now - delayedAt.getTime());
    }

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

    public static Message reject(FullJid initiator, String sessionId) {
        return message(initiator, element("reject", sessionId).addElement(reason("busy")));
    }

    public static Message retract(EntityBareJid contact, String sessionId) {
        return message(contact, element("retract", sessionId).addElement(reason("cancel")));
    }

    public static Message finish(FullJid responder, String sessionId) {
        return message(responder, element("finish", sessionId).addElement(reason("cancel")));
    }

    private static StandardExtensionElement reason(String condition) {
        String namespace = "urn:xmpp:jingle:1";
        return StandardExtensionElement.builder("reason", namespace)
                .addElement(StandardExtensionElement.builder(condition, namespace).build()).build();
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
