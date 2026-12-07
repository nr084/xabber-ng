package com.xabber.android.data.message;

import com.xabber.android.data.database.messagerealm.MessageItem;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

public class MessageReactionsTest {
    @Test
    public void directReactionCanTargetStoredPacketIdWithoutOriginalXml() {
        MessageItem input = new MessageItem();
        input.setPacketId("peer-message-id");
        input.setStanzaId("archive-row-id");

        assertEquals("peer-message-id", MessageReactions.targetId(input, false));
        assertFalse(MessageReactions.allowsStorage(input));
        assertNull(MessageReactions.targetId(input, true));
    }

    @Test
    public void localHistoryIdIsNotUsedAsAProtocolId() {
        MessageItem input = new MessageItem();
        input.setStanzaId("archive-row-id");

        assertNull(MessageReactions.targetId(input, false));
    }
}
