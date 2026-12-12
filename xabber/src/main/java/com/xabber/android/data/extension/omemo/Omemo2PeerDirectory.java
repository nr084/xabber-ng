// SPDX-License-Identifier: GPL-3.0-only
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.util.List;
import omemo2.PeerDirectory;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPException.XMPPErrorException;
import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.pubsub.AccessModel;
import org.jivesoftware.smackx.pubsub.Item;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smackx.pubsub.ItemsExtension;
import org.jivesoftware.smackx.pubsub.PayloadItem;
import org.jivesoftware.smackx.pubsub.PubSubElementType;
import org.jivesoftware.smackx.pubsub.PubSubManager;
import org.jivesoftware.smackx.pubsub.packet.PubSub;
import org.jxmpp.jid.impl.JidCreate;

/** Account connection used to read a contact's current device list or a specific device bundle. */
final class Omemo2PeerDirectory implements PeerDirectory {
    private final XMPPConnection connection;

    Omemo2PeerDirectory(XMPPConnection connection) {
        this.connection = connection;
    }

    @Override public String deviceListXML(String jid) throws Exception {
        return fetch(jid, "devices", null, "devices");
    }

    void publishLocal(Omemo2StateBackend backend, String own) throws Exception {
        omemo2.BundleItem bundle = omemo2.Omemo2.localBundle(backend, own);
        boolean symbolicMax = org.jivesoftware.smackx.disco.ServiceDiscoveryManager.getInstanceFor(connection)
                .supportsFeature(connection.getUser().asBareJid(), "http://jabber.org/protocol/pubsub#config-node-max");
        String current;
        try {
            current = deviceListXML(own);
        } catch (XMPPErrorException e) {
            if (e.getStanzaError().getCondition() != StanzaError.Condition.item_not_found) throw e;
            current = "";
        }
        String updated = omemo2.Omemo2.includeLocalDevice(current, bundle.getDeviceID());
        int needed = Math.toIntExact(omemo2.Omemo2.parseDeviceList(updated).count());
        publishBundleWithCapacity(connection, OmemoEnvelope.OMEMO2_NAMESPACE + ":bundles",
                Long.toString(bundle.getDeviceID()), bundle.getPayload(), symbolicMax, needed);
        if (!updated.equals(current)) publish("devices", "current", updated, "1");
    }

    static void publishBundleWithCapacity(XMPPConnection connection, String nodeName, String id,
            String payload, boolean symbolicMax, int needed) throws Exception {
        try {
            publishItem(connection, nodeName, id, payload, symbolicMax ? "max" : Integer.toString(Integer.MAX_VALUE));
        } catch (XMPPErrorException error) {
            if (error.getStanzaError().getCondition() != StanzaError.Condition.conflict) throw error;
            var account = connection.getUser().asBareJid();
            var node = PubSubManager.getInstanceFor(connection, account).getNode(nodeName);
            var config = node.getNodeConfiguration();
            Integer capacity = config.getMaxItems();
            if (config.getAccessModel() != AccessModel.open || capacity == null) throw error;
            if (capacity < needed) {
                var update = config.getFillableForm();
                update.setMaxItems(needed);
                node.sendConfigurationForm(update);
                capacity = node.getNodeConfiguration().getMaxItems();
                if (capacity == null || capacity < needed) throw error;
            }
            publishItem(connection, nodeName, id, payload, capacity.toString());
        }
    }

    void removeOwnDevice(String own, long removeId, long currentId) throws Exception {
        var parser = org.jivesoftware.smack.util.PacketParserUtils.getParserFor(deviceListXML(own));
        var devices = org.jivesoftware.smack.parsing.StandardExtensionElementProvider.INSTANCE
                .parse(parser, parser.getDepth(), org.jivesoftware.smack.packet.XmlEnvironment.EMPTY);
        String namespace = OmemoEnvelope.OMEMO2_NAMESPACE;
        if (!"devices".equals(devices.getElementName()) || !namespace.equals(devices.getNamespace())) {
            throw new IOException("Unexpected OMEMO 2 device list");
        }
        var updated = org.jivesoftware.smack.packet.StandardExtensionElement.builder("devices", namespace);
        updated.addAttributes(devices.getAttributes());
        boolean foundCurrent = false;
        boolean removed = false;
        for (var entry : devices.getElements()) {
            if ("device".equals(entry.getElementName()) && namespace.equals(entry.getNamespace())) {
                String id = entry.getAttributeValue("id");
                if (Long.toString(currentId).equals(id)) foundCurrent = true;
                if (Long.toString(removeId).equals(id)) {
                    removed = true;
                    continue;
                }
            }
            updated.addElement(entry);
        }
        if (!foundCurrent || removeId == currentId) throw new IOException("Cannot remove the current OMEMO 2 device");
        if (removed) publish("devices", "current", updated.build().toXML().toString(), "1");
    }

