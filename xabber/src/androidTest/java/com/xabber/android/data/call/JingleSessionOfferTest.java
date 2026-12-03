package com.xabber.android.data.call;

import java.util.Collections;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.jingle.element.*;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import static org.junit.Assert.*;

public class JingleSessionOfferTest {
    @Test public void advertisesStaticAudioInPreferenceOrderWithoutRtpmap() throws Exception {
        String sdp = "v=0\r\na=ice-ufrag:abcd\r\na=ice-pwd:0123456789012345678901\r\na=setup:actpass\r\na=fingerprint:sha-256 "
                + String.join(":", Collections.nCopies(32, "AC"))
                + "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 8 96 0\r\na=mid:0\r\n";
        Jingle offer = JingleSessionOffer.initiate(JidCreate.entityFullFrom("john@example.org/android"),
                JidCreate.entityFullFrom("jane@example.org/phone"), "qa-call", sdp);
        String decoded = JingleRemoteDescription.decode(PacketParserUtils.parseStanza(offer.toXML().toString())).description;
        assertTrue(decoded.contains("m=audio 9 UDP/TLS/RTP/SAVPF 8 0\r\n"));
        assertTrue(decoded.contains("a=rtpmap:8 PCMA/8000\r\n"));
        assertTrue(decoded.contains("a=rtpmap:0 PCMU/8000\r\n"));
    }
    @Test public void mediaCanOverrideInactiveSession() throws Exception {
        String sdp = "v=0\r\na=inactive\r\na=ice-ufrag:abcd\r\na=ice-pwd:0123456789012345678901\r\na=setup:actpass\r\na=fingerprint:sha-256 "
                + String.join(":", Collections.nCopies(32, "AC"))
                + "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=mid:0\r\na=rtpmap:111 opus/48000/2\r\n"
                + "m=video 9 UDP/TLS/RTP/SAVPF 96\r\na=mid:1\r\na=rtpmap:96 VP8/90000\r\na=sendrecv\r\n";
        Jingle offer = JingleSessionOffer.initiate(JidCreate.entityFullFrom("john@example.org/android"),
                JidCreate.entityFullFrom("jane@example.org/phone"), "qa-call", sdp);
        assertEquals(JingleContent.Senders.none, offer.getContents().get(0).getSenders());
        assertEquals(JingleContent.Senders.both, offer.getContents().get(1).getSenders());
    }
    @Test public void answerMapsMediaDirectionFromRespondersPerspective() throws Exception {
        String sdp = "v=0\r\na=ice-ufrag:abcd\r\na=ice-pwd:0123456789012345678901\r\na=setup:active\r\na=fingerprint:sha-256 "
                + String.join(":", Collections.nCopies(32, "AC"))
                + "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=mid:0\r\na=rtpmap:111 opus/48000/2\r\na=sendonly\r\n"
                + "m=video 9 UDP/TLS/RTP/SAVPF 96\r\na=mid:1\r\na=rtpmap:96 VP8/90000\r\na=recvonly\r\n";
        Jingle answer = JingleSessionOffer.accept(JidCreate.entityFullFrom("jane@example.org/phone"),
                JidCreate.entityFullFrom("john@example.org/android"), "qa-call", sdp);
        Jingle parsed = PacketParserUtils.parseStanza(answer.toXML().toString());
        assertEquals(JingleAction.session_accept, parsed.getAction());
        assertEquals("jane@example.org/phone", parsed.getResponder().toString());
        assertEquals(parsed.getTo(), parsed.getInitiator());
        assertEquals(JingleContent.Senders.responder, parsed.getContents().get(0).getSenders());
        assertEquals(JingleContent.Senders.initiator, parsed.getContents().get(1).getSenders());
        org.webrtc.SessionDescription remote = JingleRemoteDescription.decode(parsed);
        assertEquals(org.webrtc.SessionDescription.Type.ANSWER, remote.type);
        assertTrue(remote.description.contains("a=rtpmap:111 opus/48000/2\r\na=sendonly\r\n"));
        assertTrue(remote.description.contains("a=rtpmap:96 VP8/90000\r\na=recvonly\r\n"));
    }
    @Test(expected = IllegalArgumentException.class)
    public void remoteAnswerMustSelectDtlsRole() throws Exception {
        String sdp = "v=0\r\na=ice-ufrag:abcd\r\na=ice-pwd:0123456789012345678901\r\na=setup:active\r\na=fingerprint:sha-256 "
                + String.join(":", Collections.nCopies(32, "AC"))
                + "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 0\r\na=mid:0\r\n";
        Jingle answer = JingleSessionOffer.accept(JidCreate.entityFullFrom("b@example.org/phone"),
                JidCreate.entityFullFrom("a@example.org/android"), "qa-call", sdp);
        String invalid = answer.toXML().toString().replace("active", "actpass");
        JingleRemoteDescription.decode(PacketParserUtils.parseStanza(invalid));
    }

    @Test public void twoMediaOfferSurvivesXmppSerialization() throws Exception {
        String sdp = "v=0\r\na=ice-ufrag:abcd\r\na=ice-pwd:0123456789012345678901\r\na=setup:actpass\r\na=fingerprint:sha-256 "
                + String.join(":", Collections.nCopies(32, "AC"))
                + "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=mid:0\r\na=rtpmap:111 opus/48000/2\r\na=rtcp-mux\r\n"
                + "m=video 9 UDP/TLS/RTP/SAVPF 96\r\na=mid:1\r\na=rtpmap:96 VP8/90000\r\na=recvonly\r\n";
        Jingle sent = JingleSessionOffer.initiate(JidCreate.entityFullFrom("john@example.org/android"),
                JidCreate.entityFullFrom("jane@example.org/phone"), "qa-call", sdp);
        Jingle parsed = PacketParserUtils.parseStanza(sent.toXML().toString());
        assertEquals(JingleAction.session_initiate, parsed.getAction());
        assertEquals("qa-call", parsed.getSid());
        org.webrtc.SessionDescription remote = JingleRemoteDescription.decode(parsed);
        assertEquals(org.webrtc.SessionDescription.Type.OFFER, remote.type);
        assertTrue(remote.description.contains("a=rtcp-mux\r\n"));
        assertEquals(2, parsed.getContents().size());
        JingleContent video = parsed.getContents().get(1);
        assertEquals("1", video.getName());
        assertEquals(JingleContent.Senders.responder, video.getSenders());
        assertEquals("VP8", ((UnknownJingleContentDescription)video.getDescription()).getStandardExtensionElement()
                .getFirstElement("payload-type", JingleInvitation.RTP).getAttributeValue("name"));
        assertEquals("actpass", ((UnknownJingleContentTransport)video.getTransport()).getStandardExtensionElement()
                .getFirstElement("fingerprint", JingleFingerprint.NAMESPACE).getAttributeValue("setup"));
    }
}
