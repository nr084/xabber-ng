package com.xabber.android.data.call;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.jingle.element.*;
import org.jxmpp.jid.FullJid;

public final class JingleSessionOffer {
    private JingleSessionOffer() {}

    /** Convert the RTP media sections in a WebRTC local offer, preserving payload preference order. */
    public static Jingle initiate(FullJid self, FullJid peer, String sid, String sdp) {
        return session(self, peer, sid, sdp, true);
    }

    public static Jingle accept(FullJid self, FullJid peer, String sid, String sdp) {
        return session(self, peer, sid, sdp, false);
    }

    private static Jingle session(FullJid self, FullJid peer, String sid, String sdp, boolean offer) {
        if (self == null || peer == null || sid == null || sid.isEmpty() || sdp == null)
            throw new IllegalArgumentException("Incomplete session offer");
        String[] parts = sdp.replace("\r\n", "\n").split("\nm=");
        if (parts.length < 2) throw new IllegalArgumentException("Missing media section");
        Jingle.Builder iq = Jingle.builder(UUID.randomUUID().toString()).setSessionId(sid);
        if (offer) iq.setAction(JingleAction.session_initiate).setInitiator(self);
        else iq.setAction(JingleAction.session_accept).setInitiator(peer).setResponder(self);
        Set<String> mids = new HashSet<>();
        for (int i = 1; i < parts.length; i++) {
            JingleContent content = content(parts[i], parts[0], offer);
            if (!mids.add(content.getName())) throw new IllegalArgumentException("Duplicate media ID");
            iq.addJingleContent(content);
        }
        Jingle result = iq.build();
        JingleGrouping.fromSdp(result, parts[0], mids);
        result.setTo(peer);
        result.setType(IQ.Type.set);
        return result;
    }

    private static String attr(String section, String name) {
        for (String line : section.split("\n")) if (line.startsWith(name)) return line.substring(name.length());
        return null;
    }

    private static String inherited(String section, String session, String prefix) {
        String value = attr(section, prefix);
        return value != null ? value : attr(session, prefix);
    }

    private static JingleContent content(String section, String session, boolean offer) {
        String[] lines = section.split("\n");
        String[] media = lines[0].split(" +");
        if (media.length < 4 || !(media[0].equals("audio") || media[0].equals("video"))
                || !media[2].equals("UDP/TLS/RTP/SAVPF")) throw new IllegalArgumentException("Unsupported media");
        String mid = attr(section, "a=mid:");
        String ufrag = inherited(section, session, "a=ice-ufrag:");
        String password = inherited(section, session, "a=ice-pwd:");
        String setup = inherited(section, session, "a=setup:");
        if (!offer && "actpass".equals(setup)) throw new IllegalArgumentException("Unresolved DTLS role in answer");
        JingleFingerprint fingerprint = JingleFingerprint.fromSdp(
                "a=fingerprint:" + inherited(section, session, "a=fingerprint:"),
                "a=setup:" + setup);
        if (mid == null || mid.isEmpty() || ufrag == null || ufrag.isEmpty() || password == null
                || password.isEmpty() || fingerprint == null) throw new IllegalArgumentException("Incomplete media transport");
        StandardExtensionElement.Builder description = StandardExtensionElement.builder("description", JingleInvitation.RTP)
                .addAttribute("media", media[0]);
        StandardExtensionElement.Builder transport = StandardExtensionElement.builder("transport", JingleIceCandidate.NAMESPACE)
                .addAttribute("ufrag", ufrag).addAttribute("pwd", password).addElement(fingerprint.toElement());
        boolean hasCodec = false;
        for (int i = 3; i < media.length; i++) {
            String map = "a=rtpmap:" + media[i] + " ";
            String fmt = "a=fmtp:" + media[i] + " ";
            String mapping = attr(section, map);
            String parameters = attr(section, fmt);
            if (mapping == null) {
                String staticCodec = "audio".equals(media[0]) ? JingleRtpPayload.g711Name(media[i]) : null;
                if (staticCodec == null) continue;
                mapping = staticCodec + "/8000";
            }
            StandardExtensionElement codec = JingleRtpPayload.fromSdp(map + mapping, parameters == null ? null : fmt + parameters);
            if (codec == null) continue;
            description.addElement(codec);
            hasCodec = true;
        }
        if (!hasCodec) throw new IllegalArgumentException("No supported RTP payloads");
        JingleContent.Senders senders = direction(lines, offer,
                direction(session.split("\n"), offer, JingleContent.Senders.both));
        for (String line : lines) {
            switch (line) {
                case "a=rtcp-mux": description.addElement(StandardExtensionElement.builder("rtcp-mux", JingleInvitation.RTP).build()); break;
                default:
                    if (line.startsWith("a=candidate:")) {
                        StandardExtensionElement ice = JingleIceCandidate.fromSdp(line.substring(2));
                        if (ice != null) transport.addElement(ice);
                    }
            }
        }
        JingleRtpSources.fromSdp(lines, description);
        return JingleContent.getBuilder().setName(mid).setCreator(JingleContent.Creator.initiator).setSenders(senders)
                .setDescription(new UnknownJingleContentDescription(description.build()))
                .setTransport(new UnknownJingleContentTransport(transport.build())).build();
    }

    private static JingleContent.Senders direction(String[] lines, boolean offer, JingleContent.Senders fallback) {
        for (String line : lines) {
            switch (line) {
                case "a=sendonly": return offer ? JingleContent.Senders.initiator : JingleContent.Senders.responder;
                case "a=recvonly": return offer ? JingleContent.Senders.responder : JingleContent.Senders.initiator;
                case "a=inactive": return JingleContent.Senders.none;
                case "a=sendrecv": return JingleContent.Senders.both;
            }
        }
        return fallback;
    }
}
