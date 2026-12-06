package com.xabber.android.data.call;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.net.Uri;
import com.xabber.android.R;
import com.xabber.android.data.entity.AccountJid;
import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;

public final class IncomingCallNotification {
    private static final String CHANNEL = "incoming_calls";
    private IncomingCallNotification() {}

    public static boolean handle(Context context, AccountJid account, Message message, boolean allowIncoming) {
        return handle(context, account, message, allowIncoming, null);
    }

    static boolean handleArchived(Context context, AccountJid account, Message message, java.util.Date archivedAt) {
        return handle(context, account, message, true, archivedAt);
    }

    private static boolean handle(Context context, AccountJid account, Message message, boolean allowIncoming,
                                  java.util.Date archivedAt) {
        if (message.getType() != Message.Type.chat || message.getFrom() == null
                || !message.getFrom().isEntityFullJid()) return false;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        ExtensionElement end = message.getExtension("retract", JingleInvitation.NAMESPACE);
        if (end == null) end = message.getExtension("finish", JingleInvitation.NAMESPACE);
        if (end instanceof StandardExtensionElement) {
            String id = ((StandardExtensionElement)end).getAttributeValue("id");
            if (id != null) manager.cancel(tag(account, message, id), 1);
            return true;
        }
        JingleInvitation.Incoming call = JingleInvitation.incoming(message);
        if (call == null) return false;
        long now = System.currentTimeMillis();
        long remaining = archivedAt == null ? JingleInvitation.remainingRingTime(message, now)
                : JingleInvitation.remainingRingTime(archivedAt, now);
        if (remaining <= 0) return true;
        if (!allowIncoming || !manager.areNotificationsEnabled()) return true;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, context.getString(R.string.ng_call_channel),
                NotificationManager.IMPORTANCE_HIGH));
        if (manager.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) return true;
        String tag = tag(account, message, call.sessionId);
        if (archivedAt != null) {
            for (android.service.notification.StatusBarNotification note : manager.getActiveNotifications()) {
                if (note.getId() == 1 && tag.equals(note.getTag())) return true;
            }
        }
        android.content.Intent decline = new android.content.Intent(context, DeclineCallReceiver.class)
                .setData(Uri.parse(tag));
        android.app.PendingIntent action = android.app.PendingIntent.getBroadcast(context, 0, decline,
                android.app.PendingIntent.FLAG_IMMUTABLE);
        android.content.Intent accept = new android.content.Intent(context, IncomingCallActivity.class)
                .setData(Uri.parse(tag)).putExtra("video", call.video);
        android.app.PendingIntent answer = android.app.PendingIntent.getActivity(context, 0, accept,
                android.app.PendingIntent.FLAG_IMMUTABLE);
        int title = call.video ? R.string.ng_incoming_video : R.string.ng_incoming_audio;
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_online).setContentTitle(context.getString(title))
                .addAction(new Notification.Action.Builder(null, context.getString(R.string.ng_call_decline), action).build())
                .addAction(new Notification.Action.Builder(null, context.getString(R.string.ng_answer_call), answer).build())
                .setContentText(call.caller.asBareJid().toString()).setCategory(Notification.CATEGORY_CALL)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true).setTimeoutAfter(remaining).build();
        manager.notify(tag, 1, notification);
        try {
            com.xabber.android.data.connection.StanzaSender.sendStanza(account,
                    JingleInvitation.ringing(call.caller, call.sessionId));
        } catch (com.xabber.android.data.NetworkException disconnected) {
            manager.cancel(tag, 1);
        }
        return true;
    }

    public static void cancelForAccount(Context context, AccountJid account) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        String prefix = accountUri(account).build().toString() + "/";
        for (android.service.notification.StatusBarNotification note : manager.getActiveNotifications()) {
            if (note.getId() == 1 && note.getTag() != null && note.getTag().startsWith(prefix))
                manager.cancel(note.getTag(), note.getId());
        }
    }

    private static Uri.Builder accountUri(AccountJid account) {
        return new Uri.Builder().scheme("xabber-call").authority("incoming").appendPath(account.toString());
    }

    private static String tag(AccountJid account, Message message, String id) {
        return accountUri(account).appendPath(message.getFrom().toString()).appendPath(id).build().toString();
    }
}
