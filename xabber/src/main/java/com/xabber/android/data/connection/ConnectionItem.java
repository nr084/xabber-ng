/**
 * Copyright (c) 2013, Redsolution LTD. All rights reserved.
 *
 * This file is part of Xabber project; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License, Version 3.
 *
 * Xabber is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License,
 * along with this program. If not, see http://www.gnu.org/licenses/.
 */
package com.xabber.android.data.connection;

import android.widget.Toast;

import androidx.annotation.NonNull;

import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.connection.listeners.OnPacketListener;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.roster.AccountRosterListener;
import com.xabber.android.data.extension.xtoken.XToken;

import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.StanzaListener;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smack.roster.Roster;
import org.jivesoftware.smack.sm.predicates.ForEveryStanza;
import com.xabber.xmpp.smack.XMPPTCPConnection;
import org.jivesoftware.smackx.ping.PingFailedListener;
import org.jivesoftware.smackx.ping.PingManager;
import org.jxmpp.jid.DomainBareJid;
import org.jxmpp.jid.EntityFullJid;
import org.jxmpp.jid.parts.Localpart;
import org.jxmpp.jid.parts.Resourcepart;

/**
 * Abstract connection.
 *
 * @author alexander.ivanov
 */
public abstract class ConnectionItem {

    @NonNull
    private final AccountJid account;

    final String logTag;

    /**
     * Connection options.
     */
    @NonNull
    private final ConnectionSettings connectionSettings;

    @NonNull
    private com.xabber.android.data.connection.ConnectionListener connectionListener;

    /**
     * XMPP connection.
     */
    @NonNull
    volatile XMPPTCPConnection connection;

    /**
     * Current state.
     */
    private ConnectionState state;
    private volatile long authenticatedAt;
    private PingFailedListener pingFailedListener;
    private final java.util.concurrent.atomic.AtomicBoolean checkingPing =
            new java.util.concurrent.atomic.AtomicBoolean();

    @NonNull
    private final AccountRosterListener rosterListener;
    Toast toast;

    private ConnectionThread connectionThread;
    private XMPPTCPConnection disconnectingConnection;
    private boolean reconnectAfterDisconnect;
    private volatile boolean retired;

    public ConnectionItem(boolean custom,
                          String host, int port, DomainBareJid serverName, Localpart userName,
                          Resourcepart resource, boolean storePassword, String password, String token,
                          XToken xToken, boolean saslEnabled, TLSMode tlsMode, boolean compression,
                          ProxyType proxyType, String proxyHost, int proxyPort,
                          String proxyUser, String proxyPassword) {
        this.account = AccountJid.from(userName, serverName, resource);
        this.logTag = getClass().getSimpleName() + ": " + account;
        rosterListener = new AccountRosterListener(getAccount());

        connectionSettings = new ConnectionSettings(userName,
                serverName, resource, custom, host, port, password, token, xToken,
                saslEnabled, tlsMode, compression, proxyType, proxyHost,
                proxyPort, proxyUser, proxyPassword);
        connection = createConnection();

        updateState(ConnectionState.offline);
    }

    private XMPPTCPConnection createConnection() {
        connection = ConnectionBuilder.build(account, connectionSettings);
        connectionListener = new com.xabber.android.data.connection.ConnectionListener(this, connection);
        LogManager.i(logTag, "Connection created");

        connectionThread = new ConnectionThread(connection, this);

        addConnectionListeners();
        configureConnection();

        return connection;
    }


    @NonNull
    public AccountJid getAccount() {
        return account;
    }

    @NonNull
    public XMPPTCPConnection getConnection() {
        return connection;
    }

    /**
     * @return connection options.
     */
    @NonNull
    public ConnectionSettings getConnectionSettings() {
        return connectionSettings;
    }

    public synchronized ConnectionState getState() {
        return state;
    }

    /**
     * Returns real full jid, that was assigned while login.
     *
     * @return <code>null</code> if connection is not established.
     */
    public EntityFullJid getRealJid() {
        return connection.getUser();
    }

