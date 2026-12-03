package com.xabber.android.data.call;

import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.jingle.element.*;
import org.jxmpp.jid.FullJid;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import org.webrtc.IceCandidate;
import static org.junit.Assert.*;

public class JingleIceTransportTest {
    @Test public void remoteCandidatesAreBoundToDeviceSessionMediaAndCredentials() throws Exception {
        FullJid peer = JidCreate.entityFullFrom("jane@example.org/phone");
        String sdp = "candidate:1 1 udp 2130706431 192.0.2.3 5599 typ host generation 0";
        JingleContent.Creator creator = JingleContent.Creator.initiator;
        String password = "0123456789012345678901";
        Jingle iq = JingleIceTransport.transportInfo(JidCreate.entityFullFrom("john@example.org/android"),
                "call-1", creator, new IceCandidate("video", 1, sdp), "abcd", password);
        iq.setFrom(peer);
        Jingle received = PacketParserUtils.parseStanza(iq.toXML().toString());
        IceCandidate decoded = JingleIceTransport.remoteCandidates(received, peer, "call-1", creator,
                "video", 1, "abcd", password).get(0);
        assertEquals(sdp, decoded.sdp);
        assertEquals("video", decoded.sdpMid);
        assertEquals(1, decoded.sdpMLineIndex);
        assertTrue(JingleIceTransport.remoteCandidates(received, JidCreate.entityFullFrom("jane@example.org/pc"),
                "call-1", creator, "video", 1, "abcd", password).isEmpty());
        assertTrue(JingleIceTransport.remoteCandidates(received, peer, "call-2", creator, "video", 1, "abcd", password).isEmpty());
        assertTrue(JingleIceTransport.remoteCandidates(received, peer, "call-1", creator, "audio", 0, "abcd", password).isEmpty());
        assertTrue(JingleIceTransport.remoteCandidates(received, peer, "call-1", creator, "video", 1, "old1", password).isEmpty());
    }
    @Test public void serializedCandidateTargetsNegotiatedMediaSection() throws Exception {
        FullJid peer = JidCreate.entityFullFrom("jane@example.org/phone");
        String sdp = "candidate:1 1 udp 2130706431 192.0.2.3 5599 typ host generation 0";
        Jingle sent = JingleIceTransport.transportInfo(peer, "call-1", JingleContent.Creator.initiator,
                new IceCandidate("audio", 0, sdp), "abcd", "0123456789012345678901");
        Jingle parsed = PacketParserUtils.parseStanza(sent.toXML().toString());
        assertEquals(peer, parsed.getTo());
        assertEquals(IQ.Type.set, parsed.getType());
        assertEquals("call-1", parsed.getSid());
        assertEquals(JingleAction.transport_info, parsed.getAction());
        JingleContent content = parsed.getContents().get(0);
        assertEquals("audio", content.getName());
        assertEquals(JingleContent.Creator.initiator, content.getCreator());
        StandardExtensionElement transport = ((UnknownJingleContentTransport) content.getTransport()).getStandardExtensionElement();
        assertEquals("abcd", transport.getAttributeValue("ufrag"));
        assertEquals("0123456789012345678901", transport.getAttributeValue("pwd"));
        assertEquals(sdp, JingleIceCandidate.toSdp(transport.getFirstElement("candidate", JingleIceCandidate.NAMESPACE)));
    }
}
