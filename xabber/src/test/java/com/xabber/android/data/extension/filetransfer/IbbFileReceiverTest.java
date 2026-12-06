package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Data;
import org.jivesoftware.smackx.bytestreams.ibb.packet.DataPacketExtension;
import org.jivesoftware.smackx.bytestreams.ibb.packet.Open;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.jxmpp.jid.FullJid;
import org.jxmpp.jid.impl.JidCreate;

import java.nio.file.Files;

import static org.junit.Assert.*;

public class IbbFileReceiverTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final FullJid sender = JidCreate.entityFullFromOrThrowUnchecked("sender@example.test/phone");
    private final FullJid receiver = JidCreate.entityFullFromOrThrowUnchecked("receiver@example.test/laptop");

    @Test public void publishesOnlyOnVerifiedCloseFromSender() throws Exception {
        var source = folder.newFile().toPath();
        var destination = folder.getRoot().toPath().resolve("received.bin");
        byte[] content = {7, 6, 5, 4, 3};
        Files.write(source, content);
        var offer = JingleFileStream.describe(source, "received.bin", null);
        var negotiation = new JingleFileNegotiation("file", "content", "stream", 3, offer);
        try (var incoming = new IbbFileReceiver(receiver, sender, negotiation, destination)) {
            IbbFileSender.send(iq -> {
                assertFalse(Files.exists(destination));
                iq.setFrom(sender);
                return incoming.handle(iq);
            }, receiver, "stream", 3, source, offer);
            incoming.awaitCompletion();
            assertTrue(incoming.isComplete());
            assertArrayEquals(content, Files.readAllBytes(destination));
        }
    }

    @Test public void rejectsOutOfOrderBlocksAndKeepsOtherStreamsIndependent() throws Exception {
        var source = folder.newFile().toPath();
        var destination = folder.getRoot().toPath().resolve("received.bin");
        Files.write(source, new byte[]{1, 2, 3});
        var offer = JingleFileStream.describe(source, "received.bin", null);
        var negotiation = new JingleFileNegotiation("file", "content", "stream", 3, offer);
        try (var incoming = new IbbFileReceiver(receiver, sender, negotiation, destination)) {
            assertNull(incoming.handle(address(new Open("different-stream", 3))));
            var other = address(new Open("stream", 3));
            other.setFrom(JidCreate.entityFullFromOrThrowUnchecked("sender@example.test/other"));
            assertNull(incoming.handle(other));
            assertEquals(IQ.Type.result, incoming.handle(address(new Open("stream", 3))).getType());
            var wrong = address(new Data(new DataPacketExtension("stream", 1, "AQID")));
            assertEquals(StanzaError.Condition.unexpected_request, incoming.handle(wrong).getError().getCondition());
            assertEquals(StanzaError.Condition.item_not_found, incoming.handle(wrong).getError().getCondition());
            assertFalse(incoming.isComplete());
            assertThrows(java.util.concurrent.ExecutionException.class, incoming::awaitCompletion);
            assertFalse(Files.exists(destination));
        }
        try (var files = Files.list(folder.getRoot().toPath())) {
            assertEquals(1, files.count());
        }
    }

    private IQ address(IQ iq) {
        iq.setType(IQ.Type.set);
        iq.setFrom(sender);
        iq.setTo(receiver);
        return iq;
    }
}
