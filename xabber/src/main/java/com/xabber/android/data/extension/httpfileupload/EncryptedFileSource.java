package com.xabber.android.data.extension.httpfileupload;

import com.xabber.android.service.TransferPolicy;

import java.io.IOException;
import java.util.Base64;

import org.jivesoftware.smack.packet.StandardExtensionElement;

import okhttp3.HttpUrl;

/** Encrypted source whose key and IV belong inside an end-to-end encrypted stanza. */
public final class EncryptedFileSource {
    static final String NAMESPACE = "urn:xmpp:esfs:0";
    public static final String SHARING = "urn:xmpp:sfs:0";
    private static final String URL_DATA = "http://jabber.org/protocol/url-data";

    private final HttpUrl url;
    private final EncryptedFileCipher.Parameters parameters;

    EncryptedFileSource(String url, EncryptedFileCipher.Parameters parameters) throws IOException {
        this.url = TransferPolicy.secureUrl(url);
        this.parameters = java.util.Objects.requireNonNull(parameters);
    }

    HttpUrl url() {
        return url;
    }

    EncryptedFileCipher.Parameters parameters() {
        return parameters;
    }

    StandardExtensionElement toEncryptedPayload() {
        StandardExtensionElement urls = StandardExtensionElement.builder("sources", SHARING)
                .addElement(StandardExtensionElement.builder("url-data", URL_DATA)
                        .addAttribute("target", url.toString()).build())
                .build();
        Base64.Encoder encoder = Base64.getEncoder();
        return StandardExtensionElement.builder("encrypted", NAMESPACE)
                .addAttribute("cipher", EncryptedFileCipher.NAMESPACE)
                .addElement("key", encoder.encodeToString(parameters.key()))
                .addElement("iv", encoder.encodeToString(parameters.iv()))
                .addElement(urls)
                .build();
    }

    static EncryptedFileSource fromEncryptedPayload(StandardExtensionElement element) throws IOException {
        if (!"encrypted".equals(element.getElementName()) || !NAMESPACE.equals(element.getNamespace())
                || !EncryptedFileCipher.NAMESPACE.equals(element.getAttributeValue("cipher"))) {
            throw new IOException("Unsupported encrypted file source");
        }
        Base64.Decoder decoder = Base64.getDecoder();
        EncryptedFileCipher.Parameters parameters;
        try {
            parameters = new EncryptedFileCipher.Parameters(decoder.decode(requiredText(element, "key")),
                    decoder.decode(requiredText(element, "iv")));
        } catch (IllegalArgumentException malformed) {
            throw new IOException("Invalid encrypted file key or IV");
        }
        StandardExtensionElement sources = element.getFirstElement("sources", SHARING);
        if (sources != null) {
            for (StandardExtensionElement source : sources.getElements()) {
                if (!"url-data".equals(source.getElementName()) || !URL_DATA.equals(source.getNamespace())) continue;
                try {
                    return new EncryptedFileSource(source.getAttributeValue("target"), parameters);
                } catch (IOException unsupported) {
                    // A sender may list several mirrors. Only accept HTTPS sources.
                }
            }
        }
        throw new IOException("Missing HTTPS source for encrypted file");
    }

    public static boolean isProtectedFileSharing(StandardExtensionElement sharing) {
        if (!"file-sharing".equals(sharing.getElementName()) || !SHARING.equals(sharing.getNamespace())) return false;
        StandardExtensionElement sources = sharing.getFirstElement("sources", SHARING);
        if (sources == null || sources.getElements().isEmpty()) return false;
        for (StandardExtensionElement source : sources.getElements()) {
            try {
                fromEncryptedPayload(source);
            } catch (IOException unsupported) {
                return false;
            }
        }
        return true;
    }

    private static String requiredText(StandardExtensionElement element, String name) throws IOException {
        String text = null;
        for (StandardExtensionElement child : element.getElements()) {
            if (!name.equals(child.getElementName()) || !NAMESPACE.equals(child.getNamespace())) continue;
            if (text != null || child.getText() == null || child.getText().isEmpty()) {
                throw new IOException("Invalid encrypted file parameters");
            }
            text = child.getText();
        }
        if (text == null) throw new IOException("Missing encrypted file parameters");
        return text;
    }
}
