/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import com.xabber.android.service.AttachmentStorage;
import org.jivesoftware.smack.packet.StandardExtensionElement;

import java.util.Base64;

/** Description of a size-bounded XEP-0234 offer with a precomputed SHA-256. */
record JingleFileOffer(String name, String mediaType, long size, String sha256) {
    static final String NAMESPACE = "urn:xmpp:jingle:apps:file-transfer:5";
    private static final String HASHES = "urn:xmpp:hashes:2";

    JingleFileOffer {
        name = AttachmentStorage.safeFileName(name);
        if (mediaType == null || mediaType.isBlank()) mediaType = "application/octet-stream";
        if (size < 0 || size > AttachmentStorage.MAX_ATTACHMENT_BYTES) {
            throw new IllegalArgumentException("Invalid offered file size");
        }
        if (sha256 == null || Base64.getDecoder().decode(sha256).length != 32) {
            throw new IllegalArgumentException("Invalid SHA-256 for offered file");
        }
    }

    StandardExtensionElement description() {
        var hash = StandardExtensionElement.builder("hash", HASHES)
                .addAttribute("algo", "sha-256").setText(sha256).build();
        var file = StandardExtensionElement.builder("file", NAMESPACE)
                .addElement("media-type", mediaType)
                .addElement("name", name)
                .addElement("size", Long.toString(size))
                .addElement(hash).build();
        return StandardExtensionElement.builder("description", NAMESPACE).addElement(file).build();
    }

    static JingleFileOffer parse(StandardExtensionElement description) {
        if (!"description".equals(description.getElementName()) || !NAMESPACE.equals(description.getNamespace())) {
            throw new IllegalArgumentException("Unsupported Jingle file description");
        }
        var file = description.getFirstElement("file", NAMESPACE);
        if (file == null || file.getFirstElement("range", NAMESPACE) != null) {
            throw new IllegalArgumentException("Missing or ranged file offer");
        }
        String digest = null;
        for (var hash : file.getElements()) {
            if (!"hash".equals(hash.getElementName()) || !HASHES.equals(hash.getNamespace())
                    || !"sha-256".equals(hash.getAttributeValue("algo"))) continue;
            if (digest != null || hash.getText() == null) {
                throw new IllegalArgumentException("Ambiguous SHA-256 for offered file");
            }
            digest = hash.getText();
        }
        return new JingleFileOffer(text(file, "name"), text(file, "media-type"),
                Long.parseLong(text(file, "size")), digest);
    }

    private static String text(StandardExtensionElement file, String name) {
        var element = file.getFirstElement(name, NAMESPACE);
        return element == null ? null : element.getText();
    }
}
