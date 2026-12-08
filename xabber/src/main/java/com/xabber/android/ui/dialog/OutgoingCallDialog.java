package com.xabber.android.ui.dialog;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import com.xabber.android.R;
import com.xabber.android.data.NetworkException;
import com.xabber.android.data.call.JingleInvitation;
import com.xabber.android.data.connection.StanzaSender;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.roster.RosterManager;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smackx.jingle.element.JingleReason;
import org.jxmpp.jid.EntityBareJid;

public final class OutgoingCallDialog {
    private OutgoingCallDialog() {}

    public static boolean isBlockedByEncryption(Activity activity, AccountJid account, UserJid user) {
        if (!com.xabber.android.data.extension.omemo.OmemoSessions.getInstance().isRequired(account, user)) {
            return false;
        }
        new androidx.appcompat.app.AlertDialog.Builder(activity)
                .setTitle(R.string.ng_call_encryption_title)
                .setMessage(R.string.ng_call_encryption_message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
        return true;
    }

    public static void start(Activity activity, AccountJid account, UserJid user, boolean video) {
        if (isBlockedByEncryption(activity, account, user)) return;
        EntityBareJid peer = user.getJid().asEntityBareJidIfPossible();
        if (peer == null) return;
        Message offer = JingleInvitation.propose(peer, true, video);
        StandardExtensionElement proposal = offer.getExtension("propose", JingleInvitation.NAMESPACE);
        String sid = proposal.getAttributeValue("id");
        com.xabber.android.data.account.AccountItem item =
                com.xabber.android.data.account.AccountManager.getInstance().getAccount(account);
        com.xabber.xmpp.smack.XMPPTCPConnection connection = item == null ? null : item.getConnection();
        if (connection == null || !connection.isAuthenticated()) {
            android.widget.Toast.makeText(activity, R.string.ng_call_connect_first, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        CallScreen dialog = new CallScreen(activity, video ? R.string.ng_video_call : R.string.ng_audio_call,
                RosterManager.getInstance().getName(account, user), R.string.ng_call_dialing);
        var media = new com.xabber.android.data.call.OutgoingMediaSession();
        CallControls controls = new CallControls(dialog, dialog::dismiss, media::setMicrophoneMuted);
        dialog.setCanceledOnTouchOutside(false);
        CallCameraControls camera = video ? new CallCameraControls() : null;
        Handler handler = new Handler(Looper.getMainLooper());
        CallRingback ringback = new CallRingback(handler);
        java.util.concurrent.atomic.AtomicReference<org.jxmpp.jid.FullJid> responder =
                new java.util.concurrent.atomic.AtomicReference<>();
        dialog.monitorConnection(media);
        java.util.concurrent.atomic.AtomicReference<JingleReason> reason = new java.util.concurrent.atomic.AtomicReference<>(JingleReason.Success);
        Runnable timeout = () -> {
            if (!dialog.isShowing()) return;
            reason.set(JingleReason.Timeout);
            dialog.dismiss();
            android.widget.Toast.makeText(activity, responder.get() == null ? R.string.ng_call_unanswered
                    : R.string.ng_call_setup_timeout, android.widget.Toast.LENGTH_SHORT).show();
        };
        java.util.concurrent.atomic.AtomicBoolean retract = new java.util.concurrent.atomic.AtomicBoolean(true);
        org.jivesoftware.smack.AbstractConnectionListener disconnect = new org.jivesoftware.smack.AbstractConnectionListener() {
            @Override public void connectionClosed() {
                retract.set(false);
                handler.post(() -> {
                    if (!dialog.isShowing()) return;
                    dialog.dismiss();
                    android.widget.Toast.makeText(activity, R.string.ng_call_disconnected, android.widget.Toast.LENGTH_SHORT).show();
                });
            }
            @Override public void connectionClosedOnError(Exception error) { connectionClosed(); }
        };
        connection.addConnectionListener(disconnect);
        org.jivesoftware.smack.StanzaListener responses = stanza -> {
            Message response = (Message) stanza;
            boolean declined = matches(response, "reject", sid);
            boolean ended = matches(response, "finish", sid);
            boolean accepted = matches(response, "proceed", sid);
            if (!declined && !ended && !accepted && !matches(response, "ringing", sid)) return;
            handler.post(() -> {
                if (!dialog.isShowing()) return;
                if (responder.get() != null && (!ended || !responder.get().equals(response.getFrom()))) return;
                if (accepted) {
                    ringback.close();
                    controls.activate(!video);
                    responder.set(response.getFrom().asEntityFullJidIfPossible());
                    handler.removeCallbacks(timeout);
                    handler.postDelayed(timeout, 60_000);
                    dialog.setStatus(R.string.ng_call_connecting_media);
                    if (camera != null) camera.activate(dialog, media);
                    media.start(activity, connection, responder.get(), sid, video, false, () -> handler.post(() -> {
                        if (!dialog.isShowing()) return;
                        handler.removeCallbacks(timeout);
                        dialog.setStatus(R.string.ng_media_connected);
                    }), () -> handler.post(() -> {
                        retract.set(false);
                        dialog.dismiss();
                    }), () -> handler.post(() -> {
                        if (!dialog.isShowing()) return;
                        reason.set(JingleReason.FailedTransport);
                        dialog.dismiss();
                        android.widget.Toast.makeText(activity, R.string.ng_call_media_failed,
                                android.widget.Toast.LENGTH_SHORT).show();
                    }));
                    return;
                }
                if (declined || ended) {
                    retract.set(false);
                    dialog.dismiss();
                    android.widget.Toast.makeText(activity, declined ? R.string.ng_call_declined : R.string.ng_call_ended,
                            android.widget.Toast.LENGTH_SHORT).show();
                } else {
                    dialog.setStatus(R.string.ng_call_ringing);
                }
            });
        };
        connection.addSyncStanzaListener(responses, stanza -> stanza instanceof Message
                && ((Message) stanza).getType() == Message.Type.chat && stanza.getFrom() != null
                && stanza.getFrom().isEntityFullJid() && peer.equals(stanza.getFrom().asBareJid())
                && !stanza.hasExtension("delay", "urn:xmpp:delay") && !stanza.hasExtension("x", "jabber:x:delay"));
        dialog.setOnDismissListener(ignored -> {
            ringback.close();
            controls.close();
            media.close(retract.get() ? reason.get() : null);
            handler.removeCallbacks(timeout);
            connection.removeConnectionListener(disconnect);
            connection.removeSyncStanzaListener(responses);
            if (!retract.get() || !connection.isAuthenticated()) return;
            try {
                StanzaSender.sendStanza(connection, responder.get() == null ? JingleInvitation.retract(peer, sid)
                        : JingleInvitation.finish(responder.get(), sid));
            } catch (NetworkException unavailable) {
                com.xabber.android.data.Application.getInstance().onError(unavailable);
            }
        });
        try {
            StanzaSender.sendStanza(connection, offer);
        } catch (NetworkException unavailable) {
            controls.close();
            media.close(null);
            connection.removeConnectionListener(disconnect);
            connection.removeSyncStanzaListener(responses);
            com.xabber.android.data.Application.getInstance().onError(unavailable);
            return;
        }
        if (camera != null) camera.prepare(dialog, media, controls);
        dialog.show();
        ringback.start();
        handler.postDelayed(timeout, 60_000);
    }

    private static boolean matches(Message response, String action, String sid) {
        org.jivesoftware.smack.packet.ExtensionElement element = response.getExtension(action, JingleInvitation.NAMESPACE);
        return element instanceof StandardExtensionElement
                && sid.equals(((StandardExtensionElement) element).getAttributeValue("id"));
    }
}
