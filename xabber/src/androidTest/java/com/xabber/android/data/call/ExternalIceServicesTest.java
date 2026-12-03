package com.xabber.android.data.call;

import java.util.List;
import org.jivesoftware.smack.provider.ProviderManager;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.junit.Test;
import org.webrtc.PeerConnection;
import static org.junit.Assert.*;

public class ExternalIceServicesTest {
    @Test public void decodesProviderServicesForWebRtc() throws Exception {
        ProviderManager.addIQProvider("services", ExternalIceServices.NAMESPACE, new ExternalIceServices.Provider());
        ExternalIceServices reply = PacketParserUtils.parseStanza("<iq type='result' id='qa'><services xmlns='urn:xmpp:extdisco:2'>"
                + "<service type='stun' host='stun.example.org' port='3478' transport='udp'/>"
                + "<service type='turn' host='old.example.org' expires='2000-01-01T00:00:00Z' username='example' password='test-only'/>"
                + "<service type='turn' host='invalid.example.org' expires='unknown' username='example' password='test-only'/>"
                + "<service type='turns' host='2001:db8::1' port='5349' transport='tcp' expires='2999-01-01T00:00:00+02:00' username='example' password='test-only'/>"
                + "<service type='turn' host='missing.example.org'/><service type='ftp' host='example.org'/>"
                + "</services></iq>");
        List<PeerConnection.IceServer> servers = reply.getServers();
        assertEquals(2, servers.size());
        assertEquals("stun:stun.example.org:3478", servers.get(0).urls.get(0));
        assertEquals("turns:[2001:db8::1]:5349?transport=tcp", servers.get(1).urls.get(0));
        assertEquals("example", servers.get(1).username);
        assertEquals("test-only", servers.get(1).password);
    }
}
