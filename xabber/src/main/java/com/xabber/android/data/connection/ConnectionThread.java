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


import androidx.annotation.NonNull;

import com.xabber.android.data.account.AccountErrorEvent;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.extension.forward.ForwardComment;
import com.xabber.android.data.extension.forward.ForwardCommentProvider;
import com.xabber.android.data.extension.references.ReferenceElement;
import com.xabber.android.data.extension.references.ReferencesProvider;
import com.xabber.android.data.extension.xtoken.SessionsIQ;
import com.xabber.android.data.extension.xtoken.SessionsProvider;
import com.xabber.android.data.extension.xtoken.XTokenIQ;
import com.xabber.android.data.extension.xtoken.XTokenProvider;
import com.xabber.android.data.log.AndroidLoggingHandler;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.xaccount.HttpConfirmIq;
import com.xabber.android.data.xaccount.HttpConfirmIqProvider;
import com.xabber.xmpp.smack.SASLXTOKENMechanism;
import com.xabber.xmpp.smack.XMPPTCPConnection;

import org.greenrobot.eventbus.EventBus;
import org.jivesoftware.smack.AbstractXMPPConnection;
import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.XMPPException;
import org.jivesoftware.smack.provider.ProviderManager;
import org.jivesoftware.smack.sasl.SASLErrorException;
import org.jivesoftware.smack.util.DNSUtil;
import org.jivesoftware.smackx.xdata.packet.DataForm;

import java.io.IOException;
import java.util.logging.Level;


class ConnectionThread {

    @NonNull
    private final XMPPTCPConnection connection;
    @SuppressWarnings("WeakerAccess")
    @NonNull
    final ConnectionItem connectionItem;
    private Thread thread;
    private long startedAt;
    private volatile boolean cancelled;
    private volatile boolean needsFreshConnection;

    ConnectionThread(@NonNull XMPPTCPConnection connection, @NonNull ConnectionItem connectionItem) {
        this.connection = connection;
        this.connectionItem = connectionItem;
        createNewThread();
    }

