package com.xabber.android.data.extension.httpfileupload;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.IOException;

import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.junit.Test;

public class EncryptedFileSourceTest {
    @Test
    public void encryptedPayloadRoundTripsWithScopedKeyAndSources() throws Exception {
        var parameters = EncryptedFileCipher.newParameters();
        var source = new EncryptedFileSource("https://example.org/ciphertext", parameters);
        var payload = source.toEncryptedPayload();

        assertEquals("urn:xmpp:esfs:0", payload.getFirstElement("key").getNamespace());
        assertEquals("urn:xmpp:sfs:0", payload.getFirstElement("sources", "urn:xmpp:sfs:0").getNamespace());
        var parsed = EncryptedFileSource.fromEncryptedPayload(payload);
        assertEquals(source.url(), parsed.url());
        assertArrayEquals(parameters.key(), parsed.parameters().key());
        assertArrayEquals(parameters.iv(), parsed.parameters().iv());
    }

    @Test
    public void refusesPlainHttpAndMalformedCipherParameters() {
        assertThrows(IOException.class, () -> new EncryptedFileSource("http://example.org/ciphertext",
                EncryptedFileCipher.newParameters()));
        var malformed = StandardExtensionElement.builder("encrypted", "urn:xmpp:esfs:0")
                .addAttribute("cipher", EncryptedFileCipher.NAMESPACE)
                .addElement("key", "bad!")
                .addElement("iv", "AA==")
                .build();
        assertThrows(IOException.class, () -> EncryptedFileSource.fromEncryptedPayload(malformed));
    }

    @Test
    public void protectedDownloadRequiresAuthenticatedSizeAndHash() throws Exception {
        String metadata = ProtectedAttachmentMetadata.FILE_METADATA;
        var source = new EncryptedFileSource("https://example.org/ciphertext", EncryptedFileCipher.newParameters());
        var sources = StandardExtensionElement.builder("sources", EncryptedFileSource.SHARING)
                .addElement(source.toEncryptedPayload()).build();
        var noIntegrity = StandardExtensionElement.builder("file-sharing", EncryptedFileSource.SHARING)
                .addElement(StandardExtensionElement.builder("file", metadata).addElement("size", "42").build())
                .addElement(sources).build();
        assertThrows(IOException.class, () -> ProtectedAttachmentMetadata.download(noIntegrity));

        var hash = StandardExtensionElement.builder("hash", "urn:xmpp:hashes:2")
                .addAttribute("algo", "sha-256")
                .setText(java.util.Base64.getEncoder().encodeToString(new byte[32])).build();
        var valid = StandardExtensionElement.builder("file-sharing", EncryptedFileSource.SHARING)
                .addElement(StandardExtensionElement.builder("file", metadata).addElement("size", "42")
                        .addElement(hash).build()).addElement(sources).build();
        var download = ProtectedAttachmentMetadata.download(valid);
        assertEquals(42, download.size());
        assertEquals(source.url(), download.url());
    }

    @Test
    public void outgoingMetadataKeepsTheOriginalFileAndOnlyEncryptedSources() throws Exception {
        var attachment = new com.xabber.android.data.database.messagerealm.Attachment();
        attachment.setTitle("sample.jpg");
        attachment.setMimeType("image/jpeg");
        var encrypted = new EncryptedFileStorage.EncryptedFile(EncryptedFileCipher.newParameters(), 12, new byte[32]);
        var sharing = ProtectedAttachmentMetadata.createSharing(attachment, encrypted, "https://example.org/ciphertext.bin");
        var metadata = sharing.getFirstElement("file", ProtectedAttachmentMetadata.FILE_METADATA);
        assertEquals("sample.jpg", metadata.getFirstElement("name").getText());
        assertEquals("image/jpeg", metadata.getFirstElement("media-type").getText());
        assertEquals(12, ProtectedAttachmentMetadata.download(sharing).size());
        org.junit.Assert.assertTrue(EncryptedFileSource.isProtectedFileSharing(sharing));
    }
}
