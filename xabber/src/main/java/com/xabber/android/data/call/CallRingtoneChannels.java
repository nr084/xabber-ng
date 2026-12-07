package com.xabber.android.data.call;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import com.xabber.android.R;

import java.util.Objects;
import java.util.UUID;

public final class CallRingtoneChannels {
    public static final Uri SYSTEM_RINGTONE = Settings.System.DEFAULT_RINGTONE_URI;
    private static final String LEGACY_CHANNEL = "incoming_calls";

    private CallRingtoneChannels() {}

    public static synchronized NotificationChannel get(Context context, boolean video) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        String key = key(video);
        String id = preferences(context).getString(key, key);
        NotificationChannel current = manager.getNotificationChannel(id);
        if (current != null) return current;

        NotificationChannel legacy = manager.getNotificationChannel(LEGACY_CHANNEL);
        boolean keepLegacySound = legacy != null && (Build.VERSION.SDK_INT >= 30
                ? legacy.hasUserSetSound()
                : !Settings.System.DEFAULT_NOTIFICATION_URI.equals(legacy.getSound()));
        Uri sound = keepLegacySound ? legacy.getSound() : SYSTEM_RINGTONE;
        manager.createNotificationChannel(create(context, video, id, legacy, sound));
        return manager.getNotificationChannel(id);
    }

    public static synchronized void set(Context context, boolean video, Uri sound) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel previous = get(context, video);
        if (Objects.equals(previous.getSound(), sound)) return;

        // Android leaves an existing channel's sound under system settings control.
        String id = key(video) + "_" + UUID.randomUUID();
        manager.createNotificationChannel(create(context, video, id, previous, sound));
        preferences(context).edit().putString(key(video), id).apply();
        manager.deleteNotificationChannel(previous.getId());
    }

    private static NotificationChannel create(Context context, boolean video, String id,
                                              NotificationChannel previous, Uri sound) {
        NotificationChannel channel = new NotificationChannel(id,
                context.getString(video ? R.string.ng_video_call_ringtone : R.string.ng_audio_call_ringtone),
                previous == null ? NotificationManager.IMPORTANCE_HIGH : previous.getImportance());
        if (previous != null) {
            channel.setVibrationPattern(previous.getVibrationPattern());
            channel.enableVibration(previous.shouldVibrate());
            channel.enableLights(previous.shouldShowLights());
            channel.setLightColor(previous.getLightColor());
            channel.setShowBadge(previous.canShowBadge());
            channel.setLockscreenVisibility(previous.getLockscreenVisibility());
        }
        channel.setSound(sound, new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        return channel;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("call_ringtone_channels", Context.MODE_PRIVATE);
    }

    private static String key(boolean video) {
        return video ? "incoming_video_calls" : "incoming_audio_calls";
    }
}
