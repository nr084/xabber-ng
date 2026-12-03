package com.xabber.android.data.call;

import java.util.UUID;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleAction;
import org.jivesoftware.smackx.jingle.element.JingleReason;
import org.jxmpp.jid.FullJid;

public final class JingleSessionEnd {
    private JingleSessionEnd() {}

    public static Jingle terminate(FullJid peer, String sid, JingleReason reason) {
        if (peer == null || sid == null || sid.isEmpty() || reason == null)
            throw new IllegalArgumentException("Incomplete session termination");
        Jingle iq = Jingle.builder(UUID.randomUUID().toString()).setSessionId(sid)
                .setAction(JingleAction.session_terminate).setReason(reason).build();
        iq.setType(IQ.Type.set);
        iq.setTo(peer);
        return iq;
    }

    public static boolean endsSession(Jingle incoming, FullJid peer, String sid) {
        return incoming != null && incoming.getAction() == JingleAction.session_terminate
                && incoming.getType() == IQ.Type.set && peer != null && peer.equals(incoming.getFrom())
                && sid != null && !sid.isEmpty() && sid.equals(incoming.getSid());
    }
}
