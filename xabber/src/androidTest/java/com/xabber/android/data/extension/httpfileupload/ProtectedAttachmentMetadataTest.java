package com.xabber.android.data.extension.httpfileupload;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.security.StorageSecurityException;

import java.nio.charset.StandardCharsets;

import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class ProtectedAttachmentMetadataTest {
    @Test
    public void protectsMetadataAndRejectsReplacingAnAttachmentsKey() throws Exception {
        Attachment first = new Attachment();
        Attachment other = new Attachment();
        var source = new EncryptedFileSource("https://example.test/xep-0448", EncryptedFileCipher.newParameters());
        var sharing = StandardExtensionElement.builder("file-sharing", EncryptedFileSource.SHARING)
                .addElement(StandardExtensionElement.builder("sources", EncryptedFileSource.SHARING)
                        .addElement(source.toEncryptedPayload()).build()).build();

        assertNull(ProtectedAttachmentMetadata.open(first));
        byte[] sealed = ProtectedAttachmentMetadata.seal(first, sharing);
        first.setProtectedSource(sealed);
        assertFalse(new String(sealed, StandardCharsets.ISO_8859_1).contains("example.test"));
        var decoded = ProtectedAttachmentMetadata.open(first);
        assertTrue(EncryptedFileSource.isProtectedFileSharing(decoded));
        var restored = EncryptedFileSource.fromEncryptedPayload(decoded
                .getFirstElement("sources", EncryptedFileSource.SHARING)
                .getFirstElement("encrypted", EncryptedFileSource.NAMESPACE));
        assertArrayEquals(source.parameters().key(), restored.parameters().key());
        other.setProtectedSource(sealed);
        assertThrows(StorageSecurityException.class, () -> ProtectedAttachmentMetadata.open(other));
    }
}
