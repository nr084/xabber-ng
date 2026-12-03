package com.xabber.xmpp.security;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smackx.carbons.packet.CarbonExtension;
import org.jxmpp.jid.Jid;

/** Authentication boundaries for envelopes that can alter persisted chat state. */
public final class MessageTrust {
    private MessageTrust() { }

    public static boolean isAcknowledgementFor(Jid account, Message message) {
        if (account == null || message == null || message.getFrom() == null
                || !message.getFrom().isEntityJid()) return false;
        if (message.getType() != Message.Type.normal && message.getType() != Message.Type.chat) return false;
        return message.getTo() == null || message.getTo().asBareJid().equals(account.asBareJid());
    }

    public static boolean isCarbonFor(Jid account, Message wrapper, Message forwarded,
                                      CarbonExtension.Direction direction) {
        if (account == null || wrapper == null || forwarded == null || direction == null
                || wrapper.getFrom() == null
                || !wrapper.getFrom().equals(account.asBareJid())) return false;
        if (forwarded.getFrom() == null || forwarded.getTo() == null
                || !forwarded.getFrom().isEntityJid() || !forwarded.getTo().isEntityJid()) return false;
        if (forwarded.getType() != Message.Type.normal && forwarded.getType() != Message.Type.chat) return false;
        if (wrapper.getTo() != null && !wrapper.getTo().asBareJid().equals(account.asBareJid())) return false;
        Jid localEndpoint = direction == CarbonExtension.Direction.sent ? forwarded.getFrom() : forwarded.getTo();
        return localEndpoint != null && localEndpoint.asBareJid().equals(account.asBareJid());
    }

    public static boolean isArchiveResultFor(Jid archive, Message wrapper, Message forwarded) {
        if (archive == null || wrapper == null || forwarded == null) return false;
        if (wrapper.getFrom() != null && !wrapper.getFrom().equals(archive)) return false;
        if (wrapper.getTo() != null && !wrapper.getTo().asBareJid().equals(archive.asBareJid())) return false;
        return forwarded.getFrom() != null && forwarded.getTo() != null
                && (forwarded.getFrom().asBareJid().equals(archive)
                || forwarded.getTo().asBareJid().equals(archive));
    }
}
