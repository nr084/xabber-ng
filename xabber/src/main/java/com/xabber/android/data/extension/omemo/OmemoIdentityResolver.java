/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smackx.omemo.element.OmemoBundleElement;
import org.jivesoftware.smackx.omemo.element.OmemoDeviceListElement;
import org.jivesoftware.smackx.omemo.internal.OmemoDevice;
import org.jivesoftware.smackx.omemo.signal.SignalOmemoKeyUtil;
import org.jivesoftware.smackx.omemo.trust.OmemoFingerprint;
import org.jivesoftware.smackx.pubsub.ItemsExtension;
import org.jivesoftware.smackx.pubsub.PayloadItem;
import org.jivesoftware.smackx.pubsub.PubSubElementType;
import org.jivesoftware.smackx.pubsub.packet.PubSub;

/** Fetch the current public identity without overwriting an established session. */
final class OmemoIdentityResolver {
    private OmemoIdentityResolver() { }

    static java.util.Set<Integer> fetchDeviceIds(XMPPConnection connection, org.jxmpp.jid.BareJid peer)
            throws Exception {
        String node = org.jivesoftware.smackx.omemo.util.OmemoConstants.PEP_NODE_DEVICE_LIST;
        var request = PubSub.createPubsubPacket(peer, IQ.Type.get,
                new ItemsExtension(ItemsExtension.ItemsElementType.items, node, java.util.List.of()));
        IQ response = connection.createStanzaCollectorAndSend(request).nextResultOrThrow();
        if (!(response instanceof PubSub pubsub) || !(peer.equals(response.getFrom())
                || (response.getFrom() == null && peer.equals(connection.getUser().asBareJid())))) {
            throw new IOException("Unexpected early OMEMO device-list response");
        }
        ItemsExtension items = pubsub.getExtension(PubSubElementType.ITEMS);
        if (items == null || !node.equals(items.getNode())) throw new IOException("Unexpected early OMEMO node");
        var entries = items.getItems();
        if (entries == null || entries.isEmpty()) return java.util.Set.of();
        if (entries.size() != 1 || !(entries.get(0) instanceof PayloadItem<?> item)
                || !(item.getPayload() instanceof OmemoDeviceListElement list)) {
            throw new IOException("Unexpected early OMEMO device list");
        }
        return list.copyDeviceIds();
    }

    static OmemoFingerprint fetch(XMPPConnection connection,OmemoDevice device) throws Exception {
        String node = device.getBundleNodeName();
        var request = PubSub.createPubsubPacket(device.getJid(), IQ.Type.get,
                new ItemsExtension(ItemsExtension.ItemsElementType.items, node, java.util.List.of()));
        IQ response;
        try {
            response = connection.createStanzaCollectorAndSend(request).nextResultOrThrow();
        } catch (org.jivesoftware.smack.XMPPException.XMPPErrorException error) {
            if (error.getStanzaError().getCondition()
                    == org.jivesoftware.smack.packet.StanzaError.Condition.item_not_found) {
                throw new MissingBundleException(error);
            }
            throw error;
        }
        if (!(response instanceof PubSub pubsub)) throw new IOException("Unexpected OMEMO PubSub response");
        ItemsExtension items = pubsub.getExtension(PubSubElementType.ITEMS);
        if (items == null || !node.equals(items.getNode())) {
            throw new IOException("Unexpected OMEMO bundle node");
        }
        var payloads = items.getItems();
        if (payloads.isEmpty()) throw new MissingBundleException(null);
        if (!(payloads.get(payloads.size() - 1) instanceof PayloadItem<?> item)
                || !(item.getPayload() instanceof OmemoBundleElement bundle)
                || !OmemoEnvelope.NAMESPACE.equals(bundle.getNamespace())) {
            throw new IOException("Unexpected OMEMO bundle format");
        }
        SignalOmemoKeyUtil util=new SignalOmemoKeyUtil();
        return util.getFingerprintOfIdentityKey(util.identityKeyFromBytes(bundle.getIdentityKey()));
    }
    static final class MissingBundleException extends IOException {
        MissingBundleException(Throwable cause) {
            super("OMEMO bundle is absent from the published node", cause);
        }
    }

    /** Require two definitive negative answers. A timeout or a malformed response propagates. */
    static OmemoFingerprint fetchAfterMissing(XMPPConnection connection, OmemoDevice device) throws Exception {
        try {
            return fetch(connection, device);
        } catch (MissingBundleException firstMiss) {
            return fetch(connection, device);
        }
    }
}
