/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.call;

import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.jingle.element.Jingle;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class JingleGrouping {
    static final String NAMESPACE = "urn:xmpp:jingle:apps:grouping:0";
    private static final String BUNDLE_LINE = "a=group:BUNDLE ";

    private JingleGrouping() {}

    static void fromSdp(Jingle stanza, String session, Set<String> mids) {
        boolean found = false;
        for (String line : session.split("\n")) {
            if (!line.startsWith(BUNDLE_LINE)) continue;
            if (found) throw new IllegalArgumentException("Repeated BUNDLE group");
            var members = List.of(line.substring(BUNDLE_LINE.length()).trim().split(" +"));
            validate(members, mids);
            var group = StandardExtensionElement.builder("group", NAMESPACE).addAttribute("semantics", "BUNDLE");
            for (String member : members) {
                group.addElement(StandardExtensionElement.builder("content", NAMESPACE)
                        .addAttribute("name", member).build());
            }
            stanza.addExtension(group.build());
            found = true;
        }
    }

    static String toSdp(Jingle stanza, Set<String> mids) {
        List<String> members = null;
        for (var extension : stanza.getExtensions("group", NAMESPACE)) {
            if (!(extension instanceof StandardExtensionElement group)
                    || !"BUNDLE".equals(group.getAttributeValue("semantics"))) continue;
            if (members != null) throw new IllegalArgumentException("Repeated BUNDLE group");
            members = new ArrayList<>();
            for (var content : group.getElements()) {
                if (!"content".equals(content.getElementName()) || !NAMESPACE.equals(content.getNamespace())) {
                    throw new IllegalArgumentException("Invalid BUNDLE member");
                }
                members.add(content.getAttributeValue("name"));
            }
            validate(members, mids);
        }
        return members == null ? "" : BUNDLE_LINE + String.join(" ", members) + "\r\n";
    }

    private static void validate(List<String> members, Set<String> mids) {
        if (members.isEmpty() || !mids.containsAll(members) || new HashSet<>(members).size() != members.size()) {
            throw new IllegalArgumentException("Invalid BUNDLE membership");
        }
    }
}
