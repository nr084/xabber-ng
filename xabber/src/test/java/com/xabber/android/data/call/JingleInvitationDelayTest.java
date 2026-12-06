package com.xabber.android.data.call;

import java.util.Date;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.delay.packet.DelayInformation;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class JingleInvitationDelayTest {
    private static final long NOW = 1_800_000_000_000L;

    @Test public void liveAndFreshOfflineCallsCanRing() {
        assertEquals(60_000L, JingleInvitation.remainingRingTime(new Message(), NOW));
        assertEquals(57_000L, JingleInvitation.remainingRingTime(delayedBy(3_000), NOW));
        assertEquals(60_000L, JingleInvitation.remainingRingTime(delayedBy(-2_000), NOW));
    }

    @Test public void expiredOrUndatedProposalsCannotRing() {
        assertEquals(0L, JingleInvitation.remainingRingTime(delayedBy(60_000), NOW));
        assertEquals(0L, JingleInvitation.remainingRingTime(delayedBy(-6_000), NOW));
        Message malformed = new Message();
        malformed.addExtension(StandardExtensionElement.builder("delay", "urn:xmpp:delay").build());
        assertEquals(0L, JingleInvitation.remainingRingTime(malformed, NOW));
    }

    private static Message delayedBy(long age) {
        Message message = new Message();
        message.addExtension(new DelayInformation(new Date(NOW - age)));
        return message;
    }
}