    private void publish(String node, String id, String payload, String maxItems) throws Exception {
        publishItem(connection, OmemoEnvelope.OMEMO2_NAMESPACE + ":" + node, id, payload, maxItems);
    }

    static void publishItem(XMPPConnection connection, String qualifiedNode, String id,
            String payload, String maxItems) throws Exception {
        org.jivesoftware.smack.packet.IQ iq = new org.jivesoftware.smack.packet.IQ("pubsub","http://jabber.org/protocol/pubsub") {
            @Override protected IQChildElementXmlStringBuilder getIQChildElementBuilder(IQChildElementXmlStringBuilder xml) {
                xml.rightAngleBracket();
                xml.append("<publish").attribute("node", qualifiedNode).rightAngleBracket();
                xml.append("<item").attribute("id", id).rightAngleBracket();
                xml.append(payload).append("</item></publish><publish-options><x xmlns='jabber:x:data' type='submit'>");
                xml.append("<field var='FORM_TYPE' type='hidden'><value>http://jabber.org/protocol/pubsub#publish-options</value></field>");
                xml.append("<field var='pubsub#access_model'><value>open</value></field>");
                xml.append("<field var='pubsub#max_items'><value>" + maxItems + "</value></field></x></publish-options>");
                return xml;
            }
        };
        iq.setType(org.jivesoftware.smack.packet.IQ.Type.set);
        iq.setTo(connection.getUser().asBareJid());
        connection.createStanzaCollectorAndSend(iq).nextResultOrThrow();
    }

    @Override public String bundleXML(String jid, long deviceID) throws Exception {
        if (deviceID <= 0 || deviceID > Integer.MAX_VALUE) throw new IOException("Invalid device ID");
        return fetch(jid, "bundles", Long.toString(deviceID), "bundle");
    }

    private String fetch(String jid, String nodeName, String id, String element) throws Exception {
        String ns = OmemoEnvelope.OMEMO2_NAMESPACE;
        String node = ns + ":" + nodeName;
        var recipient = JidCreate.entityBareFrom(jid);
        List<Item> selection = id == null ? List.of() : List.of(new Item(id));
        var requested = new ItemsExtension(ItemsExtension.ItemsElementType.items, node, selection);
        PubSub request = PubSub.createPubsubPacket(recipient, IQ.Type.get, requested);
        IQ response = connection.createStanzaCollectorAndSend(request).nextResultOrThrow();
        if (!(response instanceof PubSub pubsub)) throw new DirectoryResponseException("unexpected-response");
        if (!MonoclesPqDeviceList.matchesDirectorySender(recipient, connection.getUser().asBareJid(), response.getFrom())) {
            throw new DirectoryResponseException("unexpected-sender");
        }
        ItemsExtension returned = pubsub.getExtension(PubSubElementType.ITEMS);
        if (returned == null || !node.equals(returned.getNode())) throw new DirectoryResponseException("unexpected-node");
        var items = returned.getItems();
        if (id == null && (items == null || items.isEmpty())) return "<devices xmlns='" + ns + "'/>";
        if (items == null || items.size() != 1 || !(items.get(0) instanceof PayloadItem<?> item)
                || (id != null && !id.equals(item.getId()))) {
            throw new DirectoryResponseException("unexpected-item");
        }
        ExtensionElement payload = item.getPayload();
        if (payload == null || !ns.equals(payload.getNamespace()) || !element.equals(payload.getElementName()))
            throw new DirectoryResponseException("unexpected-payload");
        return payload.toXML().toString();
    }

    static final class DirectoryResponseException extends IOException {
        DirectoryResponseException(String reason) {
            super(reason);
        }
    }
}
