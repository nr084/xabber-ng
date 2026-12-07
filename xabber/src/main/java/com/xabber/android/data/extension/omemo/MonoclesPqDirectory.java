/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPException.XMPPErrorException;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.disco.ServiceDiscoveryManager;
import org.jivesoftware.smackx.pubsub.AccessModel;
import org.jivesoftware.smackx.pubsub.PubSubManager;
import org.jxmpp.jid.EntityBareJid;

final class MonoclesPqDirectory {
    private MonoclesPqDirectory() {}

    record Device(int id, StandardExtensionElement bundle, MonoclesPqBundle.VerifiedIdentity identity) {}

    static void publishLocal(XMPPConnection connection, int localDevice, StandardExtensionElement bundle)
            throws Exception {
        if (localDevice <= 0) throw new IOException("Invalid local Monocles PQ device ID");
        var account = connection.getUser().asEntityBareJid();
        MonoclesPqBundle.verifyIdentity(bundle);
        boolean symbolicMax = ServiceDiscoveryManager.getInstanceFor(connection)
                .supportsFeature(account, "http://jabber.org/protocol/pubsub#config-node-max");
        List<Integer> current;
        try {
            current = MonoclesPqDeviceList.fetch(connection, account);
        } catch (XMPPErrorException error) {
            if (error.getStanzaError().getCondition() != StanzaError.Condition.item_not_found) throw error;
            current = List.of();
        }
        String bundleXml = bundle.toXML().toString();
        String id = Integer.toString(localDevice);
        try {
            Omemo2PeerDirectory.publishItem(connection, MonoclesPqBundle.NODE, id,
                    bundleXml, symbolicMax ? "max" : Integer.toString(Integer.MAX_VALUE));
        } catch (XMPPErrorException error) {
            if (error.getStanzaError().getCondition() != StanzaError.Condition.conflict) throw error;
            var node = PubSubManager.getInstanceFor(connection, account).getNode(MonoclesPqBundle.NODE);
            var config = node.getNodeConfiguration();
            Integer capacity = config.getMaxItems();
            int needed = current.size() + (current.contains(localDevice) ? 0 : 1);
            if (config.getAccessModel() != AccessModel.open || capacity == null) throw error;
            if (capacity < needed) {
                var update = config.getFillableForm();
                update.setMaxItems(needed);
                node.sendConfigurationForm(update);
                capacity = node.getNodeConfiguration().getMaxItems();
                if (capacity == null || capacity < needed) throw error;
            }
            Omemo2PeerDirectory.publishItem(connection, MonoclesPqBundle.NODE, id, bundleXml, capacity.toString());
        }
        if (!current.contains(localDevice)) {
            var updated = MonoclesPqDeviceList.includeLocal(current, localDevice);
            Omemo2PeerDirectory.publishItem(connection, MonoclesPqDeviceList.NODE, "current",
                    updated.toXML().toString(), "1");
        }
    }

    static List<Device> fetch(XMPPConnection connection, EntityBareJid peer) throws Exception {
        var devices = new ArrayList<Device>();
        List<Integer> ids;
        try {
            ids = MonoclesPqDeviceList.fetch(connection, peer);
        } catch (XMPPErrorException error) {
            if (error.getStanzaError().getCondition() != StanzaError.Condition.item_not_found) throw error;
            return List.of();
        }
        for (int id : ids) {
            var bundle = MonoclesPqBundle.fetch(connection, peer, id);
            devices.add(new Device(id, bundle, MonoclesPqBundle.verifyIdentity(bundle)));
        }
        return List.copyOf(devices);
    }

    // Bind the confirmation to the exact device and keys displayed to the user.
    static void confirm(EncryptedOmemoStore store, EntityBareJid account, EntityBareJid peer,
            Device displayed, Device current) throws IOException {
        if (displayed.id() != current.id()
                || !MessageDigest.isEqual(displayed.identity().classical(), current.identity().classical())
                || !MessageDigest.isEqual(displayed.identity().postQuantum(), current.identity().postQuantum())) {
            throw new IOException("Monocles PQ device changed during verification");
        }
        store.pinMonoclesDevice(account, peer, current.id(), current.identity());
    }

    static Map<Integer, StandardExtensionElement> verifiedRecipients(EncryptedOmemoStore store,
            EntityBareJid account, EntityBareJid peer, List<Device> devices) throws IOException {
        if (devices.isEmpty()) throw new IOException("No Monocles PQ devices for this contact");
        var bundles = new LinkedHashMap<Integer, StandardExtensionElement>();
        for (var device : devices) {
            if (!store.hasMonoclesDevicePin(account, peer, device.id(), device.identity())) {
                throw new IOException("Monocles PQ device requires verification");
            }
            if (bundles.putIfAbsent(device.id(), device.bundle()) != null) {
                throw new IOException("Duplicate Monocles PQ device");
            }
        }
        return Map.copyOf(bundles);
    }
}
