package com.xabber.android.data.call;

import java.util.Locale;
import org.jivesoftware.smack.packet.StandardExtensionElement;

/** XEP-0320 binding between SDP fingerprint/setup attributes and the ICE transport. */
public final class JingleFingerprint {
    public static final String NAMESPACE = "urn:xmpp:jingle:apps:dtls:0";
    private final String hash;
    private final String fingerprint;
    private final String role;

    private JingleFingerprint(String hash, String fingerprint, String role) {
        this.hash = hash;
        this.fingerprint = fingerprint;
        this.role = role;
    }

    public static JingleFingerprint fromSdp(String fingerprintLine, String setupLine) {
        if (fingerprintLine == null || !fingerprintLine.startsWith("a=fingerprint:")
                || setupLine == null || !setupLine.startsWith("a=setup:")) return null;
        String[] parts = fingerprintLine.substring(14).split(" +", 2);
        return parts.length == 2 ? parse(parts[0], parts[1], setupLine.substring(8)) : null;
    }

    public static JingleFingerprint fromElement(StandardExtensionElement element) {
        if (element == null || !NAMESPACE.equals(element.getNamespace())
                || !"fingerprint".equals(element.getElementName())) return null;
        return parse(element.getAttributeValue("hash"), element.getText(), element.getAttributeValue("setup"));
    }

    private static JingleFingerprint parse(String hash, String fingerprint, String role) {
        if (hash == null || fingerprint == null || role == null || !role.matches("actpass|active|passive")) return null;
        hash = hash.toLowerCase(Locale.ROOT);
        int octets;
        switch (hash) {
            case "sha-256": octets = 32; break;
            case "sha-384": octets = 48; break;
            case "sha-512": octets = 64; break;
            default: return null;
        }
        if (fingerprint.length() != 3 * octets - 1 || !fingerprint.matches("[A-Fa-f0-9]{2}(:[A-Fa-f0-9]{2})+")) return null;
        return new JingleFingerprint(hash, fingerprint.toUpperCase(Locale.ROOT), role);
    }

    public StandardExtensionElement toElement() {
        return StandardExtensionElement.builder("fingerprint", NAMESPACE)
                .addAttribute("hash", hash).addAttribute("setup", role).setText(fingerprint).build();
    }

    public String toSdp() {
        return "a=fingerprint:" + hash + " " + fingerprint + "\r\na=setup:" + role + "\r\n";
    }
}
