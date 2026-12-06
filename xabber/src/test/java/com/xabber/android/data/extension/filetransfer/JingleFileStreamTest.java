package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smackx.bytestreams.BytestreamSession;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class JingleFileStreamTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test public void transfersAcrossSeveralBuffersAndPublishesVerifiedBytes() throws Exception {
        Path sent = folder.newFile().toPath();
        Path received = folder.getRoot().toPath().resolve("received.png");
        byte[] source = new byte[75_001];
        new Random(11).nextBytes(source);
        Files.write(sent, source);
        var metadata = JingleFileStream.describe(sent, "demo.png", "image/png");

        var outgoing = new MemoryBytestream(new byte[0]);
        JingleFileStream.send(outgoing, sent, metadata);
        JingleFileStream.receive(new MemoryBytestream(outgoing.output.toByteArray()), received, metadata);
        assertArrayEquals(source, Files.readAllBytes(received));
    }

    @Test public void refusesCorruptTruncatedAndOversizeDataWithoutPublishing() throws Exception {
        Path source = folder.newFile().toPath();
        Path destination = folder.newFile().toPath();
        byte[] original = {1, 2, 3};
        Files.write(source, original);
        byte[] previous = {42};
        Files.write(destination, previous);
        var metadata = JingleFileStream.describe(source, "demo.bin", null);

        for (byte[] invalid : new byte[][]{{1, 2, 4}, {1, 2}, {1, 2, 3, 4}}) {
            assertThrows(IOException.class,
                    () -> JingleFileStream.receive(new MemoryBytestream(invalid), destination, metadata));
            assertArrayEquals(previous, Files.readAllBytes(destination));
        }
        try (var files = Files.list(folder.getRoot().toPath())) {
            assertEquals(2, files.count());
        }
    }

    @Test public void reportsWhenSourceChangesAfterOffer() throws Exception {
        Path source = folder.newFile().toPath();
        Files.write(source, new byte[]{1, 2, 3});
        var offer = JingleFileStream.describe(source, "file.bin", null);
        Files.write(source, new byte[]{1, 2, 4});
        assertThrows(IOException.class, () -> JingleFileStream.send(new MemoryBytestream(new byte[0]), source, offer));
    }

    private static final class MemoryBytestream implements BytestreamSession {
        private final ByteArrayInputStream input;
        private final ByteArrayOutputStream output = new ByteArrayOutputStream();

        MemoryBytestream(byte[] bytes) {
            input = new ByteArrayInputStream(bytes);
        }

        @Override public ByteArrayInputStream getInputStream() { return input; }
        @Override public ByteArrayOutputStream getOutputStream() { return output; }
        @Override public void close() {}
        @Override public int getReadTimeout() { return 0; }
        @Override public void setReadTimeout(int timeout) {}
    }
}