    public synchronized boolean connect() {
        if (!wantsConnection() || Application.getInstance().isClosing()) return false;
        if (disconnectingConnection == connection) {
            reconnectAfterDisconnect = true;
            return false;
        }
        if (connection.isConnected() && connection.isAuthenticated()) return false;
        LogManager.i(logTag, "connect");
        if (connectionThread != null && connectionThread.stalled(android.os.SystemClock.elapsedRealtime())) {
            if (!NetworkManager.isNetworkAvailable()) return false;
            // A blocked DNS or TLS call may outlive interruption. Detach first so
            // its eventual close cannot reset the replacement session.
            LogManager.i(logTag, "XMPP login deadline exceeded, replacing transport");
            XMPPTCPConnection stale = connection;
            connectionThread.cancel();
            createNewConnection();
            Thread shutdown = new Thread(stale::instantShutdown, "Expired XMPP transport");
            shutdown.setDaemon(true);
            shutdown.start();
        } else if (connectionThread != null && connectionThread.needsFreshConnection()) {
            createNewConnection();
        } else if (connectionThread == null) {
            connectionThread = new ConnectionThread(connection, this);
        }

        return connectionThread.start();
    }

    boolean wantsConnection() {
        return !retired && (!(this instanceof AccountItem item)
                || (item.isEnabled() && item.getRawStatusMode().isOnline()));
    }

    synchronized void invalidateTransport(org.jivesoftware.smack.XMPPConnection session) {
        if (connection == session && connectionThread != null) connectionThread.requireFreshConnection();
    }

    private void configureConnection() {
        // enable Stream Management support. SMACK will only enable SM if supported by the server,
        // so no additional checks are required.
        connection.setUseStreamManagement(true);
        connection.setUseStreamManagementResumption(true);
        connection.setPreferredResumptionTime(300);

        // The upstream logging callback includes raw XML and exception messages,
        // which may contain plaintext bodies or credentials. Reject the malformed
        // stanza without disclosing its content to device logs.
        connection.setParsingExceptionCallback(unparsed ->
                LogManager.i("XMPP parser", "Malformed stanza rejected"));

    }

    private void addConnectionListeners() {
        final Roster roster = Roster.getInstanceFor(connection);
        roster.addRosterListener(rosterListener);
        roster.addRosterLoadedListener(rosterListener);
        roster.setSubscriptionMode(Roster.SubscriptionMode.manual);
        roster.setRosterLoadedAtLogin(true);

        connection.addAsyncStanzaListener(everyStanzaListener, ForEveryStanza.INSTANCE);
        connection.addConnectionListener(connectionListener);
        com.xabber.android.data.extension.chat_markers.DisplayedSynchronization.register(getAccount(), connection);
        com.xabber.android.data.extension.avatar.PepAvatars.register(getAccount(), connection);
        com.xabber.android.data.extension.bookmarks.BookmarksManager.getInstance()
                .registerPepUpdates(getAccount(), connection);

        XMPPTCPConnection session = connection;
        pingFailedListener = () -> checkFailedPing(session);
        PingManager.getInstanceFor(session).registerPingFailedListener(pingFailedListener);
    }

    /**
     * Update password.
     */
    protected void onPasswordChanged(String password) {
        connectionSettings.setPassword(password);
    }

    public boolean isRetired() {
        return retired;
    }

    /** Prevent a removed account's worker from claiming or reconnecting its session. */
    public void retire() {
        retired = true;
        connectionThread.cancel();
        disconnect();
    }

    public synchronized void disconnect() {
        XMPPTCPConnection disconnecting = connection;
        reconnectAfterDisconnect = false;
        if (disconnectingConnection == disconnecting) return;
        disconnectingConnection = disconnecting;
        ConnectionThread worker = connectionThread;
        if (worker != null) worker.cancel();
        Thread thread = new Thread("Disconnection thread for " + disconnecting) {
            @Override
            public void run() {
                try {
                    if (worker != null) worker.awaitCancellation();
                    disconnecting.disconnect();
                } catch (IllegalStateException failure) {
                    LogManager.w(logTag, "Connection worker did not stop during disconnect");
                    disconnecting.instantShutdown();
                } finally {
                    Application.getInstance().runOnUiThread(() -> finishDisconnect(disconnecting));
                }
            }

        };
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.setDaemon(true);
        thread.start();
    }

    private synchronized void finishDisconnect(XMPPTCPConnection disconnected) {
        if (disconnectingConnection != disconnected) return;
        disconnectingConnection = null;
        boolean reconnect = reconnectAfterDisconnect;
        reconnectAfterDisconnect = false;
        if (connection != disconnected || retired || Application.getInstance().isClosing()) return;
        updateState(ConnectionState.offline);
        if (reconnect && this instanceof AccountItem item && item.isEnabled()
                && item.getRawStatusMode().isOnline()) {
            ReconnectionManager.getInstance().connectNewAccount(item);
        }
    }

    protected synchronized boolean isDisconnecting(org.jivesoftware.smack.XMPPConnection session) {
        return disconnectingConnection == session;
    }

