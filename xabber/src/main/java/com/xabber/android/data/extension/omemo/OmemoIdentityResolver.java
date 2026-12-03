/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.util.List;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smackx.omemo.element.OmemoBundleElement;
import org.jivesoftware.smackx.omemo.internal.OmemoDevice;
import org.jivesoftware.smackx.omemo.signal.SignalOmemoKeyUtil;
import org.jivesoftware.smackx.omemo.trust.OmemoFingerprint;
import org.jivesoftware.smackx.pubsub.LeafNode;
import org.jivesoftware.smackx.pubsub.PayloadItem;
import org.jivesoftware.smackx.pubsub.PubSubManager;

/** Fetch the current public identity without overwriting an established session. */
final class OmemoIdentityResolver {
    private OmemoIdentityResolver() { }
    static OmemoFingerprint fetch(XMPPConnection connection,OmemoDevice device) throws Exception {
        LeafNode node=PubSubManager.getInstanceFor(connection,device.getJid()).getLeafNode(device.getBundleNodeName());
        if(node==null)throw new IOException("OMEMO bundle is unavailable");
        List<PayloadItem<OmemoBundleElement>> items=node.getItems(1);
        if(items.isEmpty())throw new IOException("OMEMO bundle is empty");
        OmemoBundleElement bundle=items.get(items.size()-1).getPayload();
        if(bundle==null||!OmemoEnvelope.NAMESPACE.equals(bundle.getNamespace()))throw new IOException("Unexpected OMEMO bundle format");
        SignalOmemoKeyUtil util=new SignalOmemoKeyUtil();
        return util.getFingerprintOfIdentityKey(util.identityKeyFromBytes(bundle.getIdentityKey()));
    }
}
