package com.xabber.android.data.call;

import com.xabber.xmpp.parse.XmlReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.provider.IQProvider;
import org.jivesoftware.smack.xml.XmlPullParser;
import org.jivesoftware.smack.xml.XmlPullParserException;
import org.webrtc.PeerConnection;

/** XEP-0215 services obtained from the authenticated account's XMPP domain. */
public final class ExternalIceServices extends IQ {
    public static final String NAMESPACE = "urn:xmpp:extdisco:2";
    private final List<PeerConnection.IceServer> servers = new ArrayList<>();

    public ExternalIceServices() { super("services", NAMESPACE); }

    public List<PeerConnection.IceServer> getServers() { return Collections.unmodifiableList(servers); }

    @Override protected IQChildElementXmlStringBuilder getIQChildElementBuilder(IQChildElementXmlStringBuilder xml) {
        xml.setEmptyElement();
        return xml;
    }

    public static List<PeerConnection.IceServer> discover(XMPPConnection connection)
            throws org.jivesoftware.smack.SmackException.NotConnectedException, InterruptedException,
            org.jivesoftware.smack.SmackException.NoResponseException, org.jivesoftware.smack.XMPPException.XMPPErrorException {
        ExternalIceServices request = new ExternalIceServices();
        request.setType(Type.get);
        request.setTo(connection.getXMPPServiceDomain());
        IQ result;
        try {
            result = connection.createStanzaCollectorAndSend(request).nextResultOrThrow();
        } catch (org.jivesoftware.smack.XMPPException.XMPPErrorException error) {
            switch (error.getStanzaError().getCondition()) {
                case service_unavailable:
                case feature_not_implemented:
                    return Collections.emptyList();
                default:
                    throw error;
            }
        }
        return result instanceof ExternalIceServices
                ? ((ExternalIceServices) result).getServers() : Collections.emptyList();
    }

    public static final class Provider extends IQProvider<ExternalIceServices> {
        @Override public ExternalIceServices parse(XmlPullParser xml, int depth, XmlEnvironment env)
                throws IOException, XmlPullParserException {
            ExternalIceServices result = new ExternalIceServices();
            while (XmlReader.nextChild(xml, depth)) {
                if ("service".equals(xml.getName()) && NAMESPACE.equals(xml.getNamespace())) {
                    PeerConnection.IceServer server = readService(xml);
                    if (server != null) result.servers.add(server);
                }
                XmlReader.skip(xml);
            }
            return result;
        }
    }

    private static PeerConnection.IceServer readService(XmlPullParser xml) {
        String type = xml.getAttributeValue("", "type");
        String host = xml.getAttributeValue("", "host");
        if (type == null || !type.matches("stun|turn|turns") || host == null || host.isEmpty()) return null;
        if (host.contains(":")) {
            if (!host.matches("[0-9a-fA-F:.]+")
                    || android.system.Os.inet_pton(android.system.OsConstants.AF_INET6, host) == null) return null;
            host = "[" + host + "]";
        } else if (!android.util.Patterns.DOMAIN_NAME.matcher(host).matches()
                && !host.matches("[a-zA-Z0-9][a-zA-Z0-9-]{0,62}")) return null;
        String uri = type + ":" + host;
        String port = xml.getAttributeValue("", "port");
        if (port != null) {
            if (!port.matches("[0-9]{1,5}") || Integer.parseInt(port) == 0 || Integer.parseInt(port) > 65535) return null;
            uri += ":" + port;
        }
        String transport = xml.getAttributeValue("", "transport");
        if (transport != null) {
            if (!transport.matches("udp|tcp") || ("stun".equals(type) && !"udp".equals(transport))
                    || ("turns".equals(type) && !"tcp".equals(transport))) return null;
            if (!"stun".equals(type)) uri += "?transport=" + transport;
        }
        PeerConnection.IceServer.Builder server = PeerConnection.IceServer.builder(uri);
        if (!"stun".equals(type)) {
            String expires = xml.getAttributeValue("", "expires");
            if (expires != null) {
                try {
                    if (!java.time.OffsetDateTime.parse(expires).toInstant().isAfter(java.time.Instant.now())) return null;
                } catch (java.time.format.DateTimeParseException invalidExpiration) {
                    return null;
                }
            }
            String username = xml.getAttributeValue("", "username");
            String password = xml.getAttributeValue("", "password");
            if (username == null || username.isEmpty() || password == null || password.isEmpty()) return null;
            server.setUsername(username).setPassword(password);
        }
        return server.createIceServer();
    }
}
