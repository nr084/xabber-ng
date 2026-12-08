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
