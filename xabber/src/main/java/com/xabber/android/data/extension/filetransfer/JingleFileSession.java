/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import com.xabber.android.data.call.JingleSessionEnd;
import org.jivesoftware.smack.ConnectionListener;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.jingle.JingleManager;
import org.jivesoftware.smackx.jingle.JingleSessionHandler;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleAction;
import org.jivesoftware.smackx.jingle.element.JingleReason;
import org.jxmpp.jid.FullJid;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Blocking session operations, called from a transfer worker. */
final class JingleFileSession {
    private JingleFileSession() {}

    static final class OfferEndedException extends IOException {}

    interface SendPolicy {
        void check() throws IOException;
    }

    static void send(XMPPConnection connection, FullJid peer, Path source, String name, String contentType,
                     SendPolicy policy)
            throws Exception {
        FullJid local = connectedUser(connection);
        var metadata = JingleFileStream.describe(source, name, contentType);
        var offer = new JingleFileNegotiation(UUID.randomUUID().toString(), "file", UUID.randomUUID().toString(),
                JingleFileNegotiation.PREFERRED_BLOCK_SIZE, metadata);
        var decision = new CompletableFuture<Jingle>();
        var ended = new CompletableFuture<JingleReason>();
        JingleSessionHandler handler = stanza -> {
            if (JingleSessionEnd.endsSession(stanza, peer, offer.sessionId())) {
                decision.completeExceptionally(new OfferEndedException());
                ended.complete(stanza.getReason());
                return IQ.createResultIQ(stanza);
            }
            if (stanza.getAction() != JingleAction.session_accept) {
                return IQ.createErrorResponse(stanza, StanzaError.Condition.feature_not_implemented);
            }
            try {
                offer.readAcceptance(stanza, local, peer);
            } catch (IllegalArgumentException invalid) {
                return IQ.createErrorResponse(stanza, StanzaError.Condition.bad_request);
            }
            if (!decision.complete(stanza)) return IQ.createErrorResponse(stanza, StanzaError.Condition.unexpected_request);
            return IQ.createResultIQ(stanza);
        };
        var manager = JingleManager.getInstanceFor(connection);
        manager.registerJingleSessionHandler(peer, offer.sessionId(), handler);
        var disconnect = watchDisconnect(connection, () -> {
            var failure = new IOException("XMPP connection closed during file transfer");
            decision.completeExceptionally(failure);
            ended.completeExceptionally(failure);
        });
        try {
            policy.check();
            request(connection, offer.initiate(local, peer));
            Jingle answer = decision.get(90, TimeUnit.SECONDS);
            IbbFileSender.send(iq -> {
                if (!(iq instanceof org.jivesoftware.smackx.bytestreams.ibb.packet.Close)) policy.check();
                if (ended.isDone() && !(iq instanceof org.jivesoftware.smackx.bytestreams.ibb.packet.Close)) {
                    throw new IOException("Recipient ended the transfer");
                }
                return request(connection, iq);
            }, peer, offer.streamId(), offer.readAcceptance(answer, local, peer), source, metadata);
            try {
                var reason = ended.get(5, TimeUnit.SECONDS);
                if (reason == null || reason.asEnum() != JingleReason.Success.asEnum()) {
                    throw new IOException("Recipient did not complete the transfer");
                }
            } catch (TimeoutException noTermination) {
                // Either party may terminate after the complete IBB stream is acknowledged.
                terminate(connection, peer, offer.sessionId(), JingleReason.Success);
            }
        } catch (Exception failure) {
            if (!ended.isDone()) terminate(connection, peer, offer.sessionId(), reason(failure));
            throw failure;
        } finally {
            connection.removeConnectionListener(disconnect);
            manager.unregisterJingleSessionHandler(peer, offer.sessionId(), handler);
        }
    }

    static void receive(XMPPConnection connection, IbbFileRouter router, FullJid peer,
                        JingleFileNegotiation offer, Path destination) throws Exception {
        FullJid local = connectedUser(connection);
        var receiver = router.accept(local, peer, offer, destination);
        var manager = JingleManager.getInstanceFor(connection);
        JingleSessionHandler handler = stanza -> {
            if (!JingleSessionEnd.endsSession(stanza, peer, offer.sessionId())) {
                return IQ.createErrorResponse(stanza, StanzaError.Condition.feature_not_implemented);
            }
            try {
                receiver.close();
                return IQ.createResultIQ(stanza);
            } catch (IOException failed) {
                return IQ.createErrorResponse(stanza, StanzaError.Condition.internal_server_error);
            }
        };
        manager.registerJingleSessionHandler(peer, offer.sessionId(), handler);
        var disconnect = watchDisconnect(connection, () -> {
            try {
                receiver.close();
            } catch (IOException ignored) {
                // Closing already woke the waiting worker, which also removes the route.
            }
        });
        try {
            request(connection, offer.accept(local, peer));
            receiver.awaitCompletion();
            terminate(connection, peer, offer.sessionId(), JingleReason.Success);
        } catch (Exception failure) {
            terminate(connection, peer, offer.sessionId(), reason(failure));
            throw failure;
        } finally {
            connection.removeConnectionListener(disconnect);
            manager.unregisterJingleSessionHandler(peer, offer.sessionId(), handler);
            router.remove(peer, offer.streamId());
        }
    }

    static ConnectionListener watchDisconnect(XMPPConnection connection, Runnable onDisconnect) {
        var listener = new ConnectionListener() {
            @Override public void connectionClosed() { onDisconnect.run(); }

            @Override public void connectionClosedOnError(Exception error) { onDisconnect.run(); }
        };
        connection.addConnectionListener(listener);
        if (!connection.isAuthenticated()) onDisconnect.run();
        return listener;
    }

    private static FullJid connectedUser(XMPPConnection connection) throws IOException {
        if (!connection.isAuthenticated() || !connection.isSecureConnection() || connection.getUser() == null) {
            throw new IOException("File transfer requires an authenticated TLS connection");
        }
        return connection.getUser();
    }

    private static IQ request(XMPPConnection connection, IQ iq) throws Exception {
        return connection.createStanzaCollectorAndSend(iq).nextResultOrThrow();
    }

    private static JingleReason reason(Exception failure) {
        if (failure instanceof InterruptedException) {
            Thread.currentThread().interrupt();
            return JingleReason.Cancel;
        }
        return failure instanceof TimeoutException ? JingleReason.Timeout : JingleReason.FailedTransport;
    }

    static void terminate(XMPPConnection connection, FullJid peer, String sessionId, JingleReason reason) {
        try {
            connection.sendStanza(JingleSessionEnd.terminate(peer, sessionId, reason));
        } catch (org.jivesoftware.smack.SmackException.NotConnectedException disconnected) {
            // The session has already lost its route.
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