    private void createNewThread() {
        LogManager.i(this, "Creating new connection thread");
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                if (shouldStop()) return;
                if (NetworkManager.isNetworkAvailable()) {
                    connectAndLogin();
                } else {
                    connectionItem.updateState(ConnectionState.waiting);
                    LogManager.i(this, "No network connection");
                }
            }
        });
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.setDaemon(true);
    }

    /**
     *
     * @return true if connection thread started, false if already running - nothing changed
     */
    synchronized boolean start() {
        if (cancelled || com.xabber.android.data.Application.getInstance().isClosing()) return false;
        if (thread.getState() == Thread.State.TERMINATED) {
            LogManager.i(this, "Connection thread is finished, creating new one...");
            createNewThread();
        }

        if (thread.getState() == Thread.State.NEW) {
            LogManager.i(this, "Connection thread is new, starting...");
            startedAt = android.os.SystemClock.elapsedRealtime();
            thread.start();
            return true;
        } else {
            LogManager.i(this, "Connection thread is running already");
            return false;
        }
    }

    @SuppressWarnings("WeakerAccess")
    void connectAndLogin() {
        if (shouldStop()) return;
        if (!com.xabber.android.utils.LocalNetworkAccess.canConnect(
                com.xabber.android.data.Application.getInstance(),connectionItem.getConnectionSettings())) {
            connectionItem.updateState(ConnectionState.waiting);
            return;
        }
        AndroidLoggingHandler.reset(new AndroidLoggingHandler());
        java.util.logging.Logger.getLogger("org.jivesoftware.smack").setLevel(Level.WARNING);

        if ((connection.getConfiguration().getPassword() == null || connection.getConfiguration().getPassword().isEmpty())) {
            AccountErrorEvent accountErrorEvent = new AccountErrorEvent(connectionItem.getAccount(),
                    AccountErrorEvent.Type.PASS_REQUIRED, "");

            //com.xabber.android.data.account.AccountManager.getInstance().addAccountError(accountErrorEvent);
            com.xabber.android.data.account.AccountManager.getInstance().setEnabled(connectionItem.getAccount(), false);
            EventBus.getDefault().postSticky(accountErrorEvent);
            return;
        }

//        switch (SettingsManager.connectionDnsResolver()) {
//            case dnsJavaResolver:
//                LogManager.i(this, "Use DNS Java resolver");
//                ExtDNSJavaResolver.setup();
//                break;
//            case miniDnsResolver:
//                LogManager.i(this, "Use Mini DNS resolver");
//                MiniDnsResolver.setup();
//                break;
//        }

        LogManager.i(this, "Use DNS Java resolver");
        ExtDNSJavaResolver.setup();
        com.xabber.android.data.extension.httpfileupload.UploadSizeError.registerProvider();
        ProviderManager.addExtensionProvider("fallback", "urn:xmpp:fallback:0",
                new com.xabber.android.data.message.MessageFallback.Provider());

        ProviderManager.addExtensionProvider(ForwardComment.ELEMENT,
                ForwardComment.NAMESPACE, new ForwardCommentProvider());

        ProviderManager.addExtensionProvider(ReferenceElement.ELEMENT,
                ReferenceElement.NAMESPACE, new ReferencesProvider());

        com.xabber.android.data.extension.muc.ChannelSearch.register();
        com.xabber.android.data.message.SpoilerMessage.register();
        ProviderManager.addIQProvider("jingle", org.jivesoftware.smackx.jingle.element.Jingle.NAMESPACE,
                new com.xabber.android.data.call.JingleEnvelopeProvider());
        ProviderManager.addIQProvider("services", com.xabber.android.data.call.ExternalIceServices.NAMESPACE,
                new com.xabber.android.data.call.ExternalIceServices.Provider());
        ProviderManager.addIQProvider(XTokenIQ.ELEMENT,
                XTokenIQ.NAMESPACE, new XTokenProvider());

        ProviderManager.addIQProvider(SessionsIQ.ELEMENT,
                SessionsIQ.NAMESPACE, new SessionsProvider());

        try {
            com.xabber.android.data.extension.omemo.OmemoSessions.getInstance().attach(connectionItem, connection);
            if (shouldStop()) return;
            LogManager.i(this, "Trying to connect and login...");
            if (!connection.isConnected()) {
                connectionItem.updateState(ConnectionState.connecting);
                connection.connect();
            } else {
                LogManager.i(this, "Already connected");
            }

            if (shouldStop()) {
                connection.instantShutdown();
                return;
            }
            if (!connection.isAuthenticated()) {
                ProviderManager.addIQProvider(HttpConfirmIq.ELEMENT,
                        HttpConfirmIq.NAMESPACE, new HttpConfirmIqProvider());

                connection.login();
                if (shouldStop()) connection.instantShutdown();

            } else {
                LogManager.i(this, "Already authenticated");
            }
        } catch (SASLErrorException e)  {
            if (shouldStop()) return;
            LogManager.exception(this, e);

            if (e.getMechanism().equals(SASLXTOKENMechanism.NAME)) {
                LogManager.d(this, "Authorization error with x-token: " + e.toString());
                AccountManager.getInstance().removeXToken(connectionItem.getAccount());
            }

            AccountErrorEvent accountErrorEvent = new AccountErrorEvent(connectionItem.getAccount(),
                    AccountErrorEvent.Type.AUTHORIZATION, AccountErrorEvent.safeTrace(e));

            //com.xabber.android.data.account.AccountManager.getInstance().addAccountError(accountErrorEvent);
            com.xabber.android.data.account.AccountManager.getInstance().setEnabled(connectionItem.getAccount(), false);
            EventBus.getDefault().postSticky(accountErrorEvent);

            // catching RuntimeExceptions seems to be strange, but we got a lot of error coming from
            // Smack or mini DSN client inside of Smack.
        } catch (XMPPException | SmackException | IOException | RuntimeException e) {
            if (ServerCertificateTrust.DecisionRequired.caused(e)) return;
            if (shouldStop()) return;
            LogManager.exception(this, e);

            if (!((AccountItem)connectionItem).isSuccessfulConnectionHappened()) {
                LogManager.i(this, "There was no successful connection, disabling account");

                AccountErrorEvent accountErrorEvent = AccountErrorEvent.connection(connectionItem.getAccount(), e);

                com.xabber.android.data.account.AccountManager.getInstance().addAccountError(accountErrorEvent);
                com.xabber.android.data.account.AccountManager.getInstance().setEnabled(connectionItem.getAccount(), false);
                EventBus.getDefault().postSticky(accountErrorEvent);
            } else if (!connection.isAuthenticated()) {
                if (connection.isConnected()) {
                    connection.instantShutdown();
                }
                // Smack can retain failed SASL negotiation state across reconnects.
                if (e instanceof SmackException.SmackSaslException || e instanceof XMPPException.StreamErrorException
                        || connectionItem.getState() == ConnectionState.authentication) requireFreshConnection();
                if (!shouldStop()) connectionItem.updateState(ConnectionState.waiting);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LogManager.exception(this, e);
        }

        LogManager.i(this, "Connection thread finished");
    }

    synchronized boolean stalled(long now) {
        return AttemptDeadline.expired(startedAt, now, thread.isAlive(), cancelled,
                connection.isConnected() && connection.isAuthenticated());
    }

    private boolean shouldStop() {
        return cancelled || connectionItem.getConnection() != connection
                || com.xabber.android.data.Application.getInstance().isClosing()
                || !connectionItem.wantsConnection();
    }

    void requireFreshConnection() {
        needsFreshConnection = true;
    }

    boolean needsFreshConnection() {
        return (cancelled || needsFreshConnection)
                && (thread.getState() == Thread.State.TERMINATED || thread.getState() == Thread.State.NEW);
    }

    void cancel() {
        cancelled = true;
        Thread running = thread;
        if (running != null) running.interrupt();
    }

    void awaitCancellation() {
        Thread running = thread;
        if (running == null || running == Thread.currentThread()) return;
        try {
            running.join(25_000);
            if (running.isAlive()) throw new IllegalStateException("Connection has not stopped; data wipe was cancelled");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Data wipe was interrupted");
        }
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + ": " + connectionItem.getAccount();
    }
}
