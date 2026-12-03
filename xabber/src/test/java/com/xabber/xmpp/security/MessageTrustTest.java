package com.xabber.xmpp.security;

import org.junit.Test;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smackx.carbons.packet.CarbonExtension;
import org.jxmpp.jid.Jid;
import org.jxmpp.jid.impl.JidCreate;
import static org.junit.Assert.*;

public class MessageTrustTest {
    private final Jid account = JidCreate.fromOrThrowUnchecked("alice@example.org/phone");
    private Message message(String from, String to) {
        Message message = new Message();
        message.setType(Message.Type.chat);
        if (from != null) message.setFrom(JidCreate.fromOrThrowUnchecked(from));
        if (to != null) message.setTo(JidCreate.fromOrThrowUnchecked(to));
        return message;
    }

    @Test public void acceptsServerCarbonFromOwnBareJid() {
        assertTrue(MessageTrust.isCarbonFor(account,
                message("alice@example.org", "alice@example.org/phone"),
                message("bob@example.net/tablet", "alice@example.org/laptop"),
                CarbonExtension.Direction.received));
    }

    @Test public void rejectsCarbonFromContactEvenWithPlausibleInnerMessage() {
        assertFalse(MessageTrust.isCarbonFor(account,
                message("mallory@example.net", "alice@example.org/phone"),
                message("bob@example.net", "alice@example.org"),
                CarbonExtension.Direction.received));
    }

    @Test public void rejectsOwnFullJidCarbonAndWrongDirection() {
        assertFalse(MessageTrust.isCarbonFor(account,
                message("alice@example.org/laptop", "alice@example.org"),
                message("alice@example.org/laptop", "bob@example.net"),
                CarbonExtension.Direction.sent));
        assertFalse(MessageTrust.isCarbonFor(account,
                message("alice@example.org", "alice@example.org"),
                message("mallory@example.net", "bob@example.net"),
                CarbonExtension.Direction.sent));
    }

    @Test public void rejectsAcknowledgementAddressedToAnotherAccount() {
        assertFalse(MessageTrust.isAcknowledgementFor(account,
                message("bob@example.net", "other@example.org")));
        assertFalse(MessageTrust.isAcknowledgementFor(account, message(null, "alice@example.org")));
        Message error = message("bob@example.net", "alice@example.org");
        error.setType(Message.Type.error);
        assertFalse(MessageTrust.isAcknowledgementFor(account, error));
    }

    @Test public void acceptsReceiptWithoutToFromAuthenticatedConnection() {
        assertTrue(MessageTrust.isAcknowledgementFor(account, message("bob@example.net/laptop", null)));
    }

    @Test public void rejectsForgedArchiveAndUnrelatedArchivedConversation() {
        Jid archive = account.asBareJid();
        assertFalse(MessageTrust.isArchiveResultFor(archive,
                message("mallory@example.net", "alice@example.org"),
                message("bob@example.net", "alice@example.org")));
        assertFalse(MessageTrust.isArchiveResultFor(archive,
                message("alice@example.org", "alice@example.org"),
                message("mallory@example.net", "bob@example.net")));
        assertTrue(MessageTrust.isArchiveResultFor(archive,
                message(null, "alice@example.org"),
                message("bob@example.net", "alice@example.org/laptop")));
    }
}
