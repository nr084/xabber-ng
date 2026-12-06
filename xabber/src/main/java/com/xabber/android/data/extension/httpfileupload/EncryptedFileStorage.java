package com.xabber.android.data.extension.httpfileupload;

import com.xabber.android.service.AttachmentStorage;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

import org.bouncycastle.crypto.InvalidCipherTextException;
import org.bouncycastle.crypto.engines.AESEngine;
import org.bouncycastle.crypto.modes.GCMBlockCipher;
import org.bouncycastle.crypto.params.AEADParameters;
import org.bouncycastle.crypto.params.KeyParameter;

/** Processes XEP-0448 files in private storage without buffering the attachment in memory. */
final class EncryptedFileStorage {
    private static final int BUFFER_BYTES = 64 * 1024;
    private static final int TAG_BYTES = 16;

    private EncryptedFileStorage() {}

    record EncryptedFile(EncryptedFileCipher.Parameters parameters, long size, byte[] sha256) {
        EncryptedFile {
            sha256 = sha256.clone();
        }

        @Override public byte[] sha256() {
            return sha256.clone();
        }
    }

    static EncryptedFile encrypt(Path input, Path ciphertext, Path privateWorkDirectory)
            throws IOException, GeneralSecurityException {
        var parameters = EncryptedFileCipher.newParameters();
        var cipher = cipher(true, parameters);
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        Path temporary = Files.createTempFile(privateWorkDirectory, "esfs-", ".partial");
        try {
            long size = 0;
            try (InputStream source = Files.newInputStream(input); OutputStream target = Files.newOutputStream(temporary)) {
                byte[] inputBuffer = new byte[BUFFER_BYTES];
                byte[] outputBuffer = new byte[BUFFER_BYTES + TAG_BYTES];
                for (int count; (count = source.read(inputBuffer)) != -1; ) {
                    size += count;
                    if (size > AttachmentStorage.MAX_ATTACHMENT_BYTES) throw new IOException("Attachment exceeds size limit");
                    hash.update(inputBuffer, 0, count);
                    target.write(outputBuffer, 0, cipher.processBytes(inputBuffer, 0, count, outputBuffer, 0));
                }
                target.write(outputBuffer, 0, finish(cipher, outputBuffer));
            }
            Files.move(temporary, ciphertext, StandardCopyOption.ATOMIC_MOVE);
            return new EncryptedFile(parameters, size, hash.digest());
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    static void decrypt(Path ciphertext, Path output, Path privateWorkDirectory,
                        EncryptedFileCipher.Parameters parameters, long expectedSize, byte[] expectedHash)
            throws IOException, GeneralSecurityException {
        if (expectedSize < 0 || expectedSize > AttachmentStorage.MAX_ATTACHMENT_BYTES
                || expectedHash == null || expectedHash.length != 32) {
            throw new IOException("Invalid encrypted attachment metadata");
        }
        var cipher = cipher(false, parameters);
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        Path temporary = Files.createTempFile(privateWorkDirectory, "esfs-", ".partial");
        try {
            long remaining = expectedSize;
            try (InputStream source = Files.newInputStream(ciphertext); OutputStream target = Files.newOutputStream(temporary)) {
                byte[] inputBuffer = new byte[BUFFER_BYTES];
                byte[] outputBuffer = new byte[BUFFER_BYTES + TAG_BYTES];
                long cipherBytes = 0;
                for (int count; (count = source.read(inputBuffer)) != -1; ) {
                    cipherBytes += count;
                    if (cipherBytes > AttachmentStorage.MAX_ATTACHMENT_BYTES + TAG_BYTES) {
                        throw new IOException("Encrypted attachment exceeds size limit");
                    }
                    int produced = cipher.processBytes(inputBuffer, 0, count, outputBuffer, 0);
                    remaining -= writePlaintext(target, hash, outputBuffer, produced, remaining);
                }
                remaining -= writePlaintext(target, hash, outputBuffer, finish(cipher, outputBuffer), remaining);
            }
            if (remaining != 0 || !MessageDigest.isEqual(expectedHash, hash.digest())) {
                throw new IOException("Encrypted attachment does not match authenticated metadata");
            }
            Files.move(temporary, output, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static GCMBlockCipher cipher(boolean encrypt, EncryptedFileCipher.Parameters parameters) {
        var cipher = new GCMBlockCipher(AESEngine.newInstance());
        cipher.init(encrypt, new AEADParameters(new KeyParameter(parameters.key()), TAG_BYTES * 8, parameters.iv()));
        return cipher;
    }

    private static int finish(GCMBlockCipher cipher, byte[] output) throws GeneralSecurityException {
        try {
            return cipher.doFinal(output, 0);
        } catch (InvalidCipherTextException invalidTag) {
            throw new GeneralSecurityException("Attachment authentication failed", invalidTag);
        }
    }

    private static int writePlaintext(OutputStream target, MessageDigest hash, byte[] data, int length, long remaining)
            throws IOException {
        int count = (int) Math.min(length, remaining);
        target.write(data, 0, count);
        hash.update(data, 0, count);
        return count;
    }
}
