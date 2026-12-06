package com.xabber.android.data.extension.csi;

import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.AccountJid;

import org.jivesoftware.smack.AbstractXMPPConnection;
import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.packet.Nonza;
import org.jivesoftware.smackx.csi.packet.ClientStateIndication;

/**
 * Client State Indication (XEP-0352) manager
 * @author Ricki Hirner (www.bitfire.at)
 */
public class ClientStateManager {

    private static final String LOG_TAG = ClientStateManager.class.getSimpleName();
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final Runnable UPDATE = ClientStateManager::applyVisibility;
    private static final Object SEND_LOCK = new Object();
    private static boolean foreground;
    private static boolean screenOn = true;
    private static volatile boolean active;

    private ClientStateManager() {
    }


    public static void setInactive() {
        MAIN.post(() -> {
            screenOn = false;
            applyVisibility();
        });
    }

    public static void setActive() {
        MAIN.post(() -> {
            screenOn = true;
            applyVisibility();
        });
    }

    public static void setForeground(boolean visible) {
        foreground = visible;
        MAIN.removeCallbacks(UPDATE);
        if (visible) applyVisibility();
        else MAIN.postDelayed(UPDATE, 500);
    }

    private static void applyVisibility() {
        boolean visible = foreground && screenOn;
        if (active == visible) return;
        active = visible;
        com.xabber.android.data.Application.getInstance().runInBackgroundUserRequest(() -> {
            if (active == visible) sendClientState();
        });
    }

    private static Nonza state(boolean visible) {
        return visible ? ClientStateIndication.Active.INSTANCE : ClientStateIndication.Inactive.INSTANCE;
    }

    public static void onAuthenticated(AbstractXMPPConnection connection) {
        sendCurrentState(connection);
    }

    private static void sendClientState() {
        AccountManager accountManager = AccountManager.getInstance();
        for (AccountJid accountName : accountManager.getEnabledAccounts()) {
            AccountItem accountItem = accountManager.getAccount(accountName);
            if (accountItem == null) {
                continue;
            }

            AbstractXMPPConnection xmppConnection = accountItem.getConnection();
            sendCurrentState(xmppConnection);
        }
    }

    private static void sendCurrentState(AbstractXMPPConnection connection) {
        if (connection == null || !connection.isAuthenticated()
                || !connection.hasFeature("csi", ClientStateIndication.NAMESPACE)) return;
        synchronized (SEND_LOCK) {
            try {
                connection.sendNonza(state(active));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (SmackException.NotConnectedException disconnected) {
                LogManager.exception(LOG_TAG, disconnected);
            }
        }
    }

}
