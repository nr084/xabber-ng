/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import com.xabber.android.service.AttachmentStorage;
import org.jivesoftware.smackx.bytestreams.BytestreamSession;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** Streams one complete, verified file over an accepted bytestream. */
final class JingleFileStream {
    private JingleFileStream() {}

    static JingleFileOffer describe(Path path, String name, String contentType) throws IOException {
        MessageDigest digest = sha256();
        long length;
        try (InputStream source = Files.newInputStream(path)) {
            length = copy(source, null, digest, AttachmentStorage.MAX_ATTACHMENT_BYTES);
        }
        return new JingleFileOffer(name, contentType, length, Base64.getEncoder().encodeToString(digest.digest()));
    }

    static void send(BytestreamSession stream, Path path, JingleFileOffer offer) throws IOException {
        try (OutputStream target = stream.getOutputStream()) {
            send(target, path, offer);
        }
    }

    static void send(OutputStream target, Path path, JingleFileOffer offer) throws IOException {
        try (InputStream source = Files.newInputStream(path)) {
            copyVerified(source, target, offer);
        }
    }

    static void receive(BytestreamSession stream, Path destination, JingleFileOffer offer) throws IOException {
        try (InputStream source = stream.getInputStream()) {
            receive(source, destination, offer);
        }
    }

    private static void receive(InputStream source, Path destination, JingleFileOffer offer) throws IOException {
        try (var target = new VerifiedFile(destination, offer)) {
            byte[] buffer = new byte[32 * 1024];
            for (int count; (count = source.read(buffer)) != -1;) {
                target.write(buffer, count);
            }
            target.complete();
        }
    }

    static final class VerifiedFile implements AutoCloseable {
        private final Path destination;
        private final Path temporary;
        private final JingleFileOffer offer;
        private final MessageDigest digest = sha256();
        private final OutputStream output;
        private long length;

        VerifiedFile(Path destination, JingleFileOffer offer) throws IOException {
            this.destination = destination.toAbsolutePath();
            this.offer = offer;
            temporary = Files.createTempFile(this.destination.getParent(), ".incoming-", ".part");
            try {
                output = Files.newOutputStream(temporary);
            } catch (IOException failure) {
                Files.deleteIfExists(temporary);
                throw failure;
            }
        }

        void write(byte[] buffer, int count) throws IOException {
            if (count > offer.size() - length) throw new IOException("Transferred file exceeds its size limit");
            output.write(buffer, 0, count);
            digest.update(buffer, 0, count);
            length += count;
        }

        void complete() throws IOException {
            check(digest, length, offer);
            output.close();
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }

        @Override public void close() throws IOException {
            try {
                output.close();
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
    }

    private static void copyVerified(InputStream source, OutputStream target, JingleFileOffer offer) throws IOException {
        MessageDigest digest = sha256();
        long length = copy(source, target, digest, offer.size());
        check(digest, length, offer);
    }

    private static void check(MessageDigest digest, long length, JingleFileOffer offer) throws IOException {
        if (length != offer.size() || !MessageDigest.isEqual(digest.digest(), Base64.getDecoder().decode(offer.sha256()))) {
            throw new IOException("Transferred file differs from its Jingle description");
        }
    }

    private static long copy(InputStream source, OutputStream target, MessageDigest digest, long limit) throws IOException {
        byte[] buffer = new byte[32 * 1024];
        long total = 0;
        for (int count; (count = source.read(buffer)) != -1;) {
            total += count;
            if (total > limit) throw new IOException("Transferred file exceeds its size limit");
            digest.update(buffer, 0, count);
            if (target != null) target.write(buffer, 0, count);
        }
        return total;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }
}
