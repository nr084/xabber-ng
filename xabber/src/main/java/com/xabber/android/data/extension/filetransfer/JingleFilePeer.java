/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.packet.Presence;
import org.jivesoftware.smackx.disco.ServiceDiscoveryManager;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jxmpp.jid.BareJid;
import org.jxmpp.jid.FullJid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class JingleFilePeer {
    private JingleFilePeer() {}

    static FullJid find(XMPPConnection connection, BareJid recipient, List<Presence> presences)
            throws SmackException.NotConnectedException, InterruptedException {
        var discovery = ServiceDiscoveryManager.getInstanceFor(connection);
        var devices = new ArrayList<>(presences);
        devices.sort(Comparator.comparingInt(Presence::getPriority).reversed());
        for (Presence presence : devices) {
            if (!presence.isAvailable()) continue;
            var from = presence.getFrom();
            if (from == null || !recipient.equals(from.asBareJid())) continue;
            FullJid device = from.asFullJidIfPossible();
            if (device == null || device.equals(connection.getUser())) continue;
            try {
                var features = discovery.discoverInfo(device);
                if (features.containsFeature(Jingle.NAMESPACE)
                        && features.containsFeature(JingleFileOffer.NAMESPACE)
                        && features.containsFeature(JingleFileNegotiation.TRANSPORT)) {
                    return device;
                }
            } catch (SmackException.NoResponseException | XMPPException.XMPPErrorException unavailable) {
                // A stale or unreachable resource should not hide another compatible device.
            }
        }
        return null;
    }
}
