package com.xabber.android.data.message;

import android.os.Handler;
import android.os.Looper;
import com.xabber.android.data.Application;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.MessageItem;
import io.realm.Realm;
import io.realm.RealmResults;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;

public final class EphemeralMessages {
    private static final String NAMESPACE = "urn:xmpp:ephemeral:0";
    private static final String ELEMENT = "ephemeral";
    private static final long MAX_TIMER = 0xffff_ffffL;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable sweep = this::expireMessages;
    private RealmResults<MessageItem> eligible;

    static void addTimer(Message message, long seconds) {
        message.addExtension(StandardExtensionElement.builder(ELEMENT, NAMESPACE)
                .addAttribute("timer", Long.toString(seconds)).build());
    }

    public static long readTimer(Message message) {
        if (message.getType() != Message.Type.chat || message.getBody() == null) return 0;
        if (!(message.getExtension(ELEMENT, NAMESPACE) instanceof StandardExtensionElement timer)) return 0;
        String value = timer.getAttributeValue("timer");
        if (value == null) return 0;
        try {
            long seconds = Long.parseLong(value);
            return seconds > 0 && seconds <= MAX_TIMER ? seconds : 0;
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    void start() {
        handler.post(() -> {
            if (Application.getInstance().isClosing()) return;
            eligible = database().where(MessageItem.class).greaterThan("ephemeralSeconds", 0L)
                    .beginGroup()
                    .equalTo(MessageItem.Fields.INCOMING, true).equalTo(MessageItem.Fields.READ, true)
                    .or()
                    .equalTo(MessageItem.Fields.INCOMING, false).equalTo(MessageItem.Fields.SENT, true)
                    .endGroup().findAll();
            eligible.addChangeListener(results -> schedule(0));
            expireMessages();
        });
    }

    void stop() {
        handler.removeCallbacksAndMessages(null);
        if (eligible != null && eligible.isValid()) eligible.removeAllChangeListeners();
        eligible = null;
    }

    private void expireMessages() {
        if (Application.getInstance().isClosing() || eligible == null || !eligible.isValid()) return;
        long now = System.currentTimeMillis();
        if (eligible.stream().anyMatch(message -> message.getEphemeralDeadline() <= now)) {
            database().executeTransaction(realm -> {
                for (MessageItem message : eligible.createSnapshot()) {
                    if (message.getEphemeralDeadline() == 0) {
                        message.setEphemeralDeadline(now + message.getEphemeralSeconds() * 1000);
                    } else if (message.getEphemeralDeadline() <= now) {
                        message.expireEphemeralText();
                    }
                }
            });
        }
        eligible.stream().mapToLong(MessageItem::getEphemeralDeadline).min()
                .ifPresent(deadline -> schedule(Math.min(60_000, Math.max(0, deadline - now))));
    }

    private void schedule(long delay) {
        handler.removeCallbacks(sweep);
        handler.postDelayed(sweep, delay);
    }

    private Realm database() {
        return MessageDatabaseManager.getInstance().getRealmUiThread();
    }
}
