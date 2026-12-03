package com.xabber.android.data.call;

import org.jivesoftware.smack.packet.StandardExtensionElement;
import java.util.UUID;

/** Converts UDP candidates between WebRTC SDP and XEP-0176 transport children. */
public final class JingleIceCandidate {
    public static final String NAMESPACE = "urn:xmpp:jingle:transports:ice-udp:1";

    private JingleIceCandidate() {}

    public static StandardExtensionElement fromSdp(String line) {
        if (line == null || !line.startsWith("candidate:") || line.contains("\n") || line.contains("\r")) return null;
        String[] parts = line.substring(10).split(" +");
        if (parts.length < 8 || parts.length % 2 != 0 || !parts[6].equals("typ")
                || !parts[2].equalsIgnoreCase("udp")) return null;
        StandardExtensionElement.Builder candidate = StandardExtensionElement.builder("candidate", NAMESPACE)
                .addAttribute("id", "c" + UUID.randomUUID())
                .addAttribute("foundation", parts[0]).addAttribute("component", parts[1])
                .addAttribute("protocol", "udp").addAttribute("priority", parts[3])
                .addAttribute("ip", parts[4]).addAttribute("port", parts[5]).addAttribute("type", parts[7]);
        String generation = "0";
        for (int i = 8; i < parts.length; i += 2) {
            String value = parts[i + 1];
            switch (parts[i]) {
                case "generation": generation = value; break;
                case "raddr": candidate.addAttribute("rel-addr", value); break;
                case "rport": candidate.addAttribute("rel-port", value); break;
                case "network":
                case "network-id":
                    if (number(value, 0, 255)) candidate.addAttribute("network", value);
                    break;
            }
        }
        StandardExtensionElement result = candidate.addAttribute("generation", generation).build();
        return toSdp(result) == null ? null : result;
    }

    public static String toSdp(StandardExtensionElement candidate) {
        if (candidate == null || !"candidate".equals(candidate.getElementName())
                || !NAMESPACE.equals(candidate.getNamespace())) return null;
        String foundation = candidate.getAttributeValue("foundation");
        String component = candidate.getAttributeValue("component");
        String priority = candidate.getAttributeValue("priority");
        String ip = candidate.getAttributeValue("ip");
        String port = candidate.getAttributeValue("port");
        String type = candidate.getAttributeValue("type");
        String generation = candidate.getAttributeValue("generation");
        if (foundation == null || !foundation.matches("[a-zA-Z0-9+/]{1,32}")
                || !"udp".equalsIgnoreCase(candidate.getAttributeValue("protocol"))
                || !number(component, 1, 255) || !number(priority, 1, 0xffffffffL)
                || !address(ip) || !number(port, 1, 65535) || !number(generation, 0, 255)
                || type == null || !type.matches("host|srflx|prflx|relay")) return null;
        StringBuilder sdp = new StringBuilder("candidate:").append(foundation).append(' ').append(component)
                .append(" udp ").append(priority).append(' ').append(ip).append(' ').append(port)
                .append(" typ ").append(type);
        String related = candidate.getAttributeValue("rel-addr");
        String relatedPort = candidate.getAttributeValue("rel-port");
        if (related != null) {
            if (!address(related)) return null;
            sdp.append(" raddr ").append(related);
        }
        if (relatedPort != null) {
            if (!number(relatedPort, 0, 65535)) return null;
            sdp.append(" rport ").append(relatedPort);
        }
        sdp.append(" generation ").append(generation);
        String network = candidate.getAttributeValue("network");
        if (network != null && number(network, 0, 255)) sdp.append(" network-id ").append(network);
        return sdp.toString();
    }

    private static boolean address(String value) {
        if (value == null || !value.matches("[0-9A-Fa-f:.]+")) return false;
        int family = value.contains(":") ? android.system.OsConstants.AF_INET6 : android.system.OsConstants.AF_INET;
        return android.system.Os.inet_pton(family, value) != null;
    }

    private static boolean number(String text, int min, long max) {
        if (text == null || !text.matches("[0-9]{1,10}")) return false;
        long value = Long.parseLong(text);
        return value >= min && value <= max;
    }
}
