package com.xabber.android.data.call;

import org.jivesoftware.smack.provider.ProviderManager;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.junit.Test;
import org.jxmpp.jid.impl.JidCreate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class JingleEnvelopeProviderTest {
    @Test public void convertsAudioVideoBundleInBothDirections() throws Exception {
        var sender = JidCreate.entityFullFrom("sender@example.test/phone");
        var receiver = JidCreate.entityFullFrom("receiver@example.test/tablet");
        String context = "v=0\na=ice-ufrag:test\na=ice-pwd:abcdefghijklmnopqrstuv\na=setup:actpass\n"
                + "a=fingerprint:sha-256 " + "AB:".repeat(31) + "AB\n";
        String media = "m=audio 9 UDP/TLS/RTP/SAVPF 0\na=mid:voice\na=rtcp-mux\n"
                + "m=video 9 UDP/TLS/RTP/SAVPF 96\na=mid:camera\na=rtpmap:96 VP8/90000\na=rtcp-mux\n"
                + "a=ssrc-group:FID 123 456\na=ssrc:123 cname:camera-source\na=ssrc:456 msid:stream camera\n";
        String grouping = "a=group:BUNDLE voice camera\n";
        var offer = JingleSessionOffer.initiate(sender, receiver, "session", context + grouping + media);
        var previous = ProviderManager.getIQProvider("jingle", Jingle.NAMESPACE);
        ProviderManager.addIQProvider("jingle", Jingle.NAMESPACE, new JingleEnvelopeProvider());
        try {
            var parsed = (Jingle) PacketParserUtils.parseStanza(offer.toXML().toString());
            assertEquals(2, parsed.getContents().size());
            String sdp = JingleRemoteDescription.decode(parsed).description;
            assertTrue(sdp.contains("a=group:BUNDLE voice camera\r\nm=audio"));
            assertTrue(sdp.contains("a=ssrc-group:FID 123 456\r\n"));
            assertTrue(sdp.contains("a=ssrc:123 cname:camera-source\r\n"));
            assertTrue(sdp.contains("a=ssrc:456 msid:stream camera\r\n"));
            assertThrows(IllegalArgumentException.class, () -> JingleSessionOffer.initiate(sender, receiver,
                    "session", context + "a=group:BUNDLE voice absent\n" + media));
        } finally {
            if (previous != null) ProviderManager.addIQProvider("jingle", Jingle.NAMESPACE, previous);
            else ProviderManager.removeIQProvider("jingle", Jingle.NAMESPACE);
        }
    }

    @Test public void groupReferencesAreNotParsedAsMediaContents() throws Exception {
        var previous = ProviderManager.getIQProvider("jingle", Jingle.NAMESPACE);
        ProviderManager.addIQProvider("jingle", Jingle.NAMESPACE, new JingleEnvelopeProvider());
        try {
            var stanza = (Jingle) PacketParserUtils.parseStanza("""
                    <iq type='set' id='offer' from='sender@example.test/phone' to='receiver@example.test/tablet'>
                      <jingle xmlns='urn:xmpp:jingle:1' action='session-initiate' sid='session'>
                        <group xmlns='urn:xmpp:jingle:apps:grouping:0' semantics='BUNDLE'>
                          <content name='audio'/>
                        </group>
                        <content creator='initiator' name='audio'>
                          <description xmlns='urn:xmpp:jingle:apps:rtp:1' media='audio'/>
                        </content>
                      </jingle>
                    </iq>
                    """);
            assertEquals("audio", stanza.getSoleContentOrThrow().getName());
            assertNotNull(stanza.getExtension("group", JingleGrouping.NAMESPACE));
        } finally {
            if (previous != null) ProviderManager.addIQProvider("jingle", Jingle.NAMESPACE, previous);
            else ProviderManager.removeIQProvider("jingle", Jingle.NAMESPACE);
        }
    }
}
