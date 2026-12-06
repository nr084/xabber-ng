/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.net.Uri;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.view.ContextThemeWrapper;

import com.xabber.android.R;
import com.xabber.android.data.ActivityManager;
import com.xabber.android.data.Application;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.call.JingleSessionEnd;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.file.FileManager;
import com.xabber.android.data.roster.RosterManager;
import com.xabber.android.service.AttachmentStorage;

import org.jivesoftware.smack.ConnectionListener;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPConnectionRegistry;
import org.jivesoftware.smack.packet.IQ;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.disco.ServiceDiscoveryManager;
import org.jivesoftware.smackx.jingle.JingleManager;
import org.jivesoftware.smackx.jingle.JingleSessionHandler;
import org.jivesoftware.smackx.jingle.element.Jingle;
import org.jivesoftware.smackx.jingle.element.JingleReason;
import org.jxmpp.jid.FullJid;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

public final class JingleAttachmentReceiver {
    private static final String CHANNEL = "incoming_files";
    private static final int NOTICE_ID = 1;
    private static final int RECEIVED_ID = 2;
    private static final long OFFER_LIFETIME_MS = 70_000;
    private static Pending activePrompt; // Main thread only.
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean BUSY = new AtomicBoolean();

    private JingleAttachmentReceiver() {}

    public static void initialize() {
        XMPPConnectionRegistry.addConnectionCreationListener(connection -> {
            var router = new IbbFileRouter();
            router.attach(connection);
            var jingle = JingleManager.getInstanceFor(connection);
            JingleFileNegotiation.installProviders();
            jingle.registerDescriptionHandler(JingleFileOffer.NAMESPACE,
                    request -> offer(connection, router, request));
            var discovery = ServiceDiscoveryManager.getInstanceFor(connection);
            discovery.addFeature(Jingle.NAMESPACE);
            discovery.addFeature(JingleFileOffer.NAMESPACE);
            discovery.addFeature(JingleFileNegotiation.TRANSPORT);
        });
    }

    private static IQ offer(XMPPConnection connection, IbbFileRouter router, Jingle request) {
        FullJid peer = request.getFrom() == null ? null : request.getFrom().asFullJidIfPossible();
        if (peer == null || connection.getUser() == null || !connection.isAuthenticated()
                || !connection.isSecureConnection()) {
            return IQ.createErrorResponse(request, StanzaError.Condition.not_acceptable);
        }

        JingleFileNegotiation offer;
        UserJid user;
        try {
            offer = JingleFileNegotiation.readOffer(request, connection.getUser());
            user = UserJid.from(peer.asBareJid());
        } catch (IllegalArgumentException | UserJid.UserJidCreateException invalid) {
            return IQ.createErrorResponse(request, StanzaError.Condition.bad_request);
        }

        AccountJid account = null;
        for (var item : AccountManager.getInstance().getAllAccountItems()) {
            if (item.getConnection() == connection) {
                account = item.getAccount();
                break;
            }
        }
        if (account == null || !permitted(account, user) || !BUSY.compareAndSet(false, true)) {
            return IQ.createErrorResponse(request, StanzaError.Condition.not_acceptable);
        }
        var pending = new Pending(connection, router, peer, offer, account, user);
        JingleManager.getInstanceFor(connection).registerJingleSessionHandler(peer, offer.sessionId(), pending.handler);
        MAIN.post(pending::show);
        return IQ.createResultIQ(request);
    }

    static int attachmentTheme() {
        return SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark
                ? R.style.ThemeDark : R.style.Theme;
    }

    private static AlertDialog.Builder themedDialog(Activity activity) {
        return new AlertDialog.Builder(new ContextThemeWrapper(activity, attachmentTheme()));
    }

    static boolean open(IncomingAttachmentActivity activity, String token) {
        Pending pending = activePrompt;
        if (pending == null || !pending.token.equals(token) || pending.ended.get()) return false;
        pending.showDialog(activity);
        return true;
    }

