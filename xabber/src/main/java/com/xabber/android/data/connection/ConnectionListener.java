package com.xabber.android.data.connection;

import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.connection.listeners.OnConnectedListener;
import com.xabber.android.data.connection.listeners.OnDisconnectListener;
import com.xabber.android.data.extension.blocking.BlockingManager;
import com.xabber.android.data.extension.bookmarks.BookmarksManager;
import com.xabber.android.data.extension.carbons.CarbonManager;
import com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.message.MessageManager;
import com.xabber.android.data.roster.PresenceManager;

import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.sasl.SASLErrorException;

class ConnectionListener implements org.jivesoftware.smack.ConnectionListener, org.jivesoftware.smack.ReconnectionListener {

    private final ConnectionItem connectionItem;
    private final XMPPConnection session;

    ConnectionListener(ConnectionItem connectionItem, XMPPConnection session) {
        this.connectionItem = connectionItem;
        this.session = session;
    }

    private boolean isCurrentSession() {
        return !connectionItem.isRetired() && connectionItem.getConnection() == session;
    }

    private String getLogTag() {
        StringBuilder logTag = new StringBuilder();
        logTag.append(getClass().getSimpleName());

        if (connectionItem != null) {
            logTag.append(": ");
            logTag.append(connectionItem.getAccount());
        }
        return logTag.toString();
    }

    @Override
    public void connected(XMPPConnection connection) {
        if (!isCurrentSession() || connectionItem.isDisconnecting(session)) return;
        LogManager.i(getLogTag(), "connected");
        connectionItem.updateState(ConnectionState.authentication);

        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!isCurrentSession() || !session.isConnected()) return;
                for (OnConnectedListener listener : Application.getInstance().getManagers(OnConnectedListener.class)) {
                    listener.onConnected(connectionItem);
                }
            }
        });
    }

    @Override
    public void authenticated(XMPPConnection connection, final boolean resumed) {
        if (!isCurrentSession() || connectionItem.isDisconnecting(session)) return;
        if (!connectionItem.wantsConnection()) {
            connectionItem.disconnect();
            return;
        }
        if (Application.getInstance().isClosing()) {
            connectionItem.getConnection().instantShutdown();
            return;
        }
        LogManager.i(getLogTag(), "authenticated. resumed: " + resumed);
        // Smack's default login presence is disabled so the app can publish the saved status.
        // Publish it on both paths before starting optional service discovery.
        PresenceManager.getInstance().onAuthorized(connectionItem);
        if (!isCurrentSession() || !connectionItem.wantsConnection() || connectionItem.isDisconnecting(session)
                || !session.isConnected() || !session.isAuthenticated()) return;
        connectionItem.updateState(ConnectionState.connected);
        com.xabber.android.data.extension.csi.ClientStateManager.onAuthenticated(connectionItem.getConnection());

        // A resumed stream retains its server-side carbons, presence and MUC state.
        if (!resumed) {
        com.xabber.android.data.call.ArchivedIncomingCalls.restoreAfterPush(connectionItem.getAccount(), connection);
        CarbonManager.getInstance().onAuthorized(connectionItem);
        BlockingManager.getInstance().onAuthorized(connectionItem);
        HttpFileUploadManager.getInstance().onAuthorized(connectionItem);
        BookmarksManager.getInstance().onAuthorized(connectionItem.getAccount());
        com.xabber.android.data.extension.avatar.PepAvatars.restore(connectionItem.getAccount(), connection);
        com.xabber.android.data.extension.vcard.VCardManager.getInstance().restoreOwnAvatar(connectionItem.getAccount(), connectionItem.getConnection());
        com.xabber.android.data.extension.chat_markers.DisplayedSynchronization.restore(
                connectionItem.getAccount(), connection);
        }

        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!isCurrentSession() || !session.isConnected() || !session.isAuthenticated()) return;
                AccountManager.getInstance().removeAccountError(connectionItem.getAccount());
                MessageManager.getInstance().restoreRoomsAfterAuthentication(connectionItem.getAccount(), connection, resumed);
            }
        });
    }

    @Override
    public void connectionClosed() {
        if (!isCurrentSession()) return;
        LogManager.i(getLogTag(), "connectionClosed");
        connectionItem.updateState(ConnectionState.offline);

        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!isCurrentSession() || session.isConnected()) return;
                for (OnDisconnectListener listener
                        : Application.getInstance().getManagers(OnDisconnectListener.class)) {
                    listener.onDisconnect(connectionItem);
                }
            }
        });
    }

    // going to reconnect with Smack Reconnection manager
    @Override
    public void connectionClosedOnError(final Exception e) {
        if (!isCurrentSession()) return;
        LogManager.i(getLogTag(), "connectionClosedOnError " + e + " " + e.getMessage());
        connectionItem.updateState(ConnectionState.waiting);

        if (e instanceof XMPPException.StreamErrorException streamError) {
            connectionItem.invalidateTransport(session);
            if (streamError.getStreamError().getCondition()
                    == org.jivesoftware.smack.packet.StreamError.Condition.conflict) {
                AccountManager.getInstance().generateNewResourceForAccount(connectionItem.getAccount());
            }
        }

        if (e instanceof SASLErrorException) {
            AccountManager.getInstance().setEnabled(connectionItem.getAccount(), false);
        }

        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!isCurrentSession() || (session.isConnected() && session.isAuthenticated())) return;
                /*
                  Send to chats action of disconnect
                  Then RoomChat set state in "waiting" which need for rejoin to room
                 */
                MessageManager.getInstance().onDisconnect(connectionItem);
            }
        });
    }

    public void reconnectionSuccessful() {
        LogManager.i(getLogTag(), "reconnectionSuccessful");
    }

    @Override
    public void reconnectingIn(final int seconds) {
        if (!isCurrentSession()) return;
        LogManager.i(getLogTag(), "reconnecting in " + seconds + " seconds");
        if (connectionItem.getState() != ConnectionState.waiting && !connectionItem.getConnection().isAuthenticated()
                && !connectionItem.getConnection().isConnected()) {
            connectionItem.updateState(ConnectionState.waiting);
        }
    }

    @Override
    public void reconnectionFailed(final Exception e) {
        if (!isCurrentSession() || (session.isConnected() && session.isAuthenticated())) return;
        LogManager.i(getLogTag(), "reconnectionFailed " + e + " " + e.getMessage());
        connectionItem.updateState(ConnectionState.offline);
    }
}
