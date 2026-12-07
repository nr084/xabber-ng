/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.omemo;

import java.io.IOException;
import java.util.Base64;
import java.util.List;
import org.jivesoftware.smack.util.PacketParserUtils;
import org.jivesoftware.smackx.pubsub.Item;
import org.jivesoftware.smackx.pubsub.ItemsExtension;
import org.jivesoftware.smackx.pubsub.PubSubElementType;
import org.jivesoftware.smackx.pubsub.packet.PubSub;
import org.junit.Test;
import org.jivesoftware.smack.packet.IQ;
import org.jxmpp.jid.impl.JidCreate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MonoclesPqDeviceListTest {
    @Test
    public void onlyOwnDirectoryAllowsMissingSender() throws Exception {
        var local = JidCreate.entityBareFrom("local@example.test");
        var peer = JidCreate.entityBareFrom("peer@example.test");
        assertTrue(MonoclesPqDeviceList.matchesDirectorySender(local, local, null));
        assertTrue(MonoclesPqDeviceList.matchesDirectorySender(peer, local, peer));
        assertFalse(MonoclesPqDeviceList.matchesDirectorySender(peer, local, null));
        assertFalse(MonoclesPqDeviceList.matchesDirectorySender(local, local, peer));
    }

    @Test
    public void publishingPreservesOtherMonoclesDevices() throws Exception {
        var updated = MonoclesPqDeviceList.includeLocal(List.of(23, 42), 49);
        assertEquals(List.of(23, 42, 49), MonoclesPqDeviceList.parse(parseItems(
                MonoclesPqDeviceList.NODE, "<item id='current'>" + updated.toXML() + "</item>")));
        assertEquals(2, MonoclesPqDeviceList.includeLocal(List.of(23, 42), 42).getElements().size());
        assertThrows(IOException.class, () -> MonoclesPqDeviceList.includeLocal(List.of(23), 0));
    }

    @Test
    public void readsMonoclesCurrentItemWithInheritedNamespaces() throws Exception {
        assertEquals(List.of(23, Integer.MAX_VALUE), MonoclesPqDeviceList.parse(parseItems(
                MonoclesPqDeviceList.NODE, payload(MonoclesPqDeviceList.NAMESPACE,
                        "<device id='23'/><device id='2147483647'/>"))));
        assertEquals(List.of(), MonoclesPqDeviceList.parse(parseItems(MonoclesPqDeviceList.NODE, "")));
    }

    @Test
    public void rejectsStandardOmemoAndInvalidDeviceLists() throws Exception {
        String pq = MonoclesPqDeviceList.NAMESPACE;
        assertThrows(IOException.class, () -> MonoclesPqDeviceList.parse(parseItems(
                "urn:xmpp:omemo:2:devices", payload(pq, "<device id='23'/>"))));
        for (String invalid : List.of(payload("urn:xmpp:omemo:2", "<device id='23'/>"),
                payload(pq, "<device id='0'/>"), payload(pq, "<device id='23'/><device id='23'/>"),
                payload(pq, "<device xmlns='urn:xmpp:omemo:2' id='23'/>"))) {
            assertThrows(IOException.class, () -> MonoclesPqDeviceList.parse(
                    parseItems(MonoclesPqDeviceList.NODE, invalid)));
        }
    }

    @Test
    public void requestsOnlyTheContactsMonoclesPqNode() throws Exception {
        var peer = JidCreate.entityBareFrom("monocles@example.test");
        var iq = MonoclesPqDeviceList.request(peer);
        assertEquals(peer, iq.getTo());
        assertEquals(IQ.Type.get, iq.getType());
        ItemsExtension items = iq.getExtension(PubSubElementType.ITEMS);
        assertEquals("urn:monocles:omemo-pq:1:devices", items.getNode());
        assertEquals(List.of(), items.getItems());
    }

    @Test
    public void selectsOnlyTheRequestedMonoclesBundleRevision() throws Exception {
        var peer = JidCreate.entityBareFrom("monocles@example.test");
        var request = MonoclesPqBundle.request(peer, 23);
        assertEquals(peer, request.getTo());
        ItemsExtension items = request.getExtension(PubSubElementType.ITEMS);
        assertEquals("urn:monocles:omemo-pq:1:bundles", items.getNode());
        assertEquals("23", ((Item) items.getItems().get(0)).getId());
        String xml = "<item id='23'><bundle xmlns='" + MonoclesPqDeviceList.NAMESPACE + "' rev='4'/></item>";
        assertEquals("bundle", MonoclesPqBundle.parse(parseItems(MonoclesPqBundle.NODE, xml), 23).getElementName());
        assertThrows(IOException.class, () -> MonoclesPqBundle.parse(parseItems(MonoclesPqBundle.NODE, xml), 24));
        assertThrows(IOException.class, () -> MonoclesPqBundle.parse(
                parseItems(MonoclesPqBundle.NODE, xml.replace("rev='4'", "rev='3'")), 23));
        assertThrows(IOException.class, () -> MonoclesPqBundle.parse(
                parseItems(MonoclesPqBundle.NODE, xml.replace(MonoclesPqDeviceList.NAMESPACE, "urn:xmpp:omemo:2")), 23));
    }

    @Test
    public void checksMandatoryHybridFieldsBeforeTheBundleCanBeUsed() throws Exception {
        byte[] kem = new byte[1569];
        kem[0] = 0x0a;
        String identity = "<pq-ik type='ML-DSA-87'>" + encoded(2592) + "</pq-ik>";
        String fields = identity + "<pq-sig>" + encoded(4627) + "</pq-sig>"
                + "<ik-sig>" + encoded(64) + "</ik-sig>"
                + "<kem-spk id='1'>" + Base64.getEncoder().encodeToString(kem) + "</kem-spk>"
                + "<kem-spks>" + encoded(64) + "</kem-spks>";
        validateHybrid(fields);
        for (String invalid : List.of(fields.replace(identity, ""), fields + identity,
                fields.replace("ML-DSA-87", "ML-DSA-65"), fields.replace(encoded(4627), encoded(64)),
                fields.replace(Base64.getEncoder().encodeToString(kem), encoded(1569)))) {
            assertThrows(IOException.class, () -> validateHybrid(invalid));
        }
    }

    private static String encoded(int bytes) {
        return Base64.getEncoder().encodeToString(new byte[bytes]);
    }

    private static void validateHybrid(String contents) throws Exception {
        String item = "<item id='23'><bundle xmlns='" + MonoclesPqDeviceList.NAMESPACE + "' rev='4'>"
                + contents + "</bundle></item>";
        MonoclesPqBundle.validateHybridFields(MonoclesPqBundle.parse(parseItems(MonoclesPqBundle.NODE, item), 23));
    }

    private static String payload(String namespace, String devices) {
        return "<item id='current'><devices xmlns='" + namespace + "'>" + devices + "</devices></item>";
    }

    private static ItemsExtension parseItems(String node, String content) throws Exception {
        PubSub iq = PacketParserUtils.parseStanza("<iq type='result' id='test'>"
                + "<pubsub xmlns='http://jabber.org/protocol/pubsub'><items node='" + node + "'>"
                + content + "</items></pubsub></iq>");
        return iq.getExtension(PubSubElementType.ITEMS);
    }
}
