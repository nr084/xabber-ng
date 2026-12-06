/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.iqrequest.AbstractIqRequestHandler;
import org.jivesoftware.smack.iqrequest.IQRequestHandler;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.bytestreams.ibb.InBandBytestreamManager;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Close;
import org.jivesoftware.smackx.bytestreams.ibb.packet.DataPacketExtension;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Open;
import org.jxmpp.jid.FullJid;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/** Adds accepted Jingle streams to one connection without replacing other IBB users. */
final class IbbFileRouter {
    private record Stream(FullJid peer, String id) {}

    private final Map<Stream, IbbFileReceiver> receivers = new ConcurrentHashMap<>();

    void attach(XMPPConnection connection) {
        // Make sure Smack installs its default handlers before we wrap them.
        InBandBytestreamManager.getByteStreamManager(connection);
        register(connection, Open.ELEMENT);
        register(connection, DataPacketExtension.ELEMENT);
        register(connection, Close.ELEMENT);
    }

    synchronized IbbFileReceiver accept(FullJid local, FullJid peer, JingleFileNegotiation negotiation,
                                        Path destination) throws IOException {
        if (receivers.size() >= 8) throw new IOException("Too many active IBB file transfers");
        var key = new Stream(peer, negotiation.streamId());
        var next = new IbbFileReceiver(local, peer, negotiation, destination);
        if (receivers.putIfAbsent(key, next) != null) throw new IOException("IBB stream is already registered");
        return next;
    }

    void remove(FullJid peer, String streamId) throws IOException {
        var receiver = receivers.remove(new Stream(peer, streamId));
        if (receiver != null) receiver.close();
    }

    private void register(XMPPConnection connection, String element) {
        var requestHandler = new AbstractIqRequestHandler(element, Open.NAMESPACE, IQ.Type.set,
                IQRequestHandler.Mode.sync) {
            private volatile IQRequestHandler fallback;

            @Override public IQ handleIQRequest(IQ request) {
                IQ reply = route(request);
                if (reply != null) return reply;
                var previous = fallback;
                if (previous == null) return IQ.createErrorResponse(request, StanzaError.Condition.item_not_found);
                if (previous.getMode() == IQRequestHandler.Mode.sync) return previous.handleIQRequest(request);
                CompletableFuture.runAsync(() -> {
                    IQ result = previous.handleIQRequest(request);
                    if (result == null) return;
                    try {
                        connection.sendStanza(result);
                    } catch (SmackException.NotConnectedException disconnected) {
                        // The original response can no longer be delivered.
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
                return null;
            }

            void attach() {
                fallback = connection.registerIQRequestHandler(this);
            }
        };
        requestHandler.attach();
    }

    IQ route(IQ request) {
        var peer = request.getFrom() == null ? null : request.getFrom().asFullJidIfPossible();
        if (peer == null) return null;
        String id = IbbFileReceiver.streamId(request);
        if (id == null) return null;
        var receiver = receivers.get(new Stream(peer, id));
        if (receiver == null) return null;
        IQ reply = receiver.handle(request);
        return reply != null ? reply : IQ.createErrorResponse(request, StanzaError.Condition.bad_request);
    }
}
