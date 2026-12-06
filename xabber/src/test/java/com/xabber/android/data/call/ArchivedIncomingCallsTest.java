package com.xabber.android.data.call;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.delay.packet.DelayInformation;
import org.jivesoftware.smackx.forward.packet.Forwarded;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;

import java.util.Date;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class ArchivedIncomingCallsTest {
    private static final String RECEIVER = "john@example.org";
    private static final String CALLER = "jane@example.org/phone";
    private static final String OTHER = "other@example.org/phone";
    private static final String SID = "qa-call";

    @Test
    public void mergesDuplicatesAndKeepsDifferentCallersSeparate() throws Exception {
        var proposal = call("propose", CALLER, RECEIVER);
        var other = call("propose", OTHER, RECEIVER);
        assertEquals(List.of(proposal), ArchivedIncomingCalls.activeCalls(JidCreate.from(RECEIVER),
                List.of(proposal, proposal, other, call("retract", OTHER, RECEIVER))));
    }

    @Test
    public void completedCallsAreIgnoredRegardlessOfResultOrder() throws Exception {
        var proposal = call("propose", CALLER, RECEIVER);
        assertTrue(ArchivedIncomingCalls.activeCalls(JidCreate.from(RECEIVER),
                List.of(call("retract", CALLER, RECEIVER), proposal)).isEmpty());
        assertTrue(ArchivedIncomingCalls.activeCalls(JidCreate.from(RECEIVER),
                List.of(proposal, call("proceed", RECEIVER + "/desktop", CALLER))).isEmpty());
    }

    @Test
    public void ignoresUndatedAndUnrelatedInvitations() throws Exception {
        var proposal = call("propose", CALLER, RECEIVER);
        assertTrue(ArchivedIncomingCalls.activeCalls(JidCreate.from(RECEIVER),
                List.of(new Forwarded<>(proposal.getForwardedStanza()),
                        call("propose", CALLER, OTHER))).isEmpty());
    }

    private static Forwarded<Message> call(String action, String from, String to) throws Exception {
        Message message = new Message();
        message.setFrom(JidCreate.from(from));
        message.setTo(JidCreate.from(to));
        message.setType(Message.Type.chat);
        var extension = StandardExtensionElement.builder(action, JingleInvitation.NAMESPACE).addAttribute("id", SID);
        if ("propose".equals(action)) {
            extension.addElement(StandardExtensionElement.builder("description", JingleInvitation.RTP)
                    .addAttribute("media", "audio").build());
        }
        message.addExtension(extension.build());
        return new Forwarded<>(new DelayInformation(new Date(1_800_000_000_000L)), message);
    }
}
