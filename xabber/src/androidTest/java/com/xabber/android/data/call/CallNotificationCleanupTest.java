package com.xabber.android.data.call;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.net.Uri;
import android.service.notification.StatusBarNotification;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.R;
import com.xabber.android.data.entity.AccountJid;
import org.junit.Test;
import static org.junit.Assert.*;

public class CallNotificationCleanupTest {
    @Test public void cancelsOnlyCallsFromDisabledAccount() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        AccountJid account = AccountJid.from("alice@example.test/phone");
        String prefix = "xabber-call://incoming/" + Uri.encode(account.toString());
        String first = prefix + "/peer/first";
        String second = prefix + "/peer/second";
        String other = prefix + "2/peer/third";
        String channel = "call_cleanup_test";
        manager.createNotificationChannel(new NotificationChannel(channel, channel, NotificationManager.IMPORTANCE_LOW));
        Notification notice = new Notification.Builder(context,channel).setSmallIcon(R.drawable.ic_stat_online).build();
        try {
            for (String tag : new String[]{first, second, other}) manager.notify(tag,1,notice);
            assertTrue(has(manager,first) && has(manager,second) && has(manager,other));
            IncomingCallNotification.cancelForAccount(context,account);
            assertFalse(has(manager,first) || has(manager,second));
            assertTrue(has(manager,other));
        } finally {
            manager.deleteNotificationChannel(channel);
        }
    }

    private boolean has(NotificationManager manager,String tag) {
        for (StatusBarNotification notification : manager.getActiveNotifications())
            if (tag.equals(notification.getTag())) return true;
        return false;
    }
}
