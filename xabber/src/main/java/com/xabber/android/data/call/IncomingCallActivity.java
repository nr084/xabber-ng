package com.xabber.android.data.call;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import com.xabber.android.R;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.roster.RosterManager;
import com.xabber.android.ui.dialog.CallScreen;
import org.jivesoftware.smackx.jingle.element.JingleReason;
import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.stringprep.XmppStringprepException;

public final class IncomingCallActivity extends Activity {
    private final OutgoingMediaSession media = new OutgoingMediaSession();
    private final Handler timer = new Handler(Looper.getMainLooper());
    private JingleReason reason = JingleReason.Success;
    private boolean started;
    private Runnable removeListener = () -> {};

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!pending()) { finish(); return; }
        java.util.List<String> missing = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            missing.add(Manifest.permission.RECORD_AUDIO);
        if (getIntent().getBooleanExtra("video", false)
                && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            missing.add(Manifest.permission.CAMERA);
        if (missing.isEmpty()) answer();
        else requestPermissions(missing.toArray(new String[0]), 1);
    }

    private boolean pending() {
        if (getIntent().getData() == null || getIntent().getData().getPathSegments().size() != 3) return false;
        for (StatusBarNotification note : getSystemService(NotificationManager.class).getActiveNotifications())
            if (note.getId() == 1 && getIntent().getDataString().equals(note.getTag())) return true;
        return false;
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code != 1) return;
        boolean granted = grants.length > 0;
        for (int grant : grants) granted &= grant == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            answer();
        } else {
            sendBroadcast(new android.content.Intent(this, DeclineCallReceiver.class).setData(getIntent().getData()));
            finish();
        }
    }

    private void answer() {
        if (started || !pending()) { finish(); return; }
        java.util.List<String> parts = getIntent().getData().getPathSegments();
        try {
            AccountItem account = AccountManager.getInstance().getAccount(AccountJid.from(parts.get(0)));
            if (account == null || account.getConnection() == null || !account.getConnection().isAuthenticated()) {
                finish(); return;
            }
            org.jxmpp.jid.FullJid caller = JidCreate.entityFullFrom(parts.get(1));
            UserJid contact = UserJid.from(caller.asBareJid());
            if (com.xabber.android.data.extension.omemo.OmemoSessions.getInstance().isRequired(
                    account.getAccount(), contact)) {
                sendBroadcast(new android.content.Intent(this, DeclineCallReceiver.class).setData(getIntent().getData()));
                android.widget.Toast.makeText(this, R.string.ng_call_encryption_message, android.widget.Toast.LENGTH_LONG).show();
                finish();
                return;
            }
            boolean video = getIntent().getBooleanExtra("video", false);
            CallScreen dialog = new CallScreen(this, video ? R.string.ng_incoming_video : R.string.ng_incoming_audio,
                    RosterManager.getInstance().getName(account.getAccount(), contact),
                    R.string.ng_call_connecting_media);
            dialog.monitorConnection(media);
            com.xabber.android.ui.dialog.CallControls controls = new com.xabber.android.ui.dialog.CallControls(dialog, this::finish, media::setMicrophoneMuted);
            dialog.setCanceledOnTouchOutside(false);
            dialog.setOnDismissListener(ignored -> controls.close());
            dialog.setOnCancelListener(ignored -> finish());
            com.xabber.android.ui.dialog.CallCameraControls camera = video
                    ? new com.xabber.android.ui.dialog.CallCameraControls() : null;
            if (camera != null) camera.prepare(dialog, media, controls);
            dialog.show();
            controls.activate(!video);
            callDialog = dialog;
            if (camera != null) camera.activate(dialog, media);
            started = true;
            org.jivesoftware.smack.XMPPConnection connection = account.getConnection();
            String sid = parts.get(2);
            org.jivesoftware.smack.StanzaListener ended = stanza -> runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                reason = null;
                finish();
            });
            connection.addSyncStanzaListener(ended, stanza -> {
                if (!(stanza instanceof org.jivesoftware.smack.packet.Message)
                        || ((org.jivesoftware.smack.packet.Message) stanza).getType() != org.jivesoftware.smack.packet.Message.Type.chat
                        || !caller.equals(stanza.getFrom()) || stanza.hasExtension("delay", "urn:xmpp:delay")
                        || stanza.hasExtension("x", "jabber:x:delay")) return false;
                org.jivesoftware.smack.packet.ExtensionElement end = stanza.getExtension("finish", JingleInvitation.NAMESPACE);
                if (end == null) end = stanza.getExtension("retract", JingleInvitation.NAMESPACE);
                return end instanceof org.jivesoftware.smack.packet.StandardExtensionElement
                        && sid.equals(((org.jivesoftware.smack.packet.StandardExtensionElement) end).getAttributeValue("id"));
            });
            removeListener = () -> connection.removeSyncStanzaListener(ended);
            getSystemService(NotificationManager.class).cancel(getIntent().getDataString(), 1);
            timer.postDelayed(() -> { reason = JingleReason.Timeout; finish(); }, 60000);
            media.start(this, connection, caller, sid, video, true,
                    () -> runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        timer.removeCallbacksAndMessages(null);
                        dialog.setStatus(R.string.ng_media_connected);
                    }), () -> runOnUiThread(() -> { reason = null; finish(); }),
                    () -> runOnUiThread(() -> {
                        reason = JingleReason.FailedTransport;
                        android.widget.Toast.makeText(this, R.string.ng_call_media_failed,
                                android.widget.Toast.LENGTH_SHORT).show();
                        finish();
                    }));
        } catch (XmppStringprepException | UserJid.UserJidCreateException invalid) { finish(); }
    }

    private CallScreen callDialog;

    @Override protected void onDestroy() {
        if (callDialog != null) callDialog.dismiss();
        timer.removeCallbacksAndMessages(null);
        removeListener.run();
        media.close(reason);
        super.onDestroy();
    }
}
