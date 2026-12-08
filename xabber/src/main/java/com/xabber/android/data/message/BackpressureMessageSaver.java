package com.xabber.android.data.message;

import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.log.LogManager;

import org.greenrobot.eventbus.EventBus;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.util.PacketParserUtils;

import java.util.List;
import java.util.concurrent.TimeUnit;

import io.realm.Realm;
import rx.android.schedulers.AndroidSchedulers;
import rx.functions.Action1;
import rx.subjects.PublishSubject;


/** Groups messages to save. It is necessary to avoid
 * java.util.concurrent.RejectedExecutionException error,
 * which can occur if you frequently save messages one at a time in Realm.
 *
 * */
public class BackpressureMessageSaver {

    private static BackpressureMessageSaver instance;
    private PublishSubject<MessageItem> subject;

    public static BackpressureMessageSaver getInstance() {
        if (instance == null) instance = new BackpressureMessageSaver();
        return instance;
    }

    public void saveMessageItem(MessageItem messageItem) {
        subject.onNext(messageItem);
    }

    private BackpressureMessageSaver() {
        createSubject();
    }

    private void createSubject() {
        subject = PublishSubject.create();
        subject.buffer(500, TimeUnit.MILLISECONDS)
            .onBackpressureBuffer(50)
            .observeOn(AndroidSchedulers.mainThread())
            .subscribe(new Action1<List<MessageItem>>() {
                @Override
                public void call(final List<MessageItem> messageItems) {
                    if (messageItems == null || messageItems.isEmpty()) return;
                    try {
                        Realm realm = MessageDatabaseManager.getInstance().getRealmUiThread();
                        realm.executeTransactionAsync(new Realm.Transaction() {
                            @Override
                            public void execute(Realm realm) {
                                for (MessageItem item : messageItems) {
                                    if (!isEchoOfOwnMessage(realm, item) && !reconcileIncoming(realm, item)
                                            && !isDuplicateOutgoingAttachment(realm, item)
                                            && !isDuplicateRoomMessage(realm, item)) {
                                        realm.copyToRealm(item);
                                    }
                                }
                            }
                        }, new Realm.Transaction.OnSuccess() {
                            @Override
                            public void onSuccess() {
                                EventBus.getDefault().post(new NewMessageEvent());
                                                    }
                        });
                    } catch (Exception e) {
                        LogManager.exception(this, e);
                    }
                }
            }, new Action1<Throwable>() {
                @Override
                public void call(Throwable throwable) {
                    LogManager.exception(this, throwable);
                    LogManager.d(this, "Exception is thrown. Created new publish subject.");
                    createSubject();
                }
            });
    }

    private static boolean isDuplicateRoomMessage(Realm realm, MessageItem item) {
        if (!item.isFromMUC() || item.getAction() != null || item.getParentMessageId() != null
                || item.getOriginalFrom() == null) return false;
        String id = item.getStanzaId();
        String packet = item.getPacketId();
        if (id == null && packet == null) return false;
        var query = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, item.getAccount().toString())
                .equalTo(MessageItem.Fields.USER, item.getUser().toString())
                .equalTo(MessageItem.Fields.ORIGINAL_FROM, item.getOriginalFrom())
                .isNull(MessageItem.Fields.ACTION)
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID);
        if (id != null && packet != null) {
            query.beginGroup().equalTo(MessageItem.Fields.STANZA_ID, id)
                    .or().equalTo(MessageItem.Fields.PACKET_ID, packet).endGroup();
        } else if (id != null) {
            query.equalTo(MessageItem.Fields.STANZA_ID, id);
        } else {
            query.equalTo(MessageItem.Fields.PACKET_ID, packet);
        }
        return query.findFirst() != null;
    }

    private static boolean reconcileIncoming(Realm realm, MessageItem item) {
        if (!item.isIncoming() || item.isFromMUC() || item.getParentMessageId() != null
                || item.getPacketId() == null || item.getOriginalFrom() == null) return false;
        AbstractChat chat = MessageManager.getInstance().getChat(item.getAccount(), item.getUser());
        if (chat == null || chat.isPrivateMucChat() || chat.getType() != Message.Type.chat) return false;
        if (!item.isEncrypted() && !item.haveAttachments() && !item.haveForwardedMessages()
                && item.getOriginalStanza() != null && item.getOriginalStanza().contains(MessageCorrection.NAMESPACE)) {
            try {
                var stanza = PacketParserUtils.parseStanza(item.getOriginalStanza());
                Long delayedAt = item.getDelayTimestamp();
                if (stanza instanceof Message correction && MessageCorrection.applyToSavedIncoming(
                        realm, item.getAccount(), item.getUser(), correction,
                        item.getText(), item.getMarkupText(), delayedAt == null ? item.getTimestamp() : delayedAt)) {
                    return true;
                }
            } catch (org.jivesoftware.smack.xml.XmlPullParserException | java.io.IOException
                     | org.jivesoftware.smack.parsing.SmackParsingException malformed) {
                // Older saved stanzas may not have complete XML.
            }
        }
        return realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, item.getAccount().toString())
                .equalTo(MessageItem.Fields.USER, item.getUser().toString())
                .equalTo(MessageItem.Fields.INCOMING, true)
                .equalTo(MessageItem.Fields.ORIGINAL_FROM, item.getOriginalFrom())
                .equalTo(MessageItem.Fields.PACKET_ID, item.getPacketId())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .findFirst() != null;
    }

    private static boolean isDuplicateOutgoingAttachment(Realm realm, MessageItem item) {
        String stanzaId = item.getStanzaId();
        String packetId = item.getPacketId();
        if (item.isIncoming() || item.isFromMUC() || !item.haveAttachments()
                || item.getParentMessageId() != null
                || ((stanzaId == null || stanzaId.isEmpty()) && (packetId == null || packetId.isEmpty()))) {
            return false;
        }
        var query = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, item.getAccount().toString())
                .equalTo(MessageItem.Fields.USER, item.getUser().toString())
                .equalTo(MessageItem.Fields.INCOMING, false)
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .isNotEmpty(MessageItem.Fields.ATTACHMENTS);
        if (stanzaId != null && !stanzaId.isEmpty() && packetId != null && !packetId.isEmpty()) {
            query.beginGroup().equalTo(MessageItem.Fields.STANZA_ID, stanzaId)
                    .or().equalTo(MessageItem.Fields.PACKET_ID, packetId).endGroup();
        } else if (stanzaId != null && !stanzaId.isEmpty()) {
            query.equalTo(MessageItem.Fields.STANZA_ID, stanzaId);
        } else {
            query.equalTo(MessageItem.Fields.PACKET_ID, packetId);
        }
        return query.findFirst() != null;
    }

    private static boolean isEchoOfOwnMessage(Realm realm, MessageItem item) {
        if (!item.isIncoming() || item.getParentMessageId() != null || item.getStanzaId() == null
                || item.getStanzaId().isEmpty() || item.getOriginalFrom() == null
                || !item.getAccount().getFullJid().asBareJid().equals(item.getUser().getBareJid())) return false;
        return realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, item.getAccount().toString())
                .equalTo(MessageItem.Fields.USER, item.getUser().toString())
                .equalTo(MessageItem.Fields.ORIGINAL_FROM, item.getOriginalFrom())
                .equalTo(MessageItem.Fields.STANZA_ID, item.getStanzaId())
                .equalTo(MessageItem.Fields.INCOMING, false)
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .count() > 0;
    }
}
