package com.xabber.android.data.extension.httpfileupload;

import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.provider.ProviderManager;
import org.jivesoftware.smackx.httpfileupload.element.FileTooLargeError;
import org.jivesoftware.smackx.httpfileupload.element.FileTooLargeError_V0_2;

public final class UploadSizeError {
    private UploadSizeError() {}

    public static void registerProvider() {
        // Smack's default provider requires max-file-size even though XEP-0363 makes it optional.
        ProviderManager.addExtensionProvider(FileTooLargeError.ELEMENT, FileTooLargeError.NAMESPACE,
                StandardExtensionElementProvider.INSTANCE);
        ProviderManager.addExtensionProvider(FileTooLargeError.ELEMENT, FileTooLargeError_V0_2.NAMESPACE,
                StandardExtensionElementProvider.INSTANCE);
    }

    /** Returns null for other errors, zero for an unknown limit, or the limit in bytes. */
    public static Long getLimit(StanzaError error) {
        if (error == null) return null;
        var extension = error.getExtension(FileTooLargeError.ELEMENT, FileTooLargeError.NAMESPACE);
        if (extension == null) {
            extension = error.getExtension(FileTooLargeError.ELEMENT, FileTooLargeError_V0_2.NAMESPACE);
        }
        if (extension == null) return null;
        if (extension instanceof FileTooLargeError typed) return Math.max(0, typed.getMaxFileSize());
        if (extension instanceof StandardExtensionElement element) {
            var size = element.getFirstElement("max-file-size", element.getNamespace());
            if (size != null) return parseLimit(size.getText());
        }
        return 0L;
    }

    public static long parseLimit(String text) {
        if (text == null) return 0;
        try {
            return Math.max(0, Long.parseLong(text.trim()));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
