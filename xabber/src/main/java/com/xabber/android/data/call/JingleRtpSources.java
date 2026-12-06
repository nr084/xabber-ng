/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.call;

import org.jivesoftware.smack.packet.StandardExtensionElement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** Maps SDP synchronization sources and source groups to XEP-0339. */
final class JingleRtpSources {
    private static final String NAMESPACE = "urn:xmpp:jingle:apps:rtp:ssma:0";
    private static final String SOURCE_LINE = "a=ssrc:";
    private static final String GROUP_LINE = "a=ssrc-group:";

    private JingleRtpSources() {}

    static void fromSdp(String[] lines, StandardExtensionElement.Builder description) {
        Map<String, StandardExtensionElement.Builder> sources = new LinkedHashMap<>();
        for (String line : lines) {
            if (line.startsWith(SOURCE_LINE)) {
                String[] fields = line.substring(SOURCE_LINE.length()).split(" ", 2);
                if (fields.length != 2 || !validId(fields[0])) continue;
                String[] param = fields[1].split(":", 2);
                String value = param.length == 2 ? param[1] : null;
                if (!validToken(param[0]) || !validValue(value)) continue;
                var source = sources.computeIfAbsent(fields[0], JingleRtpSources::source);
                var parameter = StandardExtensionElement.builder("parameter", NAMESPACE)
                        .addAttribute("name", param[0]);
                if (value != null) parameter.addAttribute("value", value);
                source.addElement(parameter.build());
            } else if (line.startsWith(GROUP_LINE)) {
                String[] fields = line.substring(GROUP_LINE.length()).split(" +");
                if (fields.length < 2 || !validToken(fields[0])) continue;
                var group = StandardExtensionElement.builder("ssrc-group", NAMESPACE)
                        .addAttribute("semantics", fields[0]);
                boolean valid = true;
                for (int i = 1; i < fields.length; i++) {
                    if (!validId(fields[i])) {
                        valid = false;
                        break;
                    }
                    group.addElement(source(fields[i]).build());
                }
                if (valid) description.addElement(group.build());
            }
        }
        for (var source : sources.values()) description.addElement(source.build());
    }

    static void appendSdp(StandardExtensionElement description, StringBuilder sdp) {
        for (var child : description.getElements()) {
            if (!NAMESPACE.equals(child.getNamespace())) continue;
            if ("source".equals(child.getElementName())) {
                String id = child.getAttributeValue("ssrc");
                if (!validId(id)) continue;
                for (var parameter : child.getElements()) {
                    if (!"parameter".equals(parameter.getElementName())
                            || !NAMESPACE.equals(parameter.getNamespace())) continue;
                    String name = parameter.getAttributeValue("name");
                    String value = parameter.getAttributeValue("value");
                    if (!validToken(name) || !validValue(value)) continue;
                    sdp.append(SOURCE_LINE).append(id).append(' ').append(name);
                    if (value != null) sdp.append(':').append(value);
                    sdp.append("\r\n");
                }
            } else if ("ssrc-group".equals(child.getElementName())) {
                String semantics = child.getAttributeValue("semantics");
                if (!validToken(semantics)) continue;
                var members = new ArrayList<String>();
                for (var member : child.getElements()) {
                    String id = member.getAttributeValue("ssrc");
                    if (!"source".equals(member.getElementName()) || !NAMESPACE.equals(member.getNamespace())
                            || !validId(id)) {
                        members.clear();
                        break;
                    }
                    members.add(id);
                }
                if (!members.isEmpty()) {
                    sdp.append(GROUP_LINE).append(semantics).append(' ').append(String.join(" ", members))
                            .append("\r\n");
                }
            }
        }
    }

    private static StandardExtensionElement.Builder source(String id) {
        return StandardExtensionElement.builder("source", NAMESPACE).addAttribute("ssrc", id);
    }

    private static boolean validId(String id) {
        return id != null && id.matches("[0-9]{1,10}") && Long.parseLong(id) <= 0xffff_ffffL;
    }

    private static boolean validToken(String value) {
        return value != null && value.matches("[A-Za-z0-9_-]{1,64}");
    }

    private static boolean validValue(String value) {
        return value == null || value.matches("[ -~]{0,1024}");
    }
}
