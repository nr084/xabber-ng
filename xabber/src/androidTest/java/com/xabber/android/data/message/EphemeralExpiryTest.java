package com.xabber.android.data.message;

import android.os.SystemClock;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.MessageItem;
import org.junit.Test;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.*;

public class EphemeralExpiryTest {
    @Test
    public void unreadMessageWaitsThenExpiresAfterReading() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        String id = UUID.randomUUID().toString();
        EphemeralMessages expiry = new EphemeralMessages();
        try (var realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
            assertFalse(realm.isClosed());
        }
        expiry.start();
        instrumentation.runOnMainSync(() -> {
            MessageItem message = new MessageItem(id);
            message.setIncoming(true);
            message.setRead(false);
            message.setSent(true);
            message.setText("Temporary content");
            message.setMarkupText("<strong>Temporary content</strong>");
            message.setOriginalStanza("<message><body>Temporary content</body></message>");
            message.setEphemeralSeconds(1);
            MessageDatabaseManager.getInstance().getRealmUiThread()
                    .executeTransaction(realm -> realm.copyToRealm(message));
        });
        try {
            SystemClock.sleep(1200);
            instrumentation.runOnMainSync(() -> {
                MessageItem saved = find(id);
                assertEquals(0, saved.getEphemeralDeadline());
                assertEquals("Temporary content", saved.getText());
                MessageDatabaseManager.getInstance().getRealmUiThread()
                        .executeTransaction(realm -> saved.setRead(true));
            });
            AtomicLong deadline = new AtomicLong();
            long timeout = SystemClock.elapsedRealtime() + 7000;
            do {
                instrumentation.runOnMainSync(() -> deadline.set(find(id).getEphemeralDeadline()));
                if (deadline.get() < 0) break;
                SystemClock.sleep(50);
            } while (SystemClock.elapsedRealtime() < timeout);
            instrumentation.runOnMainSync(() -> {
                MessageItem saved = find(id);
                assertTrue(saved.isRetracted());
                assertEquals(0, saved.getEphemeralSeconds());
                assertNull(saved.getMarkupText());
                assertNull(saved.getOriginalStanza());
                assertNotEquals("Temporary content", saved.getText());
            });
        } finally {
            instrumentation.runOnMainSync(() -> {
                expiry.stop();
                MessageDatabaseManager.getInstance().getRealmUiThread()
                        .executeTransaction(realm -> find(id).deleteFromRealm());
            });
        }
    }

    private MessageItem find(String id) {
        return MessageDatabaseManager.getInstance().getRealmUiThread().where(MessageItem.class)
                .equalTo(MessageItem.Fields.UNIQUE_ID, id).findFirst();
    }
}
