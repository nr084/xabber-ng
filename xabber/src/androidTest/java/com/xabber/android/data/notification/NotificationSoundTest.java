package com.xabber.android.data.notification;

import android.app.NotificationManager;
import android.provider.Settings;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import static org.junit.Assert.*;

public class NotificationSoundTest {
    @Test
    public void explicitSoundAndSilenceReachAndroidChannel() {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var manager = context.getSystemService(NotificationManager.class);
        var type = NotificationChannelUtils.ChannelType.attention;
        var previous = NotificationChannelUtils.getMessageChannel(manager, type);
        try {
            NotificationChannelUtils.applyMessageSound(manager, type, Settings.System.DEFAULT_RINGTONE_URI);
            assertEquals(Settings.System.DEFAULT_RINGTONE_URI,
                    NotificationChannelUtils.getMessageChannel(manager, type).getSound());
            NotificationChannelUtils.applyMessageSound(manager, type, null);
            assertNull(NotificationChannelUtils.getMessageChannel(manager, type).getSound());
            NotificationChannelUtils.updateMessageChannel(manager, type, null, new long[]{0, 50}, null);
            assertNull(NotificationChannelUtils.getMessageChannel(manager, type).getSound());
        } finally {
            NotificationChannelUtils.applyMessageSound(manager, type,
                    previous == null ? Settings.System.DEFAULT_NOTIFICATION_URI : previous.getSound());
        }
    }
}
