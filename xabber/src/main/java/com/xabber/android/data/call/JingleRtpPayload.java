package com.xabber.android.data.call;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jivesoftware.smack.packet.StandardExtensionElement;

/** Maps an SDP rtpmap and its named fmtp parameters to an XEP-0167 payload-type. */
public final class JingleRtpPayload {
    private static final String NS = JingleInvitation.RTP;
    private static final Pattern MAP = Pattern.compile("a=rtpmap:([0-9]{1,3}) ([A-Za-z0-9._+-]+)/([1-9][0-9]{0,8})(?:/([1-9][0-9]{0,2}))?");

    private JingleRtpPayload() {}

    static String g711Name(String id) {
        switch (id) {
            case "0": return "PCMU";
            case "8": return "PCMA";
            default: return null;
        }
    }

    public static StandardExtensionElement fromSdp(String map, String fmtp) {
        if (map == null) return null;
        Matcher m = MAP.matcher(map);
        if (!m.matches() || Integer.parseInt(m.group(1)) > 127) return null;
        StandardExtensionElement.Builder payload = StandardExtensionElement.builder("payload-type", NS)
                .addAttribute("id", m.group(1)).addAttribute("name", m.group(2)).addAttribute("clockrate", m.group(3));
        if (m.group(4) != null) payload.addAttribute("channels", m.group(4));
        if (fmtp != null) {
            String prefix = "a=fmtp:" + m.group(1) + " ";
            if (!fmtp.startsWith(prefix) || fmtp.contains("\r") || fmtp.contains("\n")) return null;
            for (String part : fmtp.substring(prefix.length()).split(";")) {
                String[] pair = part.trim().split("=", 2);
                if (pair.length != 2 || !validParameter(pair[0], pair[1])) return null;
                payload.addElement(StandardExtensionElement.builder("parameter", NS)
                        .addAttribute("name", pair[0]).addAttribute("value", pair[1]).build());
            }
        }
        return payload.build();
    }

    public static String toSdp(StandardExtensionElement payload) {
        if (payload == null || !NS.equals(payload.getNamespace()) || !"payload-type".equals(payload.getElementName())) return null;
        String id = payload.getAttributeValue("id");
        String name = payload.getAttributeValue("name");
        if (id == null) return null;
        String clockrate = payload.getAttributeValue("clockrate");
        String g711 = g711Name(id);
        if (g711 != null) {
            if (name == null) name = g711;
            if (clockrate == null && g711.equalsIgnoreCase(name)) clockrate = "8000";
        }
        if (name == null || clockrate == null) return null;
        String map = "a=rtpmap:" + id + " " + name + "/" + clockrate;
        String channels = payload.getAttributeValue("channels");
        if (channels != null) map += "/" + channels;
        if (!MAP.matcher(map).matches() || Integer.parseInt(id) > 127) return null;
        List<String> parameters = new ArrayList<>();
        for (StandardExtensionElement child : payload.getElements()) {
            if (!NS.equals(child.getNamespace()) || !"parameter".equals(child.getElementName())) continue;
            String key = child.getAttributeValue("name");
            String value = child.getAttributeValue("value");
            if (!validParameter(key, value)) return null;
            parameters.add(key + "=" + value);
        }
        return map + "\r\n" + (parameters.isEmpty() ? "" : "a=fmtp:" + id + " " + String.join(";", parameters) + "\r\n");
    }

    private static boolean validParameter(String key, String value) {
        return key != null && key.matches("[A-Za-z0-9._-]+") && value != null
                && value.matches("[\\x20-\\x3a\\x3c-\\x7e]+");
    }
}
