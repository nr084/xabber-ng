package com.xabber.android.data.connection;

import androidx.annotation.NonNull;

import com.xabber.android.data.OnTimerListener;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.account.listeners.OnAccountRemovedListener;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.log.LogManager;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class ReconnectionManager implements OnAccountRemovedListener, OnTimerListener {

    /**
     * Intervals in seconds to be used for attempt to reconnect. First value
     * will be used on first attempt. Next value will be used if reconnection
     * fails. Last value will be used if there is no more values in array.
     */
    private final static int RECONNECT_AFTER[] = new int[]{0, 2, 10, 30, 60};
    private static final long STABLE_SESSION_MILLIS = 60_000;
    private static final String LOG_TAG = ReconnectionManager.class.getSimpleName();

    /**
     * Managed connections.
     */
    private final ConcurrentHashMap<AccountJid, ReconnectionInfo> connections;

    private static ReconnectionManager instance;

    public static ReconnectionManager getInstance() {
        if (instance == null) {
            instance = new ReconnectionManager();
        }

        return instance;
    }

    private ReconnectionManager() {
        connections = new ConcurrentHashMap<>();
    }

    @Override
    public void onTimer() {
        Collection<AccountJid> allAccounts = AccountManager.getInstance().getAllAccounts();

        for (AccountJid accountJid : allAccounts) {
            AccountItem account = AccountManager.getInstance().getAccount(accountJid);
            if (account != null) checkConnection(account, getReconnectionInfo(accountJid));
        }
    }

    private void checkConnection(AccountItem accountItem, ReconnectionInfo reconnectionInfo) {
        if (!accountItem.isEnabled()) {
            if (accountItem.getState() != ConnectionState.offline) {
                ((ConnectionItem)accountItem).updateState(ConnectionState.offline);
            }
        }

        if ((!accountItem.isEnabled() || !accountItem.getRawStatusMode().isOnline())
                && accountItem.getConnection().isConnected()) {
            accountItem.disconnect();
            return;
        }

        if (!isAccountNeedConnection(accountItem)) {
            if (!accountItem.isEnabled() || !accountItem.getRawStatusMode().isOnline()
                    || accountItem.hasStableConnection(STABLE_SESSION_MILLIS)) reconnectionInfo.reset();
            return;
        }

        if (!isTimeToReconnect(reconnectionInfo)) {
            LogManager.i(LOG_TAG, accountItem.getAccount()
                    + " not authenticated. State: " + accountItem.getState()
                    + " waiting... seconds from last reconnection "
                    + getTimeSinceLastReconnectionSeconds(reconnectionInfo));
            return;
        }

        boolean newThreadStarted = accountItem.connect();
        if (newThreadStarted) {
            reconnectionInfo.nextAttempt();
            LogManager.i(LOG_TAG, accountItem.getAccount()
                    + " not authenticated. new thread started. next attempt "
                    + reconnectionInfo.getReconnectAttempts());
        } else {
            LogManager.i(LOG_TAG, accountItem.getAccount()
                    + " not authenticated. attempt already in progress: "
                    + reconnectionInfo.getReconnectAttempts());
        }
    }

    private boolean isAccountNeedConnection(AccountItem accountItem) {
        return accountItem.isEnabled() && accountItem.getRawStatusMode().isOnline()
                && (!accountItem.getConnection().isConnected() || !accountItem.getConnection().isAuthenticated());
    }

    private boolean isTimeToReconnect(ReconnectionInfo reconnectionInfo) {
        int reconnectAfter;
        if (reconnectionInfo.getReconnectAttempts() < RECONNECT_AFTER.length) {
            reconnectAfter = RECONNECT_AFTER[reconnectionInfo.getReconnectAttempts()];
        } else {
            reconnectAfter = RECONNECT_AFTER[RECONNECT_AFTER.length - 1];
        }

        return getTimeSinceLastReconnectionSeconds(reconnectionInfo) >= reconnectAfter;
    }

    private long getTimeSinceLastReconnectionSeconds(ReconnectionInfo reconnectionInfo) {
        return TimeUnit.MILLISECONDS.toSeconds(android.os.SystemClock.elapsedRealtime()
                - reconnectionInfo.getLastReconnectionTimeMillis());
    }

    void onDefaultNetworkChanged() {
        for (AccountJid id : AccountManager.getInstance().getEnabledAccounts()) {
            AccountItem account = AccountManager.getInstance().getAccount(id);
            if (account != null && isAccountNeedConnection(account)) requestReconnect(id);
        }
        onTimer();
    }

    public void connectNewAccount(AccountItem account) {
        ReconnectionInfo info = getReconnectionInfo(account.getAccount());
        info.reset();
        checkConnection(account, info);
    }

    public void requestReconnect(AccountJid accountJid) {
        getReconnectionInfo(accountJid).reset();
    }

    @NonNull
    private ReconnectionInfo getReconnectionInfo(AccountJid accountJid) {
        return connections.computeIfAbsent(accountJid, ignored -> new ReconnectionInfo());
    }

    void resetReconnectionInfo(AccountJid accountJid) {
        ReconnectionInfo info = connections.get(accountJid);
        if (info != null) {
            info.reset();
        }
    }

    @Override
    public void onAccountRemoved(AccountItem accountItem) {
        connections.remove(accountItem.getAccount());
    }

}
