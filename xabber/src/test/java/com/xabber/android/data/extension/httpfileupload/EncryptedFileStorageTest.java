package com.xabber.android.data.extension.httpfileupload;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Random;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class EncryptedFileStorageTest {
    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test
    public void streamsFileAndInteroperatesWithJcaCipher() throws Exception {
        Path root = temporary.getRoot().toPath();
        byte[] original = new byte[150_007];
        new Random(28).nextBytes(original);
        Path clear = Files.write(root.resolve("original"), original);
        Path ciphertext = root.resolve("ciphertext");
        Path received = root.resolve("received");

        var metadata = EncryptedFileStorage.encrypt(clear, ciphertext, root);
        assertEquals(original.length, metadata.size());
        assertEquals(original.length + 16, Files.size(ciphertext));
        assertArrayEquals(original, metadata.parameters().decryptor().doFinal(Files.readAllBytes(ciphertext)));
        EncryptedFileStorage.decrypt(ciphertext, received, root, metadata.parameters(), metadata.size(), metadata.sha256());
        assertArrayEquals(original, Files.readAllBytes(received));
    }

    @Test
    public void authenticatesBeforePublishingAndTrimsAuthenticatedPadding() throws Exception {
        Path root = temporary.getRoot().toPath();
        Path work = Files.createDirectory(root.resolve("private-work"));
        Path received = root.resolve("received");
        var parameters = EncryptedFileCipher.newParameters();
        byte[] data = {7, 8, 9};
        byte[] padded = Arrays.copyOf(data, 20);
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(data);
        byte[] wire = parameters.encryptor().doFinal(padded);
        Path ciphertext = Files.write(root.resolve("ciphertext"), wire);

        assertThrows(IOException.class, () -> EncryptedFileStorage.decrypt(ciphertext, received, work,
                parameters, data.length, new byte[32]));
        assertFalse(Files.exists(received));
        wire[wire.length - 1] ^= 1;
        Files.write(ciphertext, wire);
        assertThrows(GeneralSecurityException.class, () -> EncryptedFileStorage.decrypt(ciphertext, received, work,
                parameters, data.length, hash));
        assertFalse(Files.exists(received));
        try (var files = Files.list(work)) {
            assertEquals(0, files.count());
        }

        wire[wire.length - 1] ^= 1;
        Files.write(ciphertext, wire);
        EncryptedFileStorage.decrypt(ciphertext, received, work, parameters, data.length, hash);
        assertArrayEquals(data, Files.readAllBytes(received));
    }
}
