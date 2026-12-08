package com.xabber.android.data.extension.muc;

import androidx.test.platform.app.InstrumentationRegistry;

import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.MessageItem;

import org.junit.Test;
import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.jid.parts.Resourcepart;

import static org.junit.Assert.*;

public class RoomProtocolInteropTest {
    @Test
    public void historyIsDeduplicatedAndJoinedOccupantAnswersSelfPing() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        var args = InstrumentationRegistry.getArguments();
        org.junit.Assume.assumeNotNull(args.getString("directory"), args.getString("probe"));
        instrumentation.startActivitySync(new android.content.Intent(context,
                com.xabber.android.ui.activity.ContactListActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        instrumentation.runOnMainSync(() -> com.xabber.android.utils.Utils.startXabberServiceCompat(context));
        for (int attempt = 0; attempt < 100 && !Application.getInstance().isInitialized(); attempt++) Thread.sleep(100);
        var manager = AccountManager.getInstance();
        var id = manager.getAllAccounts().iterator().next();
        var account = manager.getAccount(id);
        for (int attempt = 0; attempt < 150 && !account.getConnection().isAuthenticated(); attempt++) Thread.sleep(100);
        assertTrue(account.getConnection().isAuthenticated());
        var directory = JidCreate.from(args.getString("directory"));
        var result = ChannelSearch.search(account.getConnection(), directory, "archive", null);
        assertEquals(1, result.rooms().size());
        assertEquals("Archive scenarios", result.rooms().get(0).name());
        assertNotNull(result.cursor());
        assertEquals("Archive second page",
                ChannelSearch.search(account.getConnection(), directory, "archive", result.cursor()).rooms().get(0).name());
        var room = result.rooms().get(0).address();
        var nick = Resourcepart.from("XabberProtocolQA");
        instrumentation.runOnMainSync(() -> MUCManager.getInstance().createRoom(id, room, nick, null, true, true));
        var membership = org.jivesoftware.smackx.muc.MultiUserChatManager.getInstanceFor(account.getConnection())
                .getMultiUserChat(room);
        try {
            for (int attempt = 0; attempt < 80 && !membership.isJoined(); attempt++) Thread.sleep(100);
            assertTrue(membership.isJoined());
            var connection = account.getConnection();
            var occupant = JidCreate.fullFrom(room, nick);
            connection.createStanzaCollectorAndSend(new org.jivesoftware.smackx.ping.packet.Ping(occupant))
                    .nextResultOrThrow();
            assertFalse(RoomArchive.selfPing(connection, occupant));
            assertTrue(org.jivesoftware.smackx.mam.MamManager.getInstanceFor(membership).isSupported());
            var found = new java.util.concurrent.atomic.AtomicBoolean();
            RoomArchive.fetch(membership, 0, (message, time, archiveId) -> {
                if (args.getString("probe").equals(message.getBody())) found.set(true);
            });
            assertTrue("Independent client's message must be in MAM", found.get());
            Thread.sleep(1800);
            try (var realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                assertEquals(1, realm.where(MessageItem.class)
                        .equalTo(MessageItem.Fields.ACCOUNT, id.toString())
                        .equalTo(MessageItem.Fields.USER, room.toString())
                        .equalTo(MessageItem.Fields.TEXT, args.getString("probe")).count());
            }
            instrumentation.runOnMainSync(() -> manager.setEnabled(id, false));
            for (int attempt = 0; attempt < 30 && connection.isAuthenticated(); attempt++) Thread.sleep(100);
            assertFalse(connection.isAuthenticated());
            android.util.Log.i("RoomInterop", "OFFLINE-" + args.getString("probe"));
            Thread.sleep(6000);
            instrumentation.runOnMainSync(() -> manager.setEnabled(id, true));
            String offline = args.getString("probe") + "-offline";
            long copies = 0;
            for (int attempt = 0; attempt < 150 && copies == 0; attempt++) {
                Thread.sleep(150);
                try (var realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                    copies = realm.where(MessageItem.class).equalTo(MessageItem.Fields.USER, room.toString())
                            .equalTo(MessageItem.Fields.TEXT, offline).count();
                }
            }
            if (copies == 0) {
                var current = MUCManager.getInstance().getRoomChat(id, room);
                var archived = new java.util.concurrent.atomic.AtomicBoolean();
                RoomArchive.fetch(membership, 0, (message, time, archiveId) -> {
                    if (offline.equals(message.getBody())) archived.set(true);
                });
                fail("Offline message missing. authenticated=" + account.getConnection().isAuthenticated()
                        + ", joined=" + membership.isJoined() + ", roomState="
                        + (current == null ? "missing" : current.getState()) + ", archive=" + archived.get());
            }
            Thread.sleep(1000);
            try (var realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                assertEquals(1, realm.where(MessageItem.class).equalTo(MessageItem.Fields.USER, room.toString())
                        .equalTo(MessageItem.Fields.TEXT, offline).count());
            }
        } finally {
            instrumentation.runOnMainSync(() -> MUCManager.getInstance().leaveRoom(id, room));
        }
    }
}
