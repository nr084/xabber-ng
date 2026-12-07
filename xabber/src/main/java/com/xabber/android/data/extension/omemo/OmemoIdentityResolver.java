/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smackx.omemo.element.OmemoBundleElement;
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
    static OmemoFingerprint fetch(XMPPConnection connection,OmemoDevice device) throws Exception {
        String node = device.getBundleNodeName();
        var request = PubSub.createPubsubPacket(device.getJid(), IQ.Type.get,
                new ItemsExtension(ItemsExtension.ItemsElementType.items, node, java.util.List.of()));
        IQ response = connection.createStanzaCollectorAndSend(request).nextResultOrThrow();
        if (!(response instanceof PubSub pubsub)) throw new IOException("Unexpected OMEMO PubSub response");
        ItemsExtension items = pubsub.getExtension(PubSubElementType.ITEMS);
        if (items == null || !node.equals(items.getNode()) || items.getItems().isEmpty()) {
            throw new IOException("OMEMO bundle is unavailable");
        }
        var payloads = items.getItems();
        if (!(payloads.get(payloads.size() - 1) instanceof PayloadItem<?> item)
                || !(item.getPayload() instanceof OmemoBundleElement bundle)
                || !OmemoEnvelope.NAMESPACE.equals(bundle.getNamespace())) {
            throw new IOException("Unexpected OMEMO bundle format");
        }
        SignalOmemoKeyUtil util=new SignalOmemoKeyUtil();
        return util.getFingerprintOfIdentityKey(util.identityKeyFromBytes(bundle.getIdentityKey()));
    }
}
