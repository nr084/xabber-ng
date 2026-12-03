package com.xabber.android.data.connection;

import java.net.IDN;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import javax.net.ssl.SSLSession;

/** Strict service-identity verification, separate from platform chain validation. */
public final class CustomDomainVerifier implements CustomHostnameVerifier {
    @Override
    public boolean verify(String domain, SSLSession session) {
        if (domain == null || session == null) return false;
        try {
            Certificate[] chain = session.getPeerCertificates();
            if (chain.length == 0 || !(chain[0] instanceof X509Certificate)) return false;
            X509Certificate leaf = (X509Certificate) chain[0];
            return matchesIdentity(domain, leaf);
        } catch (Exception invalidCertificate) {
            return false;
        }
    }

    static boolean matchesIdentity(String domain, X509Certificate leaf) {
        try {
            leaf.checkValidity();
            Collection<List<?>> names = leaf.getSubjectAlternativeNames();
            if (names == null) return false;
            for (List<?> name : names) {
                if (name.size() >= 2 && Integer.valueOf(2).equals(name.get(0))
                        && name.get(1) instanceof String
                        && matchesDnsName(domain, (String) name.get(1))) return true;
            }
            // No CN fallback; self-signed certificates gain no special privilege.
            return false;
        } catch (Exception invalidCertificate) {
            return false;
        }
    }

    public boolean verify(String domain, String ignoredSrvTarget, SSLSession session) {
        return verify(domain, session);
    }

    static boolean matchesDnsName(String reference, String presented) {
        try {
            if (reference == null || presented == null || reference.isEmpty() || presented.isEmpty()) return false;
            String host = normalize(reference);
            if (!presented.startsWith("*.")) return host.equals(normalize(presented));
            String suffix = normalize(presented.substring(2));
            // A wildcard matches exactly one complete leftmost label. Refuse
            // wildcards for a top-level domain and never match an IP address.
            if (!suffix.contains(".") || host.matches("[0-9.]+")) return false;
            int dot = host.indexOf('.');
            return dot > 0 && host.substring(dot + 1).equals(suffix);
        } catch (IllegalArgumentException invalidName) {
            return false;
        }
    }

    private static String normalize(String value) {
        if (value.endsWith(".")) value = value.substring(0, value.length() - 1);
        return IDN.toASCII(value, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
    }
}
