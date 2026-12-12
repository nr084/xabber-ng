package com.xabber.android.data.extension.omemo;

import android.content.Intent;
import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.data.Application;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.ui.activity.ContactListActivity;
import com.xabber.android.utils.Utils;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smackx.omemo.element.OmemoDeviceListElement;
import org.jivesoftware.smackx.omemo.element.OmemoDeviceListElement_VAxolotl;
import org.jivesoftware.smackx.omemo.util.OmemoConstants;
import org.jivesoftware.smackx.pubsub.Item;
import org.jivesoftware.smackx.pubsub.PayloadItem;
import org.jivesoftware.smackx.pubsub.PubSubManager;
import org.junit.Test;
import org.jxmpp.jid.impl.JidCreate;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeNotNull;

public class LegacyMissingBundleInteropTest {
    @Test
    public void independentPeerDecryptsWithBothMissingBundlesStillPublished() throws Exception {
        var args = InstrumentationRegistry.getArguments();
        String marker = args.getString("legacyMarker");
        String peerAddress = args.getString("legacyPeer");
        assumeNotNull(marker, peerAddress);
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        instrumentation.startActivitySync(new Intent(context, ContactListActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        instrumentation.runOnMainSync(() -> Utils.startXabberServiceCompat(context));
        var accounts = AccountManager.getInstance();
        var deadline = SystemClock.elapsedRealtime() + 40_000;
        while ((!Application.getInstance().isInitialized() || accounts.getEnabledAccounts().isEmpty())
                && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(150);
        var account = accounts.getEnabledAccounts().iterator().next();
        var owner = accounts.getAccount(account);
        while (!owner.getConnection().isAuthenticated() && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(150);
        }
        assertTrue("Fixture connection is authenticated", owner.getConnection().isAuthenticated());

        var peerJid = JidCreate.entityBareFrom(peerAddress);
        var peer = UserJid.from(peerJid);
        var sessions = OmemoSessions.getInstance();
        var initial = sessions.devices(account, peer);
        assertNull(initial.peer().error());
        assertTrue(initial.peer().unavailable().contains(2147483001));
        if ("true".equals(args.getString("onlyMissingBundle"))) {
            assertTrue(initial.peer().devices().isEmpty());
            Message body = new Message(peerJid, Message.Type.chat);
            body.setBody("must remain unsent");
            var failure = assertThrows(java.io.IOException.class, () -> sessions.encrypt(
                    account, peer, body, SettingsManager.RequiredChatEncryption.omemo));
            assertEquals(context.getString(com.xabber.android.R.string.omemo_send_no_target), failure.getMessage());
            return;
        }
        assertFalse(initial.peer().devices().isEmpty());
        for (var device : initial.peer().devices()) sessions.setTrust(account, device, true);
        for (var device : initial.own().devices()) sessions.setTrust(account, device, true);
        var connection = owner.getConnection();
        var node = PubSubManager.getInstanceFor(connection, account.getFullJid().asBareJid().asEntityBareJidIfPossible())
                .getLeafNode(OmemoConstants.PEP_NODE_DEVICE_LIST);
        java.util.List<Item> items = node.getItems(1);
        assertFalse(items.isEmpty());
        var original = (PayloadItem<?>) items.get(0);
        var devices = ((OmemoDeviceListElement) original.getPayload()).copyDeviceIds();
        assertTrue(devices.add(2147483002));
        node.publish(new PayloadItem<>(original.getId(), new OmemoDeviceListElement_VAxolotl(devices)));
        try {
            var mixed = sessions.devices(account, peer);
            assertTrue(mixed.own().unavailable().contains(2147483002));
            Message body = new Message(peerJid, Message.Type.chat);
            body.setStanzaId(marker);
            body.setBody("QA-" + marker + "-0");
            Message encrypted = sessions.encrypt(account, peer, body, SettingsManager.RequiredChatEncryption.omemo);
            String wire = encrypted.toXML().toString();
            assertFalse(wire.contains(body.getBody()));
            assertFalse(wire.contains("2147483001"));
            assertFalse(wire.contains("2147483002"));
            assertTrue(sessions.devices(account, peer).own().unavailable().contains(2147483002));
            assertTrue(sessions.devices(account, peer).peer().unavailable().contains(2147483001));
            connection.sendStanza(encrypted);
        } finally {
            node.publish(original);
        }
    }
}
