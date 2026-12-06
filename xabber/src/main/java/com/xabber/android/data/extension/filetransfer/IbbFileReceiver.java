/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.bytestreams.ibb.InBandBytestreamManager;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Close;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Data;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Open;
import org.jxmpp.jid.FullJid;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Base64;

/** Receives one IQ-mode IBB stream after explicit acceptance of its Jingle offer. */
final class IbbFileReceiver implements AutoCloseable {
    private final FullJid local;
    private final FullJid peer;
    private final JingleFileNegotiation negotiation;
    private final int blockSize;
    private final Path destination;
    private JingleFileStream.VerifiedFile target;
    private int sequence;
    private boolean closed;
    private boolean complete;
    private long lastActivity = System.nanoTime();
    private final java.util.concurrent.CompletableFuture<Void> finished = new java.util.concurrent.CompletableFuture<>();

    IbbFileReceiver(FullJid local, FullJid peer, JingleFileNegotiation negotiation, Path destination) {
        this.local = local;
        this.peer = peer;
        this.negotiation = negotiation;
        this.blockSize = Math.min(negotiation.blockSize(), JingleFileNegotiation.PREFERRED_BLOCK_SIZE);
        this.destination = destination;
    }

    /** Returns null for a stanza outside this stream so another handler may process it. */
    synchronized IQ handle(IQ iq) {
        if (iq.getType() != IQ.Type.set || !peer.equals(iq.getFrom()) || !local.equals(iq.getTo())) return null;
        if (!negotiation.streamId().equals(streamId(iq))) return null;
        if (closed) return IQ.createErrorResponse(iq, StanzaError.Condition.item_not_found);
        lastActivity = System.nanoTime();

        try {
            if (iq instanceof Open open) {
                if (target != null) return fail(iq, StanzaError.Condition.unexpected_request);
                if (open.getBlockSize() != blockSize || open.getStanza() != InBandBytestreamManager.StanzaType.IQ) {
                    return fail(iq, StanzaError.Condition.resource_constraint);
                }
                target = new JingleFileStream.VerifiedFile(destination, negotiation.file());
            } else if (target == null) {
                return fail(iq, StanzaError.Condition.unexpected_request);
            } else if (iq instanceof Data data) {
                var block = data.getDataPacketExtension();
                if (block.getSeq().intValue() != sequence) return fail(iq, StanzaError.Condition.unexpected_request);
                String encoded = block.getData();
                if (encoded == null || encoded.isEmpty() || encoded.length() % 4 != 0
                        || encoded.length() > ((blockSize + 2) / 3) * 4) {
                    return fail(iq, StanzaError.Condition.bad_request);
                }
                byte[] bytes = Base64.getDecoder().decode(encoded);
                if (bytes.length > blockSize) return fail(iq, StanzaError.Condition.bad_request);
                target.write(bytes, bytes.length);
                sequence = (sequence + 1) & 0xffff;
            } else {
                target.complete();
                complete = true;
                close();
                finished.complete(null);
            }
            return IQ.createResultIQ(iq);
        } catch (IllegalArgumentException invalid) {
            return fail(iq, StanzaError.Condition.bad_request);
        } catch (IOException failure) {
            return fail(iq, StanzaError.Condition.not_acceptable);
        }
    }

    synchronized boolean isComplete() { return complete; }

    void awaitCompletion() throws Exception {
        while (true) {
            if (finished.isDone()) {
                finished.get();
                return;
            }
            long remaining;
            synchronized (this) {
                remaining = java.util.concurrent.TimeUnit.SECONDS.toNanos(45) - (System.nanoTime() - lastActivity);
            }
            if (remaining <= 0) throw new java.util.concurrent.TimeoutException("IBB stream is idle");
            try {
                finished.get(remaining, java.util.concurrent.TimeUnit.NANOSECONDS);
                return;
            } catch (java.util.concurrent.TimeoutException elapsed) {
                // Recheck the deadline because a block may have moved it.
            }
        }
    }

    static String streamId(IQ iq) {
        if (iq instanceof Open open) return open.getSessionID();
        if (iq instanceof Data data) return data.getDataPacketExtension().getSessionID();
        if (iq instanceof Close close) return close.getSessionID();
        return null;
    }

    private IQ fail(IQ iq, StanzaError.Condition condition) {
        try {
            close();
        } catch (IOException cleanup) {
            return IQ.createErrorResponse(iq, StanzaError.Condition.internal_server_error);
        }
        return IQ.createErrorResponse(iq, condition);
    }

    @Override public synchronized void close() throws IOException {
        closed = true;
        if (!complete) finished.completeExceptionally(new IOException("IBB stream did not complete"));
        if (target != null) {
            JingleFileStream.VerifiedFile file = target;
            target = null;
            file.close();
        }
    }
}
