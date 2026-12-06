package com.xabber.android.data.call;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.jingle.element.*;
import org.webrtc.SessionDescription;

public final class JingleRemoteDescription {
    private JingleRemoteDescription() {}

    public static SessionDescription decode(Jingle iq) {
        boolean offer = iq.getAction() == JingleAction.session_initiate;
        if (!offer && iq.getAction() != JingleAction.session_accept)
            throw new IllegalArgumentException("Expected a Jingle offer or answer");
        String header = "v=0\r\no=- 1 1 IN IP4 0.0.0.0\r\ns=-\r\nt=0 0\r\n";
        StringBuilder sdp = new StringBuilder();
        Set<String> mids = new HashSet<>();
        for (JingleContent content : iq.getContents()) {
            String mid = content.getName();
            if (mid == null || !mid.matches("[A-Za-z0-9._-]{1,128}") || !mids.add(mid))
                throw new IllegalArgumentException("Invalid media ID");
            appendMedia(sdp, content, offer);
        }
        if (mids.isEmpty()) throw new IllegalArgumentException("Missing media sections");
        return new SessionDescription(offer ? SessionDescription.Type.OFFER : SessionDescription.Type.ANSWER, header + JingleGrouping.toSdp(iq, mids) + sdp);
    }

    private static void appendMedia(StringBuilder sdp, JingleContent content, boolean offer) {
        if (!(content.getDescription() instanceof UnknownJingleContentDescription)
                || !(content.getTransport() instanceof UnknownJingleContentTransport))
            throw new IllegalArgumentException("Unsupported media transport");
        StandardExtensionElement description = ((UnknownJingleContentDescription)content.getDescription()).getStandardExtensionElement();
        StandardExtensionElement transport = ((UnknownJingleContentTransport)content.getTransport()).getStandardExtensionElement();
        String media = description.getAttributeValue("media");
        if (!JingleInvitation.RTP.equals(description.getNamespace()) || !JingleIceCandidate.NAMESPACE.equals(transport.getNamespace())
                || !("audio".equals(media) || "video".equals(media))) throw new IllegalArgumentException("Unsupported media");
        String ufrag = transport.getAttributeValue("ufrag");
        String password = transport.getAttributeValue("pwd");
        if (ufrag == null || !ufrag.matches("[A-Za-z0-9+/]{4,256}") || password == null
                || !password.matches("[A-Za-z0-9+/]{22,256}")) throw new IllegalArgumentException("Invalid ICE credentials");
        StandardExtensionElement fingerprint = transport.getFirstElement("fingerprint", JingleFingerprint.NAMESPACE);
        JingleFingerprint fp = JingleFingerprint.fromElement(fingerprint);
        if (fp == null) throw new IllegalArgumentException("Missing DTLS fingerprint");
        if (!offer && "actpass".equals(fingerprint.getAttributeValue("setup")))
            throw new IllegalArgumentException("Unresolved DTLS role in remote answer");
        List<String> ids = new ArrayList<>();
        StringBuilder attributes = new StringBuilder();
        for (StandardExtensionElement child : description.getElements()) {
            String codec = JingleRtpPayload.toSdp(child);
            if (codec == null) continue;
            String id = child.getAttributeValue("id");
            if (ids.contains(id)) throw new IllegalArgumentException("Duplicate RTP payload");
            ids.add(id);
            attributes.append(codec);
        }
        if (ids.isEmpty()) throw new IllegalArgumentException("Missing RTP payload");
        sdp.append("m=").append(media).append(" 9 UDP/TLS/RTP/SAVPF ").append(String.join(" ", ids))
                .append("\r\nc=IN IP4 0.0.0.0\r\na=mid:").append(content.getName()).append("\r\n")
                .append("a=ice-ufrag:").append(ufrag).append("\r\na=ice-pwd:").append(password).append("\r\n")
                .append(fp.toSdp()).append(attributes);
        if (description.getFirstElement("rtcp-mux", JingleInvitation.RTP) != null) sdp.append("a=rtcp-mux\r\n");
        JingleContent.Senders senders = content.getSenders();
        if (senders == null || senders == JingleContent.Senders.both) sdp.append("a=sendrecv\r\n");
        else if (senders == JingleContent.Senders.none) sdp.append("a=inactive\r\n");
        else sdp.append((senders == JingleContent.Senders.initiator) == offer ? "a=sendonly\r\n" : "a=recvonly\r\n");
        JingleRtpSources.appendSdp(description, sdp);
        for (StandardExtensionElement child : transport.getElements()) {
            String candidate = JingleIceCandidate.toSdp(child);
            if (candidate != null) sdp.append("a=").append(candidate).append("\r\n");
        }
    }
}
