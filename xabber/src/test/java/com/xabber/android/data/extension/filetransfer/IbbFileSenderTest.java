package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Close;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Data;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Open;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.jxmpp.jid.impl.JidCreate;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.Assert.*;

public class IbbFileSenderTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final org.jxmpp.jid.FullJid self = JidCreate.entityFullFromOrThrowUnchecked("sender@example.test/phone");
    private final org.jxmpp.jid.FullJid peer = JidCreate.entityFullFromOrThrowUnchecked("peer@example.test/laptop");

    @Test public void opensStreamsAcknowledgedChunksAndCloses() throws Exception {
        var path = folder.newFile().toPath();
        byte[] content = {1, 2, 3, 4, 5, 6, 7};
        Files.write(path, content);
        var offer = JingleFileStream.describe(path, "demo.bin", null);
        List<IQ> packets = new ArrayList<>();
        IbbFileSender.send(iq -> {
            packets.add(iq);
            return acknowledge(iq);
        }, peer, "stream", 3, path, offer);

        assertEquals(5, packets.size());
        var open = (Open) packets.get(0);
        assertEquals("stream", open.getSessionID());
        assertEquals(3, open.getBlockSize());
        var received = new ByteArrayOutputStream();
        for (int i = 1; i < 4; i++) {
            var data = ((Data) packets.get(i)).getDataPacketExtension();
            assertEquals(i - 1, data.getSeq().intValue());
            assertEquals("stream", data.getSessionID());
            byte[] decoded = Base64.getDecoder().decode(data.getData());
            assertTrue(decoded.length <= 3);
            received.write(decoded);
        }
        assertArrayEquals(content, received.toByteArray());
        assertEquals("stream", ((Close) packets.get(4)).getSessionID());
    }

    @Test public void stopsAfterAcknowledgementFromWrongResource() throws Exception {
        var path = folder.newFile().toPath();
        Files.write(path, new byte[]{1, 2, 3, 4});
        var offer = JingleFileStream.describe(path, "demo.bin", null);
        List<IQ> packets = new ArrayList<>();
        assertThrows(IOException.class, () -> IbbFileSender.send(iq -> {
            packets.add(iq);
            IQ reply = acknowledge(iq);
            if (iq instanceof Data) reply.setFrom(JidCreate.entityFullFromOrThrowUnchecked("peer@example.test/other"));
            return reply;
        }, peer, "stream", 2, path, offer));
        assertEquals(3, packets.size());
        assertTrue(packets.get(2) instanceof Close);
    }

    private IQ acknowledge(IQ iq) {
        iq.setFrom(self);
        return IQ.createResultIQ(iq);
    }
}
