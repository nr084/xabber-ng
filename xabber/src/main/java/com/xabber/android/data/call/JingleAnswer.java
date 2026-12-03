package com.xabber.android.data.call;

import java.util.concurrent.CompletableFuture;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleAction;
import org.jivesoftware.smack.packet.IQ;
import org.jxmpp.jid.FullJid;
import org.webrtc.MediaConstraints;
import org.webrtc.PeerConnection;
import org.webrtc.SdpObserver;
import org.webrtc.SessionDescription;

/** Negotiates WebRTC descriptions for an accepted Jingle invitation. */
public final class JingleAnswer {
    private JingleAnswer() {}

    public static CompletableFuture<Jingle> createOffer(PeerConnection peer, FullJid self, FullJid responder,
                                                        String sessionId) {
        Operation offer = new Operation();
        peer.createOffer(offer, new MediaConstraints());
        return offer.result.thenCompose(description -> setLocal(peer, description))
                .thenApply(sdp -> JingleSessionOffer.initiate(self, responder, sessionId, sdp));
    }

    private static CompletableFuture<String> setLocal(PeerConnection peer, SessionDescription description) {
        Operation local = new Operation();
        peer.setLocalDescription(local, description);
        return local.result.thenApply(ignored -> description.description);
    }

    public static CompletableFuture<Jingle> create(PeerConnection peer, FullJid self, FullJid caller,
                                                    String sessionId, Jingle offer) {
        return applyRemote(peer, self, caller, sessionId, offer, JingleAction.session_initiate).thenCompose(ignored -> {
            Operation answer = new Operation();
            peer.createAnswer(answer, new MediaConstraints());
            return answer.result;
        }).thenCompose(answer -> setLocal(peer, answer))
                .thenApply(sdp -> JingleSessionOffer.accept(self, caller, sessionId, sdp));
    }

    public static CompletableFuture<Void> apply(PeerConnection peer, FullJid self, FullJid responder,
                                                String sessionId, Jingle answer) {
        return applyRemote(peer, self, responder, sessionId, answer, JingleAction.session_accept);
    }

    private static CompletableFuture<Void> applyRemote(PeerConnection peer, FullJid self, FullJid sender,
            String sessionId, Jingle iq, JingleAction expected) {
        Operation remote = new Operation();
        try {
            if (iq == null || sender == null || !sender.equals(iq.getFrom()) || self == null || !self.equals(iq.getTo())
                    || sessionId == null || !sessionId.equals(iq.getSid()) || iq.getType() != IQ.Type.set
                    || iq.getAction() != expected)
                throw new IllegalArgumentException(expected == JingleAction.session_initiate
                        ? "Offer does not match the accepted call" : "Answer does not match the outgoing call");
            peer.setRemoteDescription(remote, JingleRemoteDescription.decode(iq));
        } catch (RuntimeException invalid) {
            remote.result.completeExceptionally(invalid);
        }
        return remote.result.thenApply(ignored -> null);
    }

    private static final class Operation implements SdpObserver {
        final CompletableFuture<SessionDescription> result = new CompletableFuture<>();
        @Override public void onCreateSuccess(SessionDescription description) { result.complete(description); }
        @Override public void onSetSuccess() { result.complete(null); }
        @Override public void onCreateFailure(String reason) { result.completeExceptionally(new IllegalStateException(reason)); }
        @Override public void onSetFailure(String reason) { result.completeExceptionally(new IllegalStateException(reason)); }
    }
}
