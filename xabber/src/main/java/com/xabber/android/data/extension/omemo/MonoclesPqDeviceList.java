/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.XmlEnvironment;
import org.jivesoftware.smack.parsing.StandardExtensionElementProvider;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.pubsub.ItemsExtension;
import org.jivesoftware.smackx.pubsub.PayloadItem;
import org.jivesoftware.smackx.pubsub.PubSubElementType;
import org.jivesoftware.smackx.pubsub.packet.PubSub;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.Jid;

final class MonoclesPqDeviceList {
    static final String NAMESPACE = "urn:monocles:omemo-pq:1";
    static final String NODE = NAMESPACE + ":devices";
    private static final int MAX_DEVICES = 128;

    private MonoclesPqDeviceList() {}

    static List<Integer> fetch(XMPPConnection connection, EntityBareJid peer) throws Exception {
        IQ response = connection.createStanzaCollectorAndSend(request(peer)).nextResultOrThrow();
        var local = connection.getUser();
        if (!(response instanceof PubSub pubsub)
                || !matchesDirectorySender(peer, local == null ? null : local.asBareJid(), response.getFrom())) {
            throw new IOException("Unexpected Monocles PQ directory response");
        }
        return parse(pubsub.getExtension(PubSubElementType.ITEMS));
    }

    static boolean matchesDirectorySender(EntityBareJid requested, Jid local, Jid sender) {
        // The authenticated server may omit "from" on an IQ result for our own account.
        return requested.equals(sender) || (sender == null && requested.equals(local));
    }

    static PubSub request(EntityBareJid peer) {
        var items = new ItemsExtension(ItemsExtension.ItemsElementType.items, NODE, List.of());
        return PubSub.createPubsubPacket(peer, IQ.Type.get, items);
    }

    static StandardExtensionElement includeLocal(List<Integer> current, int localDevice) throws IOException {
        var ids = new java.util.LinkedHashSet<>(current);
        ids.add(localDevice);
        if (ids.size() > MAX_DEVICES || ids.stream().anyMatch(id -> id <= 0)) {
            throw new IOException("Invalid Monocles PQ device list");
        }
        var devices = StandardExtensionElement.builder("devices", NAMESPACE);
        for (int id : ids) {
            devices.addElement(StandardExtensionElement.builder("device", NAMESPACE)
                    .addAttribute("id", Integer.toString(id)).build());
        }
        return devices.build();
    }

    // A PEP device list advertises candidates. It does not authenticate their keys.
    static List<Integer> parse(ItemsExtension response) throws Exception {
        if (response == null || !NODE.equals(response.getNode()) || response.getItems() == null) {
            throw new IOException("Unexpected Monocles PQ device list");
        }
        var items = response.getItems();
        if (items.isEmpty()) return List.of();
        if (items.size() != 1 || !(items.get(0) instanceof PayloadItem<?> item)
                || !"current".equals(item.getId())
                || item.getPayload() == null) {
            throw new IOException("Unexpected Monocles PQ device list item");
        }
        var parser = PacketParserUtils.getParserFor(item.getPayload().toXML().toString());
        if (!"devices".equals(parser.getName()) || !NAMESPACE.equals(parser.getNamespace())) {
            throw new IOException("Unexpected Monocles PQ device list payload");
        }
        var payload = StandardExtensionElementProvider.INSTANCE.parse(
                parser, parser.getDepth(), XmlEnvironment.EMPTY);
        if (payload.getElements().size() > MAX_DEVICES) {
            throw new IOException("Too many Monocles PQ devices");
        }
        List<Integer> result = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (StandardExtensionElement device : payload.getElements()) {
            if (!"device".equals(device.getElementName()) || !NAMESPACE.equals(device.getNamespace())) {
                throw new IOException("Unexpected Monocles PQ device entry");
            }
            String value = device.getAttributeValue("id");
            int id;
            try {
                id = Integer.parseInt(value);
            } catch (NumberFormatException invalid) {
                throw new IOException("Invalid Monocles PQ device ID", invalid);
            }
            if (id <= 0 || !Integer.toString(id).equals(value) || !seen.add(id)) {
                throw new IOException("Invalid or duplicate Monocles PQ device ID");
            }
            result.add(id);
        }
        return List.copyOf(result);
    }
}
