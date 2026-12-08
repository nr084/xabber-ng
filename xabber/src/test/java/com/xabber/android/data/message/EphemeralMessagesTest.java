package com.xabber.android.data.message;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class EphemeralMessagesTest {
    @Test
    public void timerSurvivesSerializingAndParsingTheStanza() throws Exception {
        Message sent = new Message();
        sent.setType(Message.Type.chat);
        sent.setBody("Hello");
        EphemeralMessages.addTimer(sent, 300);
        Message received = PacketParserUtils.parseStanza(sent.toXML().toString());
        assertEquals(300, EphemeralMessages.readTimer(received));
    }

    @Test
    public void ignoresTimersOutsideUnsignedIntRangeAndBodylessMessages() {
        Message message = new Message();
        message.setType(Message.Type.chat);
        EphemeralMessages.addTimer(message, 4_294_967_296L);
        assertEquals(0, EphemeralMessages.readTimer(message));
        message.setBody("Hello");
        assertEquals(0, EphemeralMessages.readTimer(message));
    }
}