    /** Synchronous shutdown used only before an explicit full data wipe. */
    public void disconnectForWipe() {
        if (connectionThread != null) connectionThread.cancel();
        connection.instantShutdown();
        if (connectionThread != null) connectionThread.awaitCancellation();
        connection.disconnect();
    }

    public void recreateConnection() {
        replaceConnection(false);
    }

    public void recreateConnectionWithEnable(final AccountJid account) {
        replaceConnection(true);
    }

    private void replaceConnection(boolean enable) {
        final XMPPTCPConnection previous = connection;
        final ConnectionThread previousWorker = connectionThread;
        previousWorker.cancel();
        Thread thread = new Thread(() -> {
            updateState(ConnectionState.disconnecting);
            previous.instantShutdown();
            Application.getInstance().runOnUiThread(() -> {
                AccountManager accounts = AccountManager.getInstance();
                com.xabber.android.data.account.AccountItem item = accounts.getAccount(account);
                if (previous != connection || item != this || Application.getInstance().isClosing()) return;
                createNewConnection();
                ReconnectionManager.getInstance().resetReconnectionInfo(account);
                if (enable) accounts.setEnabled(account, true);
                if (item.isEnabled() && item.getRawStatusMode().isOnline()) connect();
            });
        }, "Replace XMPP connection");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.setDaemon(true);
        thread.start();
    }
    private void createNewConnection() {
        LogManager.i(logTag, "createNewConnection");

        PingManager.getInstanceFor(connection).unregisterPingFailedListener(pingFailedListener);

        connection.removeConnectionListener(connectionListener);
        connection.removeAsyncStanzaListener(everyStanzaListener);
        final Roster roster = Roster.getInstanceFor(connection);
        roster.removeRosterLoadedListener(rosterListener);
        roster.removeRosterListener(rosterListener);

        com.xabber.android.data.extension.omemo.OmemoSessions.getInstance().detach(connection);
        createConnection();
    }

    void updateState(ConnectionState newState) {
        boolean changed = setState(newState);

        if (changed && !retired && !Application.getInstance().isClosing()) {
            if (newState == ConnectionState.connected) {
                AccountManager.getInstance().setSuccessfulConnectionHappened(account, true);
            }

            AccountManager.getInstance().onAccountChanged(getAccount());
        }
    }

    private synchronized boolean setState(ConnectionState newState) {
        ConnectionState prevState = this.state;

        this.state = newState;
        if (newState == ConnectionState.connected) {
            authenticatedAt = android.os.SystemClock.elapsedRealtime();
        }

        LogManager.i(logTag, "updateState. prev " + prevState + " new "  + newState);

        return prevState != state;
    }


    private StanzaListener everyStanzaListener = new StanzaListener() {
        @Override
        public void processStanza(final Stanza stanza) throws SmackException.NotConnectedException {
            if (retired || Application.getInstance().isClosing()) return;
            Application.getInstance().runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (retired || Application.getInstance().isClosing()) return;
                    for (OnPacketListener listener : Application.getInstance().getManagers(OnPacketListener.class)) {
                        listener.onStanza(ConnectionItem.this, stanza);
                    }
                }
            });
        }
    };

    public boolean hasStableConnection(long minimumMillis) {
        return getState() == ConnectionState.connected
                && android.os.SystemClock.elapsedRealtime() - authenticatedAt >= minimumMillis;
    }

    private void checkFailedPing(XMPPTCPConnection session) {
        long sessionStart = authenticatedAt;
        if (!canCheckPing(session, sessionStart) || !checkingPing.compareAndSet(false, true)) return;
        long lastStanza = session.getLastStanzaReceived();
        Application.getInstance().runInBackgroundUserRequest(() -> {
            try {
                if (!canCheckPing(session, sessionStart) || session.getLastStanzaReceived() != lastStanza) return;
                boolean reachable = PingManager.getInstanceFor(session).pingMyServer(false, 5_000);
                if (!reachable && canCheckPing(session, sessionStart)
                        && session.getLastStanzaReceived() == lastStanza) {
                    LogManager.i(logTag, "Confirmed server ping timeout");
                    disconnect();
                }
            } catch (org.jivesoftware.smack.SmackException.NotConnectedException ignored) {
                // The normal disconnect callback handles the transport that has already closed.
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                checkingPing.set(false);
            }
        });
    }

    private boolean canCheckPing(XMPPTCPConnection session, long sessionStart) {
        return !retired && !Application.getInstance().isClosing() && connection == session
                && authenticatedAt == sessionStart && android.os.SystemClock.elapsedRealtime() - sessionStart >= 5_000
                && !isDisconnecting(session) && session.isConnected() && session.isAuthenticated();
    }

}
