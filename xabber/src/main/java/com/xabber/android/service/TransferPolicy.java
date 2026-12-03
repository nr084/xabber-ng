/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.service;

import java.io.IOException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import okhttp3.HttpUrl;

/** Untrusted XMPP attachment URLs and upload headers cross an HTTP security boundary. */
public final class TransferPolicy {
    private TransferPolicy() { }

    public static HttpUrl secureUrl(String value) throws IOException {
        HttpUrl url = value == null ? null : HttpUrl.parse(value);
        if (url == null || !"https".equals(url.scheme()) || !url.username().isEmpty()
                || !url.password().isEmpty() || url.fragment() != null) {
            throw new IOException("Attachment URLs must use HTTPS without embedded credentials or fragments");
        }
        return url;
    }

    /** XEP-0363 permits only Authorization, Cookie and Expires in a server-provided slot. */
    public static void validateUploadHeaders(Map<String, String> headers) throws IOException {
        Set<String> seen = new HashSet<>();
        for (Map.Entry<String, String> header : headers.entrySet()) {
            String name = header.getKey();
            String normalized = name == null ? "" : name.toLowerCase(Locale.ROOT);
            String value = header.getValue();
            if (!("authorization".equals(normalized) || "cookie".equals(normalized)
                    || "expires".equals(normalized)) || !seen.add(normalized) || value == null) {
                throw new IOException("The upload service supplied an invalid HTTP header");
            }
            for (int i = 0; i < value.length(); i++) {
                char character = value.charAt(i);
                if ((character < 0x20 && character != '\t') || character >= 0x7f) {
                    throw new IOException("The upload service supplied an invalid HTTP header value");
                }
            }
        }
    }
}
