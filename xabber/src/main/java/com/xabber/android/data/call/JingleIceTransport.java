package com.xabber.android.data.call;

import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleAction;
import org.jivesoftware.smackx.jingle.element.JingleContent;
import org.jivesoftware.smackx.jingle.element.UnknownJingleContentTransport;
import org.jxmpp.jid.FullJid;
import org.webrtc.IceCandidate;

public final class JingleIceTransport {
    private JingleIceTransport() {}

    /** Extract candidates for one negotiated remote media section and ICE generation. */
    public static List<IceCandidate> remoteCandidates(Jingle iq, FullJid peer, String sessionId,
            JingleContent.Creator creator, String mid, int lineIndex, String ufrag, String password) {
        List<IceCandidate> candidates = new ArrayList<>();
        if (iq == null || iq.getType() != IQ.Type.set || iq.getAction() != JingleAction.transport_info
                || peer == null || !peer.equals(iq.getFrom()) || sessionId == null || !sessionId.equals(iq.getSid())
                || mid == null || creator == null || lineIndex < 0 || ufrag == null || ufrag.isEmpty()
                || password == null || password.isEmpty()) return candidates;
        for (JingleContent content : iq.getContents()) {
            if (creator != content.getCreator() || !mid.equals(content.getName())
                    || !(content.getTransport() instanceof UnknownJingleContentTransport)) continue;
            StandardExtensionElement transport =
                    ((UnknownJingleContentTransport) content.getTransport()).getStandardExtensionElement();
            if (!JingleIceCandidate.NAMESPACE.equals(transport.getNamespace())
                    || !ufrag.equals(transport.getAttributeValue("ufrag"))
                    || !password.equals(transport.getAttributeValue("pwd"))) continue;
            for (StandardExtensionElement child : transport.getElements()) {
                String sdp = JingleIceCandidate.toSdp(child);
                if (sdp != null) candidates.add(new IceCandidate(mid, lineIndex, sdp));
            }
        }
        return candidates;
    }

    /** The caller supplies the ICE credentials for the candidate's media section. */
    public static Jingle transportInfo(FullJid peer, String sessionId, JingleContent.Creator creator,
                                       IceCandidate ice, String ufrag, String password) {
        if (peer == null || sessionId == null || sessionId.isEmpty() || creator == null
                || ice == null || ice.sdpMid == null || ice.sdpMid.isEmpty()
                || ufrag == null || ufrag.isEmpty() || password == null || password.isEmpty())
            throw new IllegalArgumentException("Incomplete Jingle transport information");
        StandardExtensionElement candidate = JingleIceCandidate.fromSdp(ice.sdp);
        if (candidate == null) return null;
        StandardExtensionElement transport = StandardExtensionElement.builder("transport", JingleIceCandidate.NAMESPACE)
                .addAttribute("ufrag", ufrag).addAttribute("pwd", password).addElement(candidate).build();
        JingleContent content = JingleContent.getBuilder().setCreator(creator).setName(ice.sdpMid)
                .setTransport(new UnknownJingleContentTransport(transport)).build();
        Jingle iq = Jingle.builder(UUID.randomUUID().toString()).setSessionId(sessionId)
                .setAction(JingleAction.transport_info).addJingleContent(content).build();
        iq.setType(IQ.Type.set);
        iq.setTo(peer);
        return iq;
    }
}