    private static NotificationManager notifications() {
        var app = Application.getInstance();
        var manager = app.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                app.getString(R.string.ng_direct_receive_channel), NotificationManager.IMPORTANCE_DEFAULT));
        return manager;
    }

    private static Notification.Builder notification(int title, String detail) {
        var app = Application.getInstance();
        return new Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_online)
                .setContentTitle(app.getString(title)).setContentText(detail)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true);
    }

    private static boolean permitted(AccountJid account, UserJid user) {
        return RosterManager.getInstance().isSubscribed(account, user)
                && JingleAttachmentSender.permitted(account, user);
    }

    private static final class Pending {
        final XMPPConnection connection;
        final IbbFileRouter router;
        final FullJid peer;
        final JingleFileNegotiation offer;
        final AccountJid account;
        final UserJid user;
        final JingleSessionHandler handler;
        final AtomicBoolean ended = new AtomicBoolean();
        final String token = "xabber-file://incoming/" + UUID.randomUUID();
        final Runnable timeout = () -> finish(JingleReason.Timeout);
        AlertDialog dialog;
        ConnectionListener disconnect;

        Pending(XMPPConnection connection, IbbFileRouter router, FullJid peer, JingleFileNegotiation offer,
                AccountJid account, UserJid user) {
            this.connection = connection;
            this.router = router;
            this.peer = peer;
            this.offer = offer;
            this.account = account;
            this.user = user;
            handler = stanza -> {
                if (!JingleSessionEnd.endsSession(stanza, peer, offer.sessionId())) {
                    return IQ.createErrorResponse(stanza, StanzaError.Condition.unexpected_request);
                }
                if (ended.compareAndSet(false, true)) MAIN.post(() -> finish(null));
                return IQ.createResultIQ(stanza);
            };
        }

        void show() {
            if (ended.get()) return;
            disconnect = JingleFileSession.watchDisconnect(connection, () -> {
                if (ended.compareAndSet(false, true)) MAIN.post(() -> finish(null));
            });
            if (ended.get()) return;
            activePrompt = this;
            var manager = notifications();
            var app = Application.getInstance();
            boolean posted = manager.areNotificationsEnabled()
                    && manager.getNotificationChannel(CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
            if (posted) {
                var open = new Intent(app, IncomingAttachmentActivity.class).setData(Uri.parse(token));
                var action = PendingIntent.getActivity(app, 0, open, PendingIntent.FLAG_IMMUTABLE);
                manager.notify(token, NOTICE_ID, notification(R.string.ng_direct_receive, offer.file().name())
                        .setContentIntent(action).setTimeoutAfter(OFFER_LIFETIME_MS).build());
            }
            var activity = ActivityManager.getInstance().getResumedActivity();
            if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                showDialog(activity);
            } else if (!posted) {
                finish(JingleReason.Decline);
                return;
            }
            MAIN.postDelayed(timeout, OFFER_LIFETIME_MS);
        }

        void showDialog(Activity activity) {
            if (dialog != null) dialog.dismiss();
            dialog = themedDialog(activity)
                    .setTitle(R.string.ng_direct_receive)
                    .setMessage(activity.getString(R.string.ng_direct_receive_confirmation,
                            user.toString(), offer.file().name(), offer.file().size()))
                    .setPositiveButton(R.string.ng_direct_receive_accept, (d, which) -> accept())
                    .setNegativeButton(android.R.string.cancel, (d, which) -> finish(JingleReason.Decline))
                    .setOnCancelListener(d -> finish(JingleReason.Decline))
                    .setOnDismissListener(d -> {
                        if (activity instanceof IncomingAttachmentActivity) activity.finish();
                    })
                    .show();
        }

        void clearPrompt() {
            MAIN.removeCallbacks(timeout);
            if (disconnect != null) connection.removeConnectionListener(disconnect);
            if (activePrompt == this) activePrompt = null;
            Application.getInstance().getSystemService(NotificationManager.class).cancel(token, NOTICE_ID);
            if (dialog != null) dialog.dismiss();
            JingleManager.getInstanceFor(connection)
                    .unregisterJingleSessionHandler(peer, offer.sessionId(), handler);
        }

        void finish(JingleReason reason) {
            // A remote termination marks ended before posting, to close the accept race.
            if (reason != null && !ended.compareAndSet(false, true)) return;
            clearPrompt();
            BUSY.set(false);
            if (reason != null) JingleManager.getThreadPool().execute(() ->
                    JingleFileSession.terminate(connection, peer, offer.sessionId(), reason));
        }

        void accept() {
            if (!ended.compareAndSet(false, true)) return;
            clearPrompt();
            JingleManager.getThreadPool().execute(() -> {
                var app = Application.getInstance();
                Path directory = null;
                try {
                    if (!permitted(account, user)) {
                        JingleFileSession.terminate(connection, peer, offer.sessionId(), JingleReason.Decline);
                        return;
                    }
                    directory = Files.createTempDirectory(AttachmentStorage.directory(app).toPath(), "received-");
                    Path destination = directory.resolve(offer.file().name());
                    JingleFileSession.receive(connection, router, peer, offer, destination);
                    MAIN.post(() -> showReceived(destination));
                } catch (Exception failure) {
                    if (directory != null) {
                        try {
                            Files.deleteIfExists(directory);
                        } catch (java.io.IOException ignored) {
                            // A completed attachment can still be present.
                        }
                    }
                    MAIN.post(() -> Toast.makeText(app, R.string.ng_direct_receive_failed, Toast.LENGTH_LONG).show());
                } finally {
                    BUSY.set(false);
                }
            });
        }

        void showReceived(Path destination) {
            var activity = ActivityManager.getInstance().getResumedActivity();
            var uri = FileManager.getFileUri(destination.toFile());
            var share = new Intent(Intent.ACTION_SEND).setType(offer.file().mediaType())
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(ClipData.newRawUri(null, uri));
            var chooser = Intent.createChooser(share, null);
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                var app = Application.getInstance();
                var action = PendingIntent.getActivity(app, token.hashCode(), chooser, PendingIntent.FLAG_IMMUTABLE);
                notifications().notify(token, RECEIVED_ID, notification(R.string.ng_direct_receive_complete,
                        offer.file().name()).setContentIntent(action).setAutoCancel(true).build());
                return;
            }
            themedDialog(activity)
                    .setTitle(R.string.ng_direct_receive_complete)
                    .setMessage(offer.file().name())
                    .setPositiveButton(R.string.ng_direct_receive_share, (d, which) -> {
                        try {
                            activity.startActivity(chooser);
                        } catch (ActivityNotFoundException unavailable) {
                            Toast.makeText(activity, R.string.ng_direct_receive_failed, Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton(android.R.string.ok, null).show();
        }
    }
}
