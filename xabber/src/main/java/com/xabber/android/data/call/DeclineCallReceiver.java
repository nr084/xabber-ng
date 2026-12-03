package com.xabber.android.data.call;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.service.notification.StatusBarNotification;
import com.xabber.android.data.Application;
import com.xabber.android.data.NetworkException;
import com.xabber.android.data.connection.StanzaSender;
import com.xabber.android.data.entity.AccountJid;
import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.stringprep.XmppStringprepException;
import java.util.List;

public final class DeclineCallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Uri uri = intent.getData();
        if (uri == null || !"xabber-call".equals(uri.getScheme()) || !"incoming".equals(uri.getAuthority())) return;
        List<String> parts = uri.getPathSegments();
        if (parts.size() != 3) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        for (StatusBarNotification notification : manager.getActiveNotifications()) {
            if (notification.getId() != 1 || !uri.toString().equals(notification.getTag())) continue;
            manager.cancel(notification.getTag(), notification.getId());
            PendingResult result = goAsync();
            Application.getInstance().runInBackgroundUserRequest(() -> {
                try {
                    StanzaSender.sendStanza(AccountJid.from(parts.get(0)),
                            JingleInvitation.reject(JidCreate.entityFullFrom(parts.get(1)), parts.get(2)));
                } catch (NetworkException | XmppStringprepException unavailable) {
                    // A stale invitation cannot be rejected on a later connection.
                } finally {
                    result.finish();
                }
            });
            return;
        }
    }
}
