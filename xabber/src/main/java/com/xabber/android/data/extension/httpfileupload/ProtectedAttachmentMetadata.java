package com.xabber.android.data.extension.httpfileupload;

import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.security.KeystoreCipher;
import com.xabber.android.service.AttachmentStorage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Base64;

import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.util.PacketParserUtils;

/** Local protected storage for metadata from an authenticated XEP-0448 attachment. */
public final class ProtectedAttachmentMetadata {
    static final String FILE_METADATA = "urn:xmpp:file:metadata:0";
    private static final String HASHES = "urn:xmpp:hashes:2";
    private ProtectedAttachmentMetadata() {}

    static byte[] seal(Attachment attachment, StandardExtensionElement sharing) throws IOException {
        validate(sharing);
        byte[] clear = sharing.toXML().toString().getBytes(StandardCharsets.UTF_8);
        try {
            return KeystoreCipher.seal(clear, purpose(attachment));
        } finally {
            Arrays.fill(clear, (byte) 0);
        }
    }

    public static StandardExtensionElement open(Attachment attachment) throws IOException {
        byte[] sealed = attachment.getProtectedSource();
        if (sealed == null) return null;
        byte[] clear = KeystoreCipher.open(sealed, purpose(attachment));
        try {
            var parser = PacketParserUtils.getParserFor(new String(clear, StandardCharsets.UTF_8));
            var sharing = StandardExtensionElementProvider.INSTANCE.parse(parser, parser.getDepth(), XmlEnvironment.EMPTY);
            validate(sharing);
            return sharing;
        } catch (Exception malformed) {
            throw new IOException("Invalid protected attachment metadata");
        } finally {
            Arrays.fill(clear, (byte) 0);
        }
    }

    static StandardExtensionElement createSharing(Attachment attachment, EncryptedFileStorage.EncryptedFile encrypted,
                                                   String downloadUrl) throws IOException {
        var source = new EncryptedFileSource(downloadUrl, encrypted.parameters());
        var hash = StandardExtensionElement.builder("hash", HASHES).addAttribute("algo", "sha-256")
                .setText(Base64.getEncoder().encodeToString(encrypted.sha256())).build();
        var file = StandardExtensionElement.builder("file", FILE_METADATA)
                .addElement("name", AttachmentStorage.safeFileName(attachment.getTitle()))
                .addElement("size", Long.toString(encrypted.size()))
                .addElement(hash);
        if (attachment.getMimeType() != null) file.addElement("media-type", attachment.getMimeType());
        return StandardExtensionElement.builder("file-sharing", EncryptedFileSource.SHARING)
                .addElement(file.build())
                .addElement(StandardExtensionElement.builder("sources", EncryptedFileSource.SHARING)
                        .addElement(source.toEncryptedPayload()).build())
                .build();
    }

    public static Upload prepareUpload(Path input, Path ciphertext, Path privateWorkDirectory)
            throws IOException, GeneralSecurityException {
        return new Upload(EncryptedFileStorage.encrypt(input, ciphertext, privateWorkDirectory));
    }

    public static final class Upload {
        private final EncryptedFileStorage.EncryptedFile encrypted;

        private Upload(EncryptedFileStorage.EncryptedFile encrypted) {
            this.encrypted = encrypted;
        }

        public byte[] seal(Attachment attachment, String downloadUrl) throws IOException {
            return ProtectedAttachmentMetadata.seal(attachment, createSharing(attachment, encrypted, downloadUrl));
        }
    }

    public static Download prepareDownload(Attachment attachment) throws IOException {
        StandardExtensionElement sharing = open(attachment);
        return sharing == null ? null : download(sharing);
    }

    static Download download(StandardExtensionElement sharing) throws IOException {
        StandardExtensionElement metadata = sharing.getFirstElement("file", FILE_METADATA);
        StandardExtensionElement sources = sharing.getFirstElement("sources", EncryptedFileSource.SHARING);
        if (metadata == null || sources == null) throw new IOException("Missing protected attachment metadata");
        long size;
        byte[] hash = null;
        try {
            var sizeElement = metadata.getFirstElement("size", FILE_METADATA);
            size = sizeElement == null ? -1 : Long.parseLong(sizeElement.getText());
            for (var child : metadata.getElements()) {
                if ("hash".equals(child.getElementName()) && HASHES.equals(child.getNamespace())
                        && "sha-256".equals(child.getAttributeValue("algo"))) {
                    if (hash != null || child.getText() == null) throw new IOException("Ambiguous attachment hash");
                    hash = Base64.getDecoder().decode(child.getText());
                }
            }
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Invalid protected attachment size or hash");
        }
        if (size < 0 || size > AttachmentStorage.MAX_ATTACHMENT_BYTES || hash == null || hash.length != 32) {
            throw new IOException("Missing protected attachment size or SHA-256");
        }
        var source = sources.getFirstElement("encrypted", EncryptedFileSource.NAMESPACE);
        if (source == null) throw new IOException("Missing encrypted file source");
        return new Download(EncryptedFileSource.fromEncryptedPayload(source), size, hash);
    }

    public static final class Download {
        private final EncryptedFileSource source;
        private final long size;
        private final byte[] hash;

        private Download(EncryptedFileSource source, long size, byte[] hash) {
            this.source = source;
            this.size = size;
            this.hash = hash;
        }

        public okhttp3.HttpUrl url() { return source.url(); }
        public long size() { return size; }
        public long maxDownloadBytes() { return AttachmentStorage.MAX_ATTACHMENT_BYTES + 16; }

        public void decrypt(Path input, Path output, Path privateWorkDirectory)
                throws IOException, GeneralSecurityException {
            EncryptedFileStorage.decrypt(input, output, privateWorkDirectory, source.parameters(), size, hash);
        }
    }

    private static void validate(StandardExtensionElement sharing) throws IOException {
        if (!EncryptedFileSource.isProtectedFileSharing(sharing)) {
            throw new IOException("Unsupported encrypted attachment source");
        }
    }

    private static String purpose(Attachment attachment) {
        return "protected-attachment:" + attachment.getUniqueId();
    }
}
