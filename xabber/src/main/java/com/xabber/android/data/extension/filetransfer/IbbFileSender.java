/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Close;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Data;
import org.jivesoftware.smackx.bytestreams.ibb.packet.DataPacketExtension;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Open;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jxmpp.jid.FullJid;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;

/** Sender for a negotiated XEP-0261 IQ stream. Block size is local to the stream. */
final class IbbFileSender extends OutputStream {
    @FunctionalInterface
    interface Exchange {
        IQ request(IQ stanza) throws Exception;
    }

    private final Exchange exchange;
    private final FullJid peer;
    private final String streamId;
    private final int blockSize;
    private int sequence;

    private IbbFileSender(Exchange exchange, FullJid peer, String streamId, int blockSize) {
        this.exchange = exchange;
        this.peer = peer;
        this.streamId = streamId;
        this.blockSize = blockSize;
    }

    static void send(XMPPConnection connection, FullJid peer, JingleFileNegotiation offer,
                     Jingle acceptance, Path path) throws IOException {
        int blockSize = offer.readAcceptance(acceptance, connection.getUser(), peer);
        send(iq -> connection.createStanzaCollectorAndSend(iq).nextResultOrThrow(),
                peer, offer.streamId(), blockSize, path, offer.file());
    }

    static void send(Exchange exchange, FullJid peer, String streamId, int blockSize,
                     Path path, JingleFileOffer offer) throws IOException {
        if (blockSize < 1 || blockSize > Short.MAX_VALUE) throw new IllegalArgumentException("Invalid IBB block size");
        var sender = new IbbFileSender(exchange, peer, streamId, blockSize);
        sender.await(new Open(streamId, blockSize));
        try (sender) {
            JingleFileStream.send(sender, path, offer);
        }
    }

    @Override public void write(int value) throws IOException {
        write(new byte[]{(byte) value}, 0, 1);
    }

    @Override public void write(byte[] buffer, int offset, int length) throws IOException {
        if (offset < 0 || length < 0 || offset > buffer.length - length) {
            throw new IndexOutOfBoundsException("Invalid IBB buffer slice");
        }
        int end = offset + length;
        while (offset < end) {
            int next = offset + Math.min(blockSize, end - offset);
            String encoded = Base64.getEncoder().encodeToString(Arrays.copyOfRange(buffer, offset, next));
            await(new Data(new DataPacketExtension(streamId, sequence, encoded)));
            sequence = (sequence + 1) & 0xffff;
            offset = next;
        }
    }

    @Override public void close() throws IOException {
        await(new Close(streamId));
    }

    private void await(IQ iq) throws IOException {
        iq.setType(IQ.Type.set);
        iq.setTo(peer);
        try {
            IQ reply = exchange.request(iq);
            if (reply == null || reply.getType() != IQ.Type.result || !peer.equals(reply.getFrom())
                    || !iq.getStanzaId().equals(reply.getStanzaId())) {
                throw new IOException("Unexpected IBB acknowledgement");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("IBB transfer interrupted", interrupted);
        } catch (IOException error) {
            throw error;
        } catch (Exception failed) {
            throw new IOException("IBB request failed", failed);
        }
    }
}
