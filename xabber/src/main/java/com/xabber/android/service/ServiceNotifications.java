package com.xabber.android.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.xabber.android.R;
import com.xabber.android.data.notification.NotificationChannelUtils;
import com.xabber.android.ui.activity.ContactListActivity;

/** Foreground notifications that can be built before application/account initialization. */
final class ServiceNotifications {
    private static final String TRANSFER_CHANNEL = "xabber_ng_transfers";

    private ServiceNotifications() { }

    static void startConnectionForeground(Service service) {
        String channelId = NotificationChannelUtils.PERSISTENT_CONNECTION_CHANNEL_ID;
        createChannel(service, channelId, service.getString(R.string.channel_persistent_connection_title));
        Notification notification = notification(service, channelId,
                service.getString(R.string.ng_connecting_notification));
        if (Build.VERSION.SDK_INT >= 34) {
            service.startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            service.startForeground(1, notification);
        }
    }

    static void startTransferForeground(Service service, int id) {
        createChannel(service, TRANSFER_CHANNEL, service.getString(R.string.ng_transfer_channel));
        Notification notification = notification(service, TRANSFER_CHANNEL,
                service.getString(R.string.ng_transfer_notification));
        if (Build.VERSION.SDK_INT >= 29) {
            service.startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            service.startForeground(id, notification);
        }
    }

    private static void createChannel(Service service, String id, String name) {
        NotificationManager manager = service.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
    }

    private static Notification notification(Service service, String channel, String description) {
        Intent open = new Intent(service, ContactListActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(service, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(service, channel)
                .setSmallIcon(R.drawable.ic_stat_online)
                .setContentTitle(service.getString(R.string.application_title_full))
                .setContentText(description)
                .setContentIntent(content)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }
}
