package com.xabber.android.data.extension.muc;

import android.content.Intent;
import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.account.StatusMode;
import com.xabber.android.data.connection.ConnectionState;
import com.xabber.android.data.connection.ReconnectionManager;
import com.xabber.android.ui.activity.ContactListActivity;
import com.xabber.android.utils.Utils;
import org.jivesoftware.smack.roster.Roster;
import org.junit.Test;
import org.jxmpp.jid.impl.JidCreate;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeNotNull;

public class PresenceInteropTest {
    @Test
    public void subscriptionRequestCreatesChatWithDirectActions() throws Exception {
        assumeNotNull(InstrumentationRegistry.getArguments().getString("subscriptionChatTest"));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        instrumentation.startActivitySync(new Intent(context, ContactListActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        instrumentation.runOnMainSync(() -> Utils.startXabberServiceCompat(context));
        await("application initialization", () -> Application.getInstance().isInitialized());
        var accounts = AccountManager.getInstance();
        var id = accounts.getEnabledAccounts().iterator().next();
        var account = accounts.getAccount(id);
        await("test account login", () -> account.getState() == ConnectionState.connected);
        var presence = com.xabber.android.data.roster.PresenceManager.getInstance();
        var messages = com.xabber.android.data.message.MessageManager.getInstance();
        var connection = account.getConnection();
        var roster = Roster.getInstanceFor(connection);
        await("initial roster", roster::isLoaded);
        for (boolean accept : new boolean[]{true, false}) {
            var bare = JidCreate.entityBareFrom("qa-request-" + SystemClock.elapsedRealtime() + "@xmpp.test");
            var user = com.xabber.android.data.entity.UserJid.from(bare);
            instrumentation.runOnMainSync(() -> presence.handleSubscriptionRequest(id, user));
            await("request creates active chat", () -> messages.hasActiveChat(id, user));
            var chat = instrumentation.startActivitySync(
                    com.xabber.android.ui.activity.ChatActivity.createSpecificChatIntent(context, id, user)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            var requested = new java.util.concurrent.CountDownLatch(1);
            org.jivesoftware.smack.StanzaListener observeRequest = stanza -> requested.countDown();
            connection.addStanzaSendingListener(observeRequest, stanza ->
                    stanza instanceof org.jivesoftware.smack.packet.Presence packet
                            && packet.getType() == org.jivesoftware.smack.packet.Presence.Type.subscribe
                            && bare.equals(packet.getTo()));
            try {
                await("inline request actions shown", () -> {
                    var visible = new java.util.concurrent.atomic.AtomicBoolean();
                    instrumentation.runOnMainSync(() -> {
                        var button = chat.findViewById(com.xabber.android.R.id.ng_chat_subscription_accept);
                        visible.set(button != null && button.isShown()
                                && chat.findViewById(com.xabber.android.R.id.ng_chat_subscription_decline).isShown());
                    });
                    return visible.get();
                });
                var dialog = com.xabber.android.ui.dialog.ContactSubscriptionDialog.newInstance(id, user);
                instrumentation.runOnMainSync(() -> {
                    dialog.show(chat.getFragmentManager(), "subscription-qa");
                    chat.getFragmentManager().executePendingTransactions();
                    assertTrue(dialog.getDialog().isShowing());
                    if (accept) {
                        chat.findViewById(com.xabber.android.R.id.ng_chat_subscription_accept).performClick();
                    } else {
                        ((android.app.AlertDialog) dialog.getDialog())
                                .getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
                    }
                });
                await("answer clears shared request", () -> !presence.hasSubscriptionRequest(id, user));
                await("both request views dismissed", () -> {
                    var dismissed = new java.util.concurrent.atomic.AtomicBoolean();
                    instrumentation.runOnMainSync(() -> {
                        var request = chat.findViewById(com.xabber.android.R.id.ng_chat_subscription);
                        dismissed.set(!request.isShown() && (dialog.getDialog() == null
                                || !dialog.getDialog().isShowing()));
                    });
                    return dismissed.get();
                });
                if (accept) {
                    assertTrue("Reciprocal subscription sent",
                            requested.await(8, java.util.concurrent.TimeUnit.SECONDS));
                    await("contact is in server roster", () -> roster.getEntry(bare) != null);
                } else {
                    assertTrue("Declining must not request presence", requested.getCount() == 1);
                    assertTrue("Declining must not add the contact", roster.getEntry(bare) == null);
                }
                org.junit.Assert.assertFalse(presence.answerSubscription(id, user, !accept));
                assertTrue(messages.hasActiveChat(id, user));
            } finally {
                connection.removeStanzaSendingListener(observeRequest);
                instrumentation.runOnMainSync(chat::finish);
                var remaining = roster.getEntry(bare);
                if (remaining != null) roster.removeEntry(remaining);
            }
        }
    }

    @Test
    public void deletingContactDeclinesPendingRequestAndClearsIt() throws Exception {
        assumeNotNull(InstrumentationRegistry.getArguments().getString("deleteContactTest"));
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        instrumentation.startActivitySync(new Intent(context, ContactListActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        instrumentation.runOnMainSync(() -> Utils.startXabberServiceCompat(context));
        await("application initialization", () -> Application.getInstance().isInitialized());
        var accounts = AccountManager.getInstance();
        var id = accounts.getEnabledAccounts().iterator().next();
        var account = accounts.getAccount(id);
        await("test account login", () -> account.getState() == ConnectionState.connected);
        var connection = account.getConnection();
        var roster = Roster.getInstanceFor(connection);
        await("initial roster", roster::isLoaded);
        var bare = JidCreate.entityBareFrom("qa-delete-" + SystemClock.elapsedRealtime() + "@xmpp.test");
        var user = com.xabber.android.data.entity.UserJid.from(bare);
        var presence = com.xabber.android.data.roster.PresenceManager.getInstance();
        roster.createItem(bare, "QA temporary contact", new String[0]);
        await("server added contact", () -> roster.getEntry(bare) != null);
        var messages = com.xabber.android.data.message.MessageManager.getInstance();
        var omemo = com.xabber.android.data.extension.omemo.OmemoSessions.getInstance();
        var requirement = com.xabber.android.data.extension.omemo.OmemoSessions.ChatRequirement.OMEMO;
        omemo.setRequired(id, user, requirement);
        long oldMessageTime = System.currentTimeMillis() - 1_000;
        instrumentation.runOnMainSync(() -> messages.getOrCreateChat(id, user)
                .newAction(null, "Temporary history", com.xabber.android.data.message.ChatAction.contact_added, false));
        await("temporary history saved", () -> countChatMessages(id, user) > 0);
        var declined = new java.util.concurrent.CountDownLatch(1);
        org.jivesoftware.smack.StanzaListener observeDecline = stanza -> declined.countDown();
        connection.addStanzaSendingListener(observeDecline, stanza ->
                stanza instanceof org.jivesoftware.smack.packet.Presence packet
                        && packet.getType() == org.jivesoftware.smack.packet.Presence.Type.unsubscribed
                        && bare.equals(packet.getTo()));
        try {
            instrumentation.runOnMainSync(() -> presence.handleSubscriptionRequest(id, user));
            assertTrue(presence.hasSubscriptionRequest(id, user));
            var rosterManager = com.xabber.android.data.roster.RosterManager.getInstance();
            instrumentation.runOnMainSync(() -> rosterManager.removeContact(id, user, null));
            assertTrue("Decline sent", declined.await(8, java.util.concurrent.TimeUnit.SECONDS));
            await("server removed contact", () -> roster.getEntry(bare) == null);
            await("local pending request cleared", () -> !presence.hasSubscriptionRequest(id, user));
            await("contact messages removed", () -> countChatMessages(id, user) == 0);
            assertTrue("Chat OMEMO policy reset", omemo.chatRequirement(id, user)
                    == com.xabber.android.data.extension.omemo.OmemoSessions.ChatRequirement.DEFAULT);
            assertTrue("Earlier MAM history suppressed", messages.isDeletedContactHistory(id, user, oldMessageTime));
            assertTrue("New MAM messages allowed",
                    !messages.isDeletedContactHistory(id, user, System.currentTimeMillis() + 1_000));
        } finally {
            connection.removeStanzaSendingListener(observeDecline);
            var remaining = roster.getEntry(bare);
            if (remaining != null) roster.removeEntry(remaining);
        }
    }

    private static long countChatMessages(com.xabber.android.data.entity.AccountJid account,
                                          com.xabber.android.data.entity.UserJid user) {
        try (var realm = com.xabber.android.data.database.MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
            return com.xabber.android.data.database.MessageDatabaseManager.getChatMessagesQuery(realm, account, user).count();
        }
    }

    @Test
    public void shortConnectionsDoNotResetRetryDelay() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        assumeNotNull(InstrumentationRegistry.getArguments().getString("retryTest"));
        var context = instrumentation.getTargetContext();
        instrumentation.startActivitySync(new Intent(context, ContactListActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        instrumentation.runOnMainSync(() -> Utils.startXabberServiceCompat(context));
        await("application initialization", () -> Application.getInstance().isInitialized());
        var accounts = AccountManager.getInstance();
        var id = accounts.getEnabledAccounts().iterator().next();
        var account = accounts.getAccount(id);
        var retries = ReconnectionManager.getInstance();
        await("initial login", () -> account.getState() == ConnectionState.connected);
        instrumentation.runOnMainSync(() -> retries.requestReconnect(id));
        for (int attempt = 0; attempt < 2; attempt++) {
            account.getConnection().instantShutdown();
            await("short retry", () -> {
                instrumentation.runOnMainSync(retries::onTimer);
                return account.getConnection().isConnected() && account.getState() == ConnectionState.connected;
            });
        }
        account.getConnection().instantShutdown();
        try {
            long observeUntil = SystemClock.elapsedRealtime() + 2_500;
            while (SystemClock.elapsedRealtime() < observeUntil) {
                instrumentation.runOnMainSync(retries::onTimer);
                assertTrue("transient logins must not reset the retry delay",
                        !account.getConnection().isConnected());
                SystemClock.sleep(150);
            }
            await("eventual recovery", () -> {
                instrumentation.runOnMainSync(retries::onTimer);
                return account.getConnection().isConnected() && account.getState() == ConnectionState.connected;
            });
        } finally {
            instrumentation.runOnMainSync(() -> retries.connectNewAccount(account));
        }
    }

    @Test
    public void receivesContactPresenceAfterConnectingAgain() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        String address = InstrumentationRegistry.getArguments().getString("presencePeer");
        assumeNotNull(address);
        var peer = JidCreate.fullFrom(address);
        var context = instrumentation.getTargetContext();
        instrumentation.startActivitySync(new Intent(context, ContactListActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        instrumentation.runOnMainSync(() -> Utils.startXabberServiceCompat(context));
        await("application initialization", () -> Application.getInstance().isInitialized());
        var accounts = AccountManager.getInstance();
        var id = accounts.getEnabledAccounts().iterator().next();
        var account = accounts.getAccount(id);
        await("initial login", () -> account.getState() == ConnectionState.connected);
        await("initial contact presence", () -> "Presence QA online".equals(
                Roster.getInstanceFor(account.getConnection()).getPresenceResource(peer).getStatus()));
        instrumentation.runOnMainSync(() -> accounts.setEnabled(id, false));
        try {
            await("disconnect", () -> !account.getConnection().isConnected());
            android.util.Log.i("PresenceInterop", "READY_FOR_AWAY");
            SystemClock.sleep(1200);
        } finally {
            instrumentation.runOnMainSync(() -> accounts.setEnabled(id, true));
        }
        await("second login", () -> account.getState() == ConnectionState.connected);
        await("updated contact presence", () -> "Presence QA away".equals(
                Roster.getInstanceFor(account.getConnection()).getPresenceResource(peer).getStatus()));

        var connection = account.getConnection();
        instrumentation.runOnMainSync(() -> {
            accounts.setEnabled(id, false);
            accounts.setEnabled(id, true);
        });
        await("rapid off/on opens a fresh transport after the old one closes",
                () -> account.getConnection() != connection && account.getConnection().isConnected()
                        && account.getConnection().isAuthenticated());
        await("rapid off/on restores contact presence", () -> "Presence QA away".equals(
                Roster.getInstanceFor(account.getConnection()).getPresenceResource(peer).getStatus()));

        var mode = account.getRawStatusMode();
        var text = account.getStatusText();
        try {
            instrumentation.runOnMainSync(() -> {
                accounts.setStatus(id, StatusMode.unavailable, "");
                org.junit.Assert.assertFalse("a saved offline status must block automatic connection", account.connect());
                accounts.setEnabled(id, false);
                accounts.setEnabled(id, true);
            });
            await("manual enable overrides the saved offline status", () -> account.getRawStatusMode().isOnline()
                    && account.getDisplayConnectionState() == ConnectionState.connected);
        } finally {
            instrumentation.runOnMainSync(() -> accounts.setStatus(id, mode, text));
        }
    }

    private static void await(String stage, BooleanSupplier condition) {
        long deadline = SystemClock.elapsedRealtime() + 15_000;
        while (!condition.getAsBoolean() && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100);
        }
        assertTrue(stage, condition.getAsBoolean());
    }
}
