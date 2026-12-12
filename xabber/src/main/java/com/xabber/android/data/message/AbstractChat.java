/**
 * Copyright (c) 2013, Redsolution LTD. All rights reserved.
 *
 * This file is part of Xabber project; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License, Version 3.
 *
 * Xabber is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License,
 * along with this program. If not, see http://www.gnu.org/licenses/.
 */
package com.xabber.android.data.message;

import com.xabber.android.data.extension.omemo.OmemoSessions;

import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.xabber.android.data.Application;
import com.xabber.android.data.NetworkException;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.connection.StanzaSender;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.database.messagerealm.ForwardId;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.BaseEntity;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.carbons.CarbonManager;
import com.xabber.android.data.extension.chat_markers.BackpressureMessageReader;
import com.xabber.android.data.extension.cs.ChatStateManager;
import com.xabber.android.data.extension.file.FileManager;
import com.xabber.android.data.extension.file.UriUtils;
import com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager;
import com.xabber.android.data.extension.muc.MUCManager;
import com.xabber.android.data.extension.otr.OTRManager;
import com.xabber.android.data.extension.references.ReferenceElement;
import com.xabber.android.data.extension.references.ReferencesManager;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.message.chat.ChatManager;
import com.xabber.android.data.notification.MessageNotificationManager;
import com.xabber.android.data.notification.NotificationManager;
import com.xabber.android.data.roster.RosterCacheManager;
import com.xabber.android.utils.Utils;
import org.jivesoftware.smackx.sid.element.OriginIdElement;
import com.xabber.xmpp.sid.UniqStanzaHelper;

import org.greenrobot.eventbus.EventBus;
import org.jivesoftware.smack.SmackException;
import org.jivesoftware.smack.StanzaListener;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.StandardExtensionElement;
import org.jivesoftware.smack.packet.Message.Type;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smack.util.StringUtils;
import org.jivesoftware.smackx.delay.packet.DelayInformation;
import org.jivesoftware.smackx.forward.packet.Forwarded;
import org.jxmpp.jid.Jid;
import org.jxmpp.jid.parts.Resourcepart;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import io.realm.Realm;
import io.realm.RealmChangeListener;
import io.realm.RealmList;
import io.realm.RealmQuery;
import io.realm.RealmResults;
import io.realm.Sort;

/**
 * Chat instance.
 *
 * @author alexander.ivanov
 */
public abstract class AbstractChat extends BaseEntity implements RealmChangeListener<RealmResults<MessageItem>> {

    /**
     * Number of messages from history to be shown for context purpose.
     */
    public static final int PRELOADED_MESSAGES = 50;

    /**
     * Whether chat is open and should be displayed as active chat.
     */
    protected boolean active;
    /**
     * Whether changes in status should be record.
     */
    private boolean trackStatus;
    /**
     * Whether user never received notifications from this chat.
     */
    private boolean firstNotification;

    /**
     * Current thread id.
     */
    private String threadId;

    private int lastPosition;
    private boolean archived;
    protected NotificationState notificationState;

    private Set<String> waitToMarkAsRead = new HashSet<>();

    private boolean isPrivateMucChat;
    private boolean isPrivateMucChatAccepted;

    private boolean isRemotePreviousHistoryCompletelyLoaded = false;

    private Date lastSyncedTime;
    private MessageItem lastMessage;
    private RealmResults<MessageItem> messages;
    private String lastMessageId = null;
    private boolean historyIsFull = false;
    private boolean historyRequestedAtStart = false;
    private final SerialExecutor sendQueue = new SerialExecutor(
            command -> Application.getInstance().runInBackgroundUserRequest(command));
    protected boolean isGroupchat = false;

    protected AbstractChat(@NonNull final AccountJid account, @NonNull final UserJid user, boolean isPrivateMucChat) {
        super(account, isPrivateMucChat ? user : user.getBareUserJid());
        threadId = StringUtils.randomString(12);
        active = false;
        trackStatus = false;
        firstNotification = true;
        this.isPrivateMucChat = isPrivateMucChat;
        isPrivateMucChatAccepted = false;
        notificationState = new NotificationState(NotificationState.NotificationMode.bydefault, 0);

        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                getMessages();
            }
        });
    }

    public boolean isRemotePreviousHistoryCompletelyLoaded() {
        return isRemotePreviousHistoryCompletelyLoaded;
    }

    public void setRemotePreviousHistoryCompletelyLoaded(boolean remotePreviousHistoryCompletelyLoaded) {
        isRemotePreviousHistoryCompletelyLoaded = remotePreviousHistoryCompletelyLoaded;
    }

    public Date getLastSyncedTime() {
        return lastSyncedTime;
    }

    public void setLastSyncedTime(Date lastSyncedTime) {
        this.lastSyncedTime = lastSyncedTime;
    }


    public boolean isActive() {
        if (isPrivateMucChat && !isPrivateMucChatAccepted) {
            return false;
        }

        return active;
    }

    public void openChat() {
        active = true;
        trackStatus = true;
    }

    void closeChat() {
        active = false;
        firstNotification = true;
    }

    private String getAccountString() {
        return account.toString();
    }

    private String getUserString() {
        return user.toString();
    }

    public RealmResults<MessageItem> getMessages() {
        if (messages == null) {
            messages = MessageDatabaseManager.getChatMessages(
                    MessageDatabaseManager.getInstance().getRealmUiThread(),
                    account,
                    user);
            updateLastMessage();

            messages.addChangeListener(this);
        }

        return messages;
    }

    boolean isStatusTrackingEnabled() {
        return trackStatus;
    }

    /**
     * @return Target address for sending message.
     */
    @NonNull
    public abstract Jid getTo();

    /**
     * @return Message type to be assigned.
     */
    public abstract Type getType();

    /**
     * @return Whether user never received notifications from this chat. And
     * mark as received.
     */
    public boolean getFirstNotification() {
        boolean result = firstNotification;
        firstNotification = false;
        return result;
    }

    /**
     * @return Whether user should be notified about incoming messages in chat.
     */
    public boolean notifyAboutMessage() {
        if (notificationState.getMode().equals(NotificationState.NotificationMode.bydefault))
            return SettingsManager.eventsOnChat();
        if (notificationState.getMode().equals(NotificationState.NotificationMode.enabled))
            return true;
        else return false;
    }

    public void enableNotificationsIfNeed() {
        int currentTime = (int) (System.currentTimeMillis() / 1000L);
        NotificationState.NotificationMode mode = notificationState.getMode();

        if ((mode.equals(NotificationState.NotificationMode.snooze15m)
                && currentTime > notificationState.getTimestamp() + TimeUnit.MINUTES.toSeconds(15))
            || (mode.equals(NotificationState.NotificationMode.snooze1h)
                && currentTime > notificationState.getTimestamp() + TimeUnit.HOURS.toSeconds(1))
            || (mode.equals(NotificationState.NotificationMode.snooze2h)
                && currentTime > notificationState.getTimestamp() + TimeUnit.HOURS.toSeconds(2))
            || (mode.equals(NotificationState.NotificationMode.snooze1d)
                && currentTime > notificationState.getTimestamp() + TimeUnit.DAYS.toSeconds(1))) {

            setNotificationStateOrDefault(new NotificationState(
                    NotificationState.NotificationMode.enabled, 0), true);
        }
    }

    abstract protected MessageItem createNewMessageItem(String text);

    /**
     * Creates new action.
     * @param resource can be <code>null</code>.
     * @param text     can be <code>null</code>.
     */
    public void newAction(Resourcepart resource, String text, ChatAction action, boolean fromMUC) {
        createAndSaveNewMessage(true, UUID.randomUUID().toString(), resource, text, null,
                action, null, null, true, false, false, false,
                null, null, null, null, null,
                fromMUC, false, null);
    }

    /**
     * Creates new message.
     * <p/>
     * Any parameter can be <code>null</code> (except boolean values).
     *
     * @param resource       Contact's resource or nick in conference.
     * @param text           message.
     * @param action         Informational message.
     * @param delayTimestamp Time when incoming message was sent or outgoing was created.
     * @param incoming       Incoming message.
     * @param notify         Notify user about this message when appropriated.
     * @param encrypted      Whether encrypted message in OTR chat was received.
     * @param offline        Whether message was received from server side offline storage.
     * @return
     */
    protected void createAndSaveNewMessage(boolean ui, String uid, Resourcepart resource, String text,
                   String markupText, final ChatAction action, final Date timestamp,
                   final Date delayTimestamp, final boolean incoming, boolean notify,
                   final boolean encrypted, final boolean offline, final String stanzaId,
                   final String originalStanza, final String parentMessageId, final String originalFrom,
                   final RealmList<ForwardId> forwardIds, boolean fromMUC, boolean fromMAM, String groupchatUserId) {

        final MessageItem messageItem = createMessageItem(uid, resource, text, markupText, action,
                timestamp, delayTimestamp, incoming, notify, encrypted, offline, stanzaId, null,
                originalStanza, parentMessageId, originalFrom, forwardIds, fromMUC, fromMAM, groupchatUserId);

        saveMessageItem(ui, messageItem);
        //EventBus.getDefault().post(new NewMessageEvent());
    }

    protected void createAndSaveFileMessage(boolean ui, String uid, Resourcepart resource, String text,
                    String markupText, final ChatAction action, final Date timestamp,
                    final Date delayTimestamp, final boolean incoming, boolean notify,
                    final boolean encrypted, final boolean offline, final String stanzaId,
                    RealmList<Attachment> attachments, final String originalStanza,
                    final String parentMessageId, final String originalFrom, boolean fromMUC,
                    boolean fromMAM, String groupchatUserId) {

        final MessageItem messageItem = createMessageItem(uid, resource, text, markupText, action,
                timestamp, delayTimestamp, incoming, notify, encrypted, offline, stanzaId, attachments,
                originalStanza, parentMessageId, originalFrom, null, fromMUC, fromMAM, groupchatUserId);

        saveMessageItem(ui, messageItem);
        //EventBus.getDefault().post(new NewMessageEvent());
    }

    public void saveMessageItem(boolean ui, final MessageItem messageItem) {
        if (ui) BackpressureMessageSaver.getInstance().saveMessageItem(messageItem);
        else {
            final long startTime = System.currentTimeMillis();
            Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm();
            realm.executeTransactionAsync(new Realm.Transaction() {
                @Override
                public void execute(Realm realm) {
                    realm.copyToRealm(messageItem);
                    LogManager.d("REALM", Thread.currentThread().getName()
                            + " save message item: " + (System.currentTimeMillis() - startTime));
                    EventBus.getDefault().post(new NewMessageEvent());
                }
            });
        }
    }

    protected MessageItem createMessageItem(Resourcepart resource, String text,
                        String markupText, ChatAction action,
                        Date delayTimestamp, boolean incoming, boolean notify, boolean encrypted,
                        boolean offline, String stanzaId, RealmList<Attachment> attachments,
                        String originalStanza, String parentMessageId, String originalFrom,
                        RealmList<ForwardId> forwardIds, boolean fromMUC) {

        return createMessageItem(UUID.randomUUID().toString(), resource,  text,  markupText, action,
                null, delayTimestamp,  incoming,  notify,  encrypted, offline,  stanzaId, attachments,
                 originalStanza,  parentMessageId,  originalFrom, forwardIds, fromMUC, false, null);
    }

    protected MessageItem createMessageItem(String uid, Resourcepart resource, String text,
                        String markupText, ChatAction action, Date timestamp,
                        Date delayTimestamp, boolean incoming, boolean notify, boolean encrypted,
                        boolean offline, String stanzaId, RealmList<Attachment> attachments,
                        String originalStanza, String parentMessageId, String originalFrom,
                        RealmList<ForwardId> forwardIds, boolean fromMUC, boolean fromMAM, String groupchatUserId) {

        final boolean visible = MessageManager.getInstance().isVisibleChat(this);
        boolean read = !incoming;
        boolean send = incoming;
        if (action == null && text == null) {
            throw new IllegalArgumentException();
        }
        if (text == null) {
            text = " ";
        }
        if (action != null) {
            read = true;
            send = true;
        }

        if (timestamp == null) timestamp = new Date();

        if (text.trim().isEmpty() && (forwardIds == null || forwardIds.isEmpty())
            && (attachments == null || attachments.isEmpty())) {
            notify = false;
        }

        if (notify || !incoming) {
            openChat();
        }
        if (!incoming) {
            notify = false;
        }

        if (isPrivateMucChat) {
            if (!isPrivateMucChatAccepted) {
                notify = false;
            }
        }

        MessageItem messageItem = new MessageItem(uid);

        messageItem.setAccount(account);
        messageItem.setUser(user);

        if (resource == null) {
            messageItem.setResource(Resourcepart.EMPTY);
        } else {
            messageItem.setResource(resource);
        }

        if (action != null) {
            messageItem.setAction(action.toString());
        }
        messageItem.setText(text);
        if (markupText != null) messageItem.setMarkupText(markupText);
        messageItem.setTimestamp(timestamp.getTime());
        if (delayTimestamp != null) {
            messageItem.setDelayTimestamp(delayTimestamp.getTime());
        }
        messageItem.setIncoming(incoming);
        messageItem.setRead(fromMAM || read);
        messageItem.setSent(send);
        messageItem.setEncrypted(encrypted);
        if (!incoming && action == null && getType() == Message.Type.chat && !isPrivateMucChat && !isGroupchat) {
            var policy = OmemoSessions.getInstance().outgoingProtocol(account, user);
            if (policy.requiresEncryption()) messageItem.setAccountEncryptionPolicy(policy.name());
            messageItem.setOmemoRequired(OmemoSessions.getInstance().isRequired(account, user));
        }
        messageItem.setOffline(offline);
        messageItem.setFromMUC(fromMUC);
        messageItem.setStanzaId(stanzaId);
        if (attachments != null) messageItem.setAttachments(attachments);
        FileManager.processFileMessage(messageItem);

        // forwarding
        if (forwardIds != null) messageItem.setForwardedIds(forwardIds);
        messageItem.setOriginalStanza(originalStanza);
        if (originalStanza != null) {
            try {
                Stanza original = org.jivesoftware.smack.util.PacketParserUtils.parseStanza(originalStanza);
                messageItem.setPacketId(original.getStanzaId());
                if (original instanceof Message packet) messageItem.setSticker(StickerMessage.isSticker(packet));
                if (!encrypted && !isPrivateMucChat && !isGroupchat && original instanceof Message packet
                        && !messageItem.haveAttachments() && !messageItem.haveForwardedMessages()) {
                    messageItem.setEphemeralSeconds(EphemeralMessages.readTimer(packet));
                    if (messageItem.getEphemeralSeconds() > 0) messageItem.setRead(read);
                }
            } catch (Exception ignored) { /* Legacy history can contain incomplete XML. */ }
        }
        messageItem.setOriginalFrom(originalFrom);
        messageItem.setParentMessageId(parentMessageId);

        // groupchat
        if (groupchatUserId != null) messageItem.setGroupchatUserId(groupchatUserId);

        // notification
        enableNotificationsIfNeed();
        if (notify && notifyAboutMessage() && !visible)
            NotificationManager.getInstance().onMessageNotification(messageItem);

        // remove notifications if get outgoing message with 2 sec delay
        if (!incoming) MessageNotificationManager.getInstance().removeChatWithTimer(account, user);

        // when getting new message, unarchive chat if chat not muted
        if (this.notifyAboutMessage())
            this.archived = false;

        // update last id in chat
        messageItem.setPreviousId(getLastMessageId());
        String id = messageItem.getArchivedId();
        if (id == null) id = messageItem.getStanzaId();
        setLastMessageId(id);

        return messageItem;
    }

    public String newFileMessage(final List<File> files, final List<Uri> uris) {
        return newFileMessage(files, uris, false);
    }

    public String newFileMessage(final List<File> files, final List<Uri> uris, boolean protectedUpload) {
        return newFileMessage(files, uris, protectedUpload, null);
    }

    public String newFileMessage(final List<File> files, final List<Uri> uris, boolean protectedUpload,
                                 AttachmentReply reply) {
        return newFileMessage(files, uris, protectedUpload, reply, null);
    }

    public String newFileMessage(final List<File> files, final List<Uri> uris, boolean protectedUpload,
                                 AttachmentReply reply, String stickerDescription) {
        final boolean requireOmemo = protectedUpload || OmemoSessions.getInstance().isRequired(account,user);
        Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm();
        final String messageId = UUID.randomUUID().toString();

        realm.executeTransaction(new Realm.Transaction() {
            @Override
            public void execute(Realm realm) {
                RealmList<Attachment> attachments;
                if (files != null) attachments = attachmentsFromFiles(files);
                else attachments = attachmentsFromUris(uris);

                MessageItem messageItem = new MessageItem(messageId);
                messageItem.setAccount(account);
                messageItem.setUser(user);
                messageItem.setText(reply == null || reply.caption() == null ? "" : reply.caption());
                if (stickerDescription != null) {
                    messageItem.setSticker(true);
                    messageItem.setText(stickerDescription);
                }
                if (reply != null) {
                    messageItem.setReplyId(reply.id());
                    messageItem.setReplyTo(reply.to());
                }
                messageItem.setOmemoRequired(requireOmemo);
                if (getType() == Message.Type.chat && !isPrivateMucChat && !isGroupchat) {
                    var policy = OmemoSessions.getInstance().outgoingProtocol(account, user);
                    if (policy.requiresEncryption()) messageItem.setAccountEncryptionPolicy(policy.name());
                }
                messageItem.setAttachments(attachments);
                messageItem.setTimestamp(System.currentTimeMillis());
                messageItem.setRead(true);
                messageItem.setSent(false);
                messageItem.setError(false);
                messageItem.setIncoming(false);
                messageItem.setInProgress(true);
                messageItem.setStanzaId(UUID.randomUUID().toString());
                realm.copyToRealm(messageItem);
            }
        });

        realm.close();
        return messageId;
    }

    public RealmList<Attachment> attachmentsFromFiles(List<File> files) {
        RealmList<Attachment> attachments = new RealmList<>();
        for (File file : files) {
            Attachment attachment = new Attachment();
            attachment.setFilePath(file.getPath());
            attachment.setFileSize(file.length());
            attachment.setTitle(file.getName());
            attachment.setIsImage(FileManager.fileIsImage(file));
            attachment.setMimeType(HttpFileUploadManager.getMimeType(file.getPath()));
            attachment.setDuration((long) 0);

            if (attachment.isImage()) {
                HttpFileUploadManager.ImageSize imageSize =
                        HttpFileUploadManager.getImageSizes(file.getPath());
                attachment.setImageHeight(imageSize.getHeight());
                attachment.setImageWidth(imageSize.getWidth());
            }
            attachments.add(attachment);
        }
        return attachments;
    }

    public RealmList<Attachment> attachmentsFromUris(List<Uri> uris) {
        RealmList<Attachment> attachments = new RealmList<>();
        for (Uri uri : uris) {
            Attachment attachment = new Attachment();
            attachment.setTitle(UriUtils.getFullFileName(uri));
            attachment.setIsImage(UriUtils.uriIsImage(uri));
            attachment.setMimeType(UriUtils.getMimeType(uri));
            attachment.setDuration((long) 0);
            attachments.add(attachment);
        }
        return attachments;
    }

    /**
     * @return Whether chat accepts packets from specified user.
     */
    private boolean accept(UserJid jid) {
        return this.user.equals(jid);
    }

    @Nullable
    public synchronized MessageItem getLastMessage() {
        return lastMessage;
    }

    public void setLastMessage(MessageItem lastMessage) {
        this.lastMessage = lastMessage;
    }

    private void updateLastMessage() {
        Realm realm = MessageDatabaseManager.getInstance().getRealmUiThread();
        lastMessage = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .isNotNull(MessageItem.Fields.TEXT)
                .isNull(MessageItem.Fields.ACTION)
                .or()
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .isNotNull(MessageItem.Fields.TEXT)
                .equalTo(MessageItem.Fields.ACTION, ChatAction.available.toString())
                .sort(MessageItem.Fields.TIMESTAMP, Sort.ASCENDING).findAll().last(null);
    }

    /**
     * @return Time of last message in chat. Can be <code>null</code>.
     */
    public Date getLastTime() {
        MessageItem lastMessage = getLastMessage();
        if (lastMessage != null) {
            return new Date(lastMessage.getTimestamp());
        } else {
            return null;
        }
    }

    public Message createMessagePacket(String body, String stanzaId) {
        Message message = createMessagePacket(body);
        if (stanzaId != null) message.setStanzaId(stanzaId);
        return message;
    }

    /**
     * @return New message packet to be sent.
     */
    public Message createMessagePacket(String body) {
        Message message = new Message();
        message.setTo(getTo());
        message.setType(getType());
        message.setBody(body);
        message.setThread(threadId);
        return message;
    }

    /**
     * Send stanza with data-references.
     */
    public Message createFileMessagePacket(String stanzaId, RealmList<Attachment> attachments, String body) {

        Message message = new Message();
        message.setTo(getTo());
        message.setType(getType());
        message.setThread(threadId);
        if (stanzaId != null) message.setStanzaId(stanzaId);

        final String sharing = "urn:xmpp:sfs:0";
        StringBuilder builder = new StringBuilder(body == null ? "" : body);
        int captionLength = builder.codePointCount(0, builder.length());
        for (Attachment attachment : attachments) {
            if (builder.length() > 0) builder.append('\n');
            builder.append(attachment.getFileUrl());
            StandardExtensionElement.Builder file = StandardExtensionElement.builder("file", "urn:xmpp:file:metadata:0");
            if (attachment.getMimeType() != null) file.addElement("media-type", attachment.getMimeType());
            if (attachment.getTitle() != null) file.addElement("name", attachment.getTitle());
            if (attachment.getFileSize() != null) file.addElement("size", attachment.getFileSize().toString());
            if (attachment.getImageWidth() != null) file.addElement("width", attachment.getImageWidth().toString());
            if (attachment.getImageHeight() != null) file.addElement("height", attachment.getImageHeight().toString());
            StandardExtensionElement source = StandardExtensionElement.builder("url-data", "http://jabber.org/protocol/url-data")
                    .addAttribute("target", attachment.getFileUrl()).build();
            message.addExtension(StandardExtensionElement.builder("file-sharing", sharing)
                    .addElement(file.build())
                    .addElement(StandardExtensionElement.builder("sources", sharing).addElement(source).build()).build());
            message.addExtension(StandardExtensionElement.builder("x", HttpFileUploadManager.OOB_NAMESPACE)
                    .addElement("url", attachment.getFileUrl()).build());
        }

        if (!attachments.isEmpty()) {
            String fallback = "urn:xmpp:fallback:0";
            StandardExtensionElement.Builder range = StandardExtensionElement.builder("body", fallback);
            if (captionLength > 0) {
                range.addAttribute("start", Integer.toString(captionLength));
                range.addAttribute("end", Integer.toString(builder.codePointCount(0, builder.length())));
            }
            message.addExtension(StandardExtensionElement.builder("fallback", fallback)
                    .addAttribute("for", sharing).addElement(range.build()).build());
        }
        message.setBody(builder);
        return message;
    }

    private int getSizeOfEncodedChars(String str) {
        return Utils.xmlEncode(str).toCharArray().length;
    }

    /**
     * Prepare text to be send.
     *
     * @return <code>null</code> if text shouldn't be send.
     */
    protected String prepareText(String text) {
        return text;
    }


    public boolean canEditMessage(MessageItem item) {
        return isEditableText(item) && item.getUniqueId().equals(lastOutgoing(
                MessageDatabaseManager.getInstance().getRealmUiThread()));
    }

    public boolean canRetractMessage(MessageItem item) {
        return isEditableText(item) && item.getReplyId() == null;
    }

    public void retractMessage(String id, java.util.function.Consumer<Boolean> done) {
        sendQueue.execute(() -> {
            boolean sent = false;
            try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                MessageItem item = realm.where(MessageItem.class)
                        .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                        .equalTo(MessageItem.Fields.USER, user.toString())
                        .equalTo(MessageItem.Fields.UNIQUE_ID, id).findFirst();
                if (canRetractMessage(item)) {
                    Message original = org.jivesoftware.smack.util.PacketParserUtils.parseStanza(item.getOriginalStanza());
                    var accountItem = com.xabber.android.data.account.AccountManager.getInstance().getAccount(account);
                    var connection = accountItem == null ? null : accountItem.getConnection();
                    if (connection != null && connection.isAuthenticated() && original.getFrom() != null
                            && connection.getUser().asBareJid().equals(original.getFrom().asBareJid())) {
                        StanzaSender.sendStanza(connection, MessageRetraction.build(original));
                        realm.executeTransaction(db -> item.retractText());
                        sent = true;
                        EventBus.getDefault().post(new MessageUpdateEvent(account, user));
                    }
                }
            } catch (Exception failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            }
            boolean result = sent;
            Application.getInstance().runOnUiThread(() -> done.accept(result));
        });
    }

    private boolean isEditableText(MessageItem item) {
        return item != null && getType() == Message.Type.chat && !isPrivateMucChat && !isGroupchat
                && !item.isIncoming() && item.isSent() && !item.isEncrypted() && !item.isOmemoRequired()
                && !item.haveAttachments() && !item.haveForwardedMessages() && !item.isRetracted()
                && item.getEphemeralSeconds() == 0
                && item.getOriginalStanza() != null
                && !OmemoSessions.getInstance().isRequired(account, user)
                && SettingsManager.securityOtrMode(account) != SettingsManager.SecurityOtrMode.required
                && OTRManager.getInstance().getSecurityLevel(account, user)
                == com.xabber.android.data.extension.otr.SecurityLevel.plain;
    }

    private String lastOutgoing(Realm realm) {
        MessageItem latest = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .equalTo(MessageItem.Fields.INCOMING, false)
                .sort(MessageItem.Fields.TIMESTAMP, Sort.DESCENDING).findFirst();
        return latest == null ? null : latest.getUniqueId();
    }

    public void editMessage(String id, String text, java.util.function.Consumer<Boolean> done) {
        sendQueue.execute(() -> {
            boolean sent = false;
            try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                MessageItem item = realm.where(MessageItem.class)
                        .equalTo(MessageItem.Fields.UNIQUE_ID, id).findFirst();
                if (id.equals(lastOutgoing(realm)) && isEditableText(item)) {
                    Message original = org.jivesoftware.smack.util.PacketParserUtils.parseStanza(item.getOriginalStanza());
                    var accountItem = com.xabber.android.data.account.AccountManager.getInstance().getAccount(account);
                    var connection = accountItem == null ? null : accountItem.getConnection();
                    if (connection != null && connection.isAuthenticated()
                            && original.getFrom() != null
                            && connection.getUser().asBareJid().equals(original.getFrom().asBareJid())) {
                        Message correction = MessageCorrection.build(original, text);
                        StanzaSender.sendStanza(connection, correction);
                        realm.executeTransaction(db -> {
                            item.setText(text);
                            item.setMarkupText(null);
                            item.setEdited(true);
                            item.setEditedAt(System.currentTimeMillis());
                        });
                        sent = true;
                        EventBus.getDefault().post(new MessageUpdateEvent(account, user));
                    }
                }
            } catch (Exception failure) {
                if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            }
            boolean result = sent;
            Application.getInstance().runOnUiThread(() -> done.accept(result));
        });
    }

    public void sendMessages() {
        if (Application.getInstance().isClosing()) return;
        sendQueue.execute(() -> {
            if (Application.getInstance().isClosing()) return;
            final List<MessageItem> pending;
            // Detach the snapshot before crypto, PEP queries or socket operations.
            // Realm's global write lock is never held across network I/O.
            try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                RealmResults<MessageItem> results = realm.where(MessageItem.class)
                        .equalTo(MessageItem.Fields.ACCOUNT,account.toString())
                        .equalTo(MessageItem.Fields.USER,user.toString())
                        .equalTo(MessageItem.Fields.INCOMING,false)
                        .equalTo(MessageItem.Fields.SENT,false)
                        .sort(MessageItem.Fields.TIMESTAMP,Sort.ASCENDING).findAll();
                pending=realm.copyFromRealm(results);
            }
            for(MessageItem snapshot:pending) {
                if(Application.getInstance().isClosing())return;
                if(snapshot.isInProgress() || !isStillQueued(snapshot))continue;
                boolean completed=sendMessage(snapshot);
                commitSendState(snapshot);
                // A failed message keeps its own encryption policy and error.
                // Only defer the rest of the queue for a transient send failure.
                if (!completed && !snapshot.isError()) break;
            }
        });
    }

    private MessageItem queuedRecord(Realm realm,MessageItem snapshot) {
        return realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT,account.toString())
                .equalTo(MessageItem.Fields.USER,user.toString())
                .equalTo(MessageItem.Fields.UNIQUE_ID,snapshot.getUniqueId())
                .equalTo(MessageItem.Fields.INCOMING,false).findFirst();
    }

    private boolean isStillQueued(MessageItem snapshot) {
        try(Realm realm=MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
            MessageItem current=queuedRecord(realm,snapshot);
            return current!=null && !current.isSent() && !current.isInProgress()
                    && java.util.Objects.equals(current.getText(),snapshot.getText())
                    && java.util.Objects.equals(current.getStanzaId(),snapshot.getStanzaId());
        }
    }

    private boolean mayTransmit(MessageItem snapshot,boolean encryptedWithOmemo) {
        if(Application.getInstance().isClosing())return false;
        boolean requiredByRecord;
        try(Realm realm=MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
            MessageItem current=queuedRecord(realm,snapshot);
            if(current==null || current.isSent() || current.isInProgress()
                    || !java.util.Objects.equals(current.getText(),snapshot.getText())
                    || !java.util.Objects.equals(current.getStanzaId(),snapshot.getStanzaId()))return false;
            requiredByRecord=current.isOmemoRequired();
        }
        boolean requiredNow=requiredByRecord || snapshot.isOmemoRequired()
                || (getType()==Message.Type.chat && !isPrivateMucChat && !isGroupchat
                    && OmemoSessions.getInstance().isRequired(account,user));
        if(requiredNow && !encryptedWithOmemo) {
            snapshot.setOmemoRequired(true);
            snapshot.setError(true);
            snapshot.setErrorDescription(Application.getInstance().getString(com.xabber.android.R.string.ng_send_policy_changed));
            return false;
        }
        return true;
    }

    private void commitSendState(MessageItem snapshot) {
        if(Application.getInstance().isClosing())return;
        try(Realm realm=MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
            realm.executeTransaction(db -> {
                if(Application.getInstance().isClosing())return;
                MessageItem current=queuedRecord(db,snapshot);
                if(current==null || current.isSent() || current.isInProgress()
                        || !java.util.Objects.equals(current.getText(),snapshot.getText())
                        || !java.util.Objects.equals(current.getStanzaId(),snapshot.getStanzaId()))return;
                current.setOmemoRequired(current.isOmemoRequired() || snapshot.isOmemoRequired());
                if (current.getAccountEncryptionPolicy() == null)
                    current.setAccountEncryptionPolicy(snapshot.getAccountEncryptionPolicy());
                current.setSent(snapshot.isSent());
                current.setEncrypted(snapshot.isEncrypted());
                current.recordEncryptionProtocol(snapshot.readEncryptionProtocol());
                current.setError(snapshot.isError());
                current.setErrorDescription(snapshot.getErrorDescription());
                current.setDelayTimestamp(snapshot.getDelayTimestamp());
                if(snapshot.getOriginalStanza()!=null)current.setOriginalStanza(snapshot.getOriginalStanza());
                if(snapshot.getPacketId()!=null)current.setPacketId(snapshot.getPacketId());
                if(current.getTimestamp()==null)current.setTimestamp(snapshot.getTimestamp());
                // SM acknowledgements, receipts, read status and user content are
                // independent concurrent state and must never be overwritten here.
            });
        }
        org.greenrobot.eventbus.EventBus.getDefault().post(new MessageUpdateEvent(account, user));
    }

    protected boolean canSendMessage() {
        return true;
    }

    private boolean rejectAccountEncryptionChange(MessageItem message) {
        message.setError(true);
        message.setErrorDescription(Application.getInstance().getString(
                com.xabber.android.R.string.ng_account_encryption_changed));
        return false;
    }

    @SuppressWarnings("WeakerAccess")
    boolean sendMessage(MessageItem messageItem) {
        boolean personalChat = getType() == Message.Type.chat && !isPrivateMucChat && !isGroupchat;
        var policyAtStart = personalChat ? OmemoSessions.getInstance().outgoingProtocol(account, user)
                : SettingsManager.RequiredChatEncryption.chat;
        var effectivePolicy = policyAtStart;
        if (personalChat && messageItem.getAccountEncryptionPolicy() != null) {
            SettingsManager.RequiredChatEncryption originalPolicy;
            try {
                originalPolicy = SettingsManager.RequiredChatEncryption.valueOf(messageItem.getAccountEncryptionPolicy());
            } catch (IllegalArgumentException invalid) {
                return rejectAccountEncryptionChange(messageItem);
            }
            if (effectivePolicy != SettingsManager.RequiredChatEncryption.chat && effectivePolicy != originalPolicy) {
                return rejectAccountEncryptionChange(messageItem);
            }
            effectivePolicy = originalPolicy;
        }
        if (effectivePolicy.requiresEncryption()) {
            messageItem.setAccountEncryptionPolicy(effectivePolicy.name());
        }
        boolean requireOtr = effectivePolicy == SettingsManager.RequiredChatEncryption.otr;
        if (requireOtr && (messageItem.isOmemoRequired() || messageItem.haveAttachments()
                || messageItem.haveForwardedMessages() || messageItem.getReplyId() != null)) {
            return rejectAccountEncryptionChange(messageItem);
        }
        boolean hasProtectedAttachment = messageItem.haveAttachments() && messageItem.getAttachments().stream()
                .anyMatch(attachment -> attachment.getProtectedSource() != null);
        boolean encryptionDisabled = effectivePolicy == SettingsManager.RequiredChatEncryption.disabled;
        if (encryptionDisabled && (messageItem.isOmemoRequired() || hasProtectedAttachment || messageItem.isEncrypted())) {
            return rejectAccountEncryptionChange(messageItem);
        }
        boolean requireOmemo = com.xabber.android.data.extension.omemo.OmemoEnvelope.requiresEncryption(
                messageItem.isOmemoRequired() || hasProtectedAttachment || effectivePolicy.requiresOmemo(), getType() == Message.Type.chat && !isPrivateMucChat && !isGroupchat
                && OmemoSessions.getInstance().isRequired(account,user));
        messageItem.setOmemoRequired(requireOmemo);
        boolean unsupportedFiles = messageItem.haveAttachments()
                && (!hasProtectedAttachment || messageItem.getAttachments().size() != 1);
        if (requireOmemo && (unsupportedFiles || getType() != Message.Type.chat || isPrivateMucChat || isGroupchat)) {
            messageItem.setError(true);
            messageItem.setErrorDescription(Application.getInstance().getString(com.xabber.android.R.string.ng_send_unsupported_omemo));
            return false;
        }
        boolean ephemeral = messageItem.getEphemeralSeconds() > 0;
        String spoilerHint = SpoilerMessage.hint(messageItem.getOriginalStanza());
        if (spoilerHint != null && (requireOmemo || requireOtr || OTRManager.getInstance()
                .getSecurityLevel(account, user) != com.xabber.android.data.extension.otr.SecurityLevel.plain)) {
            return rejectAccountEncryptionChange(messageItem);
        }
        if (messageItem.isSticker() && (requireOmemo || requireOtr || !personalChat
                || !com.xabber.android.data.extension.filetransfer.JingleAttachmentSender.permitted(account, user))) {
            return rejectAccountEncryptionChange(messageItem);
        }
        if (ephemeral && (!personalChat || requireOmemo || requireOtr || messageItem.haveAttachments()
                || messageItem.haveForwardedMessages() || messageItem.getReplyId() != null
                || OTRManager.getInstance().getSecurityLevel(account, user)
                != com.xabber.android.data.extension.otr.SecurityLevel.plain)) {
            return rejectAccountEncryptionChange(messageItem);
        }
        // Opportunistic OTR can append an invisible handshake invitation to plaintext.
        // Timed messages are only allowed in plaintext and must not advertise OTR.
        String text = messageItem.getText();
        if (!ephemeral && spoilerHint == null && !requireOmemo && !encryptionDisabled) {
            text = prepareText(text);
        }
        messageItem.setEncrypted(!requireOmemo && OTRManager.getInstance().isEncrypted(text));
        if (messageItem.isEncrypted()) messageItem.recordEncryptionProtocol(MessageEncryption.OTR);
        if ((ephemeral || messageItem.isSticker()) && messageItem.isEncrypted())
            return rejectAccountEncryptionChange(messageItem);
        if (requireOtr && !messageItem.isEncrypted()) return rejectAccountEncryptionChange(messageItem);
        if (messageItem.getReplyId() != null && (requireOmemo || messageItem.isEncrypted())) {
            messageItem.setError(true);
            messageItem.setErrorDescription(Application.getInstance().getString(com.xabber.android.R.string.ng_reply_encrypted));
            return false;
        }
        Long timestamp = messageItem.getTimestamp();

        Date currentTime = new Date(System.currentTimeMillis());
        Date delayTimestamp = null;

        if (timestamp != null) {
            if (currentTime.getTime() - timestamp > 60000) {
                delayTimestamp = currentTime;
            }
        }

        Message message = null;

        if (hasProtectedAttachment) {
            try {
                var attachment = messageItem.getAttachments().first();
                var sharing = com.xabber.android.data.extension.httpfileupload.ProtectedAttachmentMetadata.open(attachment);
                if (sharing == null) throw new java.io.IOException("Missing protected attachment metadata");
                message = createMessagePacket(text, messageItem.getStanzaId());
                message.addExtension(sharing);
            } catch (java.io.IOException | com.xabber.android.data.security.StorageSecurityException invalid) {
                messageItem.setError(true);
                messageItem.setErrorDescription(Application.getInstance()
                        .getString(com.xabber.android.R.string.ng_send_prepare_failed));
                return false;
            }
        } else if (messageItem.haveAttachments()) {
            for (Attachment attachment : messageItem.getAttachments()) {
                if (android.text.TextUtils.isEmpty(attachment.getFileUrl())) {
                    if (!messageItem.isError()) {
                        messageItem.setError(true);
                        messageItem.setErrorDescription(Application.getInstance()
                                .getString(com.xabber.android.R.string.ng_upload_attachment_failed));
                    }
                    return false;
                }
            }
            if (messageItem.isSticker()) {
                message = createMessagePacket(text, messageItem.getStanzaId());
                StickerMessage.addTo(message, messageItem.getAttachments().first(), text);
            } else {
                message = createFileMessagePacket(messageItem.getStanzaId(), messageItem.getAttachments(), text);
            }

        } else if (messageItem.haveForwardedMessages()) {
            Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm();
            RealmResults<MessageItem> items = realm.where(MessageItem.class)
                    .in(MessageItem.Fields.UNIQUE_ID, messageItem.getForwardedIdsAsArray()).findAll();

            List<ReferenceElement> references = new ArrayList<>();
            StringBuilder builder = new StringBuilder();
            if (items != null && !items.isEmpty()) {
                for (MessageItem item : items) {
                    String forward = ClipManager.createMessageTree(realm, item.getUniqueId()) + "\n";
                    int begin = getSizeOfEncodedChars(builder.toString());
                    builder.append(forward);
                    ReferenceElement reference = ReferencesManager.createForwardReference(item,
                            begin, getSizeOfEncodedChars(builder.toString()) - 1);
                    references.add(reference);
                }
            }
            realm.close();
            builder.append(text);
            text = builder.toString();

            message = createMessagePacket(text, messageItem.getStanzaId());
            for (ReferenceElement element : references) {
                message.addExtension(element);
            }

        } else if (text != null) {
            message = createMessagePacket(text, messageItem.getStanzaId());
        }

        if (message != null) {
            if (ephemeral) EphemeralMessages.addTimer(message, messageItem.getEphemeralSeconds());
            if (spoilerHint != null) message.addExtension(SpoilerMessage.marker(spoilerHint));
            if (messageItem.getReplyId() != null) {
                StandardExtensionElement.Builder reply = StandardExtensionElement.builder("reply", MessageManager.REPLY_NAMESPACE)
                        .addAttribute("id", messageItem.getReplyId());
                if (messageItem.getReplyTo() != null) reply.addAttribute("to", messageItem.getReplyTo());
                message.addExtension(reply.build());
            }
            if (requireOmemo) {
                try {
                    message = OmemoSessions.getInstance().encrypt(account, user, message, effectivePolicy);
                    messageItem.setEncrypted(true);
                    messageItem.recordEncryptionProtocol(OmemoSessions.envelopeProtocol(message));
                    messageItem.setError(false);
                    messageItem.setErrorDescription(null);
                } catch (java.io.IOException e) {
                    messageItem.setError(true);
                    messageItem.setErrorDescription(e.getMessage());
                    return false;
                }
            }
            ChatStateManager.getInstance().updateOutgoingMessage(AbstractChat.this, message);
            CarbonManager.getInstance().updateOutgoingMessage(AbstractChat.this, message);
            if (!message.hasExtension(OriginIdElement.ELEMENT,OriginIdElement.NAMESPACE))
                message.addExtension(new OriginIdElement(messageItem.getStanzaId()));
            if (delayTimestamp != null) {
                message.addExtension(new DelayInformation(delayTimestamp));
            }

            if (personalChat && policyAtStart != OmemoSessions.getInstance().outgoingProtocol(account, user))
                return rejectAccountEncryptionChange(messageItem);
            if (!mayTransmit(messageItem,requireOmemo)) return false;
            final String messageId = messageItem.getUniqueId();
            try {
                StanzaSender.sendStanza(account, message, new StanzaListener() {
                    @Override
                    public void processStanza(Stanza packet) throws SmackException.NotConnectedException {
                        if(Application.getInstance().isClosing())return;
                        try(Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                        realm.executeTransaction(new Realm.Transaction() {
                                @Override
                                public void execute(Realm realm) {
                                    MessageItem acknowledgedMessage = realm
                                            .where(MessageItem.class)
                                            .equalTo(MessageItem.Fields.UNIQUE_ID, messageId)
                                            .equalTo(MessageItem.Fields.ACCOUNT,account.toString())
                                            .equalTo(MessageItem.Fields.USER,user.toString())
                                            .equalTo(MessageItem.Fields.INCOMING,false)
                                            .findFirst();

                                    if (acknowledgedMessage != null) {
                                        acknowledgedMessage.setAcknowledged(true);
                                    }
                                }
                            });
                        }
                    }
                });
            } catch (NetworkException e) {
                return false;
            }
        }

        if (message == null) {
            messageItem.setError(true);
            messageItem.setErrorDescription(Application.getInstance().getString(com.xabber.android.R.string.ng_send_prepare_failed));
        } else {
            if (messageItem.isSticker() && !messageItem.isSent() && messageItem.haveAttachments()) {
                com.xabber.android.ui.dialog.StickerHistory.recordSentFile(Application.getInstance(),
                        messageItem.getAttachments().first().getFilePath());
            }
            message.setFrom(account.getFullJid());
            messageItem.setOriginalStanza(message.toXML().toString());
            messageItem.setPacketId(message.getStanzaId());
        }

        if (delayTimestamp != null) {
            messageItem.setDelayTimestamp(delayTimestamp.getTime());
        }
        if (messageItem.getTimestamp() == null) {
            messageItem.setTimestamp(currentTime.getTime());
        }
        messageItem.setSent(true);
        return true;
    }

    public String getThreadId() {
        return threadId;
    }

    /**
     * Update thread id with new value.
     *
     * @param threadId <code>null</code> if current value shouldn't be changed.
     */
    protected void updateThreadId(String threadId) {
        if (threadId == null) {
            return;
        }
        this.threadId = threadId;
    }

    /**
     * Processes incoming packet.
     *
     * @param userJid
     * @param packet
     * @return Whether packet was directed to this chat.
     */
    protected boolean onPacket(UserJid userJid, Stanza packet, boolean isCarbons) {
        return accept(userJid);
    }

    /**
     * Connection complete.f
     */
    protected void onComplete() {
    }

    /**
     * Disconnection occured.
     */
    protected void onDisconnect() {
        setLastMessageId(null);
    }

    public void setIsPrivateMucChatAccepted(boolean isPrivateMucChatAccepted) {
        this.isPrivateMucChatAccepted = isPrivateMucChatAccepted;
    }

    public boolean isPrivateMucChat() {
        return isPrivateMucChat;
    }

    boolean isPrivateMucChatAccepted() {
        return isPrivateMucChatAccepted;
    }

    @Override
    public void onChange(RealmResults<MessageItem> messageItems) {
        updateLastMessage();
        RosterCacheManager.saveLastMessageToContact(
                MessageDatabaseManager.getInstance().getRealmUiThread(), lastMessage);
    }

    /** UNREAD MESSAGES */

    public String getFirstUnreadMessageId() {
        String id = null;
        RealmResults<MessageItem> results = getAllUnreadAscending();
        if (results != null && !results.isEmpty()) {
            MessageItem firstUnreadMessage = results.first();
            if (firstUnreadMessage != null)
                id = firstUnreadMessage.getUniqueId();
        }
        return id;
    }

    public int getUnreadMessageCount() {
        int unread = ((int) getAllUnreadQuery().count()) - waitToMarkAsRead.size();
        if (unread < 0) unread = 0;
        return unread;
    }

    public void approveRead(List<String> ids) {
        for (String id : ids) {
            waitToMarkAsRead.remove(id);
        }
        EventBus.getDefault().post(new MessageUpdateEvent(account, user));
    }

    public void markAsRead(String messageId, boolean trySendDisplay) {
        if (messageId == null || messageId.isEmpty()) return;
        MessageItem message = MessageDatabaseManager.getInstance().getRealmUiThread()
                .where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT,account.toString())
                .equalTo(MessageItem.Fields.USER,user.toString())
                .equalTo(MessageItem.Fields.INCOMING,true)
                .beginGroup().equalTo(MessageItem.Fields.PACKET_ID,messageId)
                .or().equalTo(MessageItem.Fields.STANZA_ID,messageId).endGroup().findFirst();
        if (message != null) executeRead(message, trySendDisplay);
    }

    public void markAsRead(MessageItem messageItem, boolean trySendDisplay) {
        waitToMarkAsRead.add(messageItem.getUniqueId());
        executeRead(messageItem, trySendDisplay);
    }

    public void markAsReadAll(boolean trySendDisplay) {
        RealmResults<MessageItem> results = getAllUnreadAscending();
        if (results != null && !results.isEmpty()) {
            for (MessageItem message : results) {
                waitToMarkAsRead.add(message.getUniqueId());
            }
            MessageItem lastMessage = results.last();
            if (lastMessage != null) executeRead(lastMessage, trySendDisplay);
        }
    }

    private void executeRead(MessageItem messageItem, boolean trySendDisplay) {
        EventBus.getDefault().post(new MessageUpdateEvent(account, user));
        BackpressureMessageReader.getInstance().markAsRead(messageItem, trySendDisplay);
    }

    private RealmQuery<MessageItem> getAllUnreadQuery() {
        return MessageDatabaseManager.getInstance().getRealmUiThread().where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .isNotNull(MessageItem.Fields.TEXT)
                .equalTo(MessageItem.Fields.INCOMING, true)
                .equalTo(MessageItem.Fields.READ, false);
    }

    private RealmResults<MessageItem> getAllUnreadAscending() {
        return getAllUnreadQuery().sort(MessageItem.Fields.TIMESTAMP, Sort.ASCENDING).findAll();
    }

    /** ^ UNREAD MESSAGES ^ */

    public boolean isArchived() {
        return archived;
    }

    public void setArchived(boolean archived, boolean needSaveToRealm) {
        this.archived = archived;
        if (needSaveToRealm) ChatManager.getInstance().saveOrUpdateChatDataToRealm(this);
    }

    public NotificationState getNotificationState() {
        return notificationState;
    }

    public void setNotificationState(NotificationState notificationState, boolean needSaveToRealm) {
        this.notificationState = notificationState;
        if (notificationState.getMode() == NotificationState.NotificationMode.disabled && needSaveToRealm)
            NotificationManager.getInstance().removeMessageNotification(account, user);
        if (needSaveToRealm) ChatManager.getInstance().saveOrUpdateChatDataToRealm(this);
    }

    public void setNotificationStateOrDefault(NotificationState notificationState, boolean needSaveToRealm) {
        if (notificationState.getMode() != NotificationState.NotificationMode.enabled
                && notificationState.getMode() != NotificationState.NotificationMode.disabled)
            throw new IllegalStateException("In this method mode must be enabled or disabled.");

        if (!eventsOnChatGlobal() && notificationState.getMode() == NotificationState.NotificationMode.disabled
                || eventsOnChatGlobal() && notificationState.getMode() == NotificationState.NotificationMode.enabled)
            notificationState.setMode(NotificationState.NotificationMode.bydefault);

        setNotificationState(notificationState, needSaveToRealm);
    }

    private boolean eventsOnChatGlobal() {
        if (MUCManager.getInstance().hasRoom(account, user.getJid().asEntityBareJidIfPossible()))
            return SettingsManager.eventsOnMuc();
        else return SettingsManager.eventsOnChat();
    }

    public int getLastPosition() {
        return lastPosition;
    }

    public void saveLastPosition(int lastPosition) {
        this.lastPosition = lastPosition;
        ChatManager.getInstance().saveOrUpdateChatDataToRealm(this);
    }

    public void setLastPosition(int lastPosition) {
        this.lastPosition = lastPosition;
    }

    public RealmList<ForwardId> parseForwardedMessage(boolean ui, Stanza packet, String parentMessageId) {
        List<Forwarded> forwarded = ReferencesManager.getForwardedFromReferences(packet);
        if (forwarded.isEmpty()) forwarded = ForwardManager.getForwardedFromStanza(packet);
        if (forwarded.isEmpty()) return null;

        RealmList<ForwardId> forwardedIds = new RealmList<>();
        for (Forwarded forward : forwarded) {
            Stanza stanza = forward.getForwardedStanza();
            DelayInformation delayInformation = forward.getDelayInformation();
            Date timestamp = delayInformation.getStamp();
            if (stanza instanceof Message) {
                forwardedIds.add(new ForwardId(parseInnerMessage(ui, (Message) stanza, timestamp, parentMessageId)));
            }
        }
        return forwardedIds;
    }

    protected abstract String parseInnerMessage(boolean ui, Message message, Date timestamp, String parentMessageId);

    public String getLastMessageId() {
        return lastMessageId;
    }

    public void setLastMessageId(String lastMessageId) {
        this.lastMessageId = lastMessageId;
    }

    public boolean historyIsFull() {
        return historyIsFull;
    }

    public void setHistoryIsFull() {
        this.historyIsFull = true;
    }

    public boolean isHistoryRequestedAtStart() {
        return historyRequestedAtStart;
    }

    public void setHistoryRequestedAtStart(boolean needSaveToRealm) {
        this.historyRequestedAtStart = true;
        if (needSaveToRealm) ChatManager.getInstance().saveOrUpdateChatDataToRealm(this);
    }

    public static String getStanzaId(Message message) {
        String stanzaId = null;

        stanzaId = UniqStanzaHelper.getStanzaId(message);
        if (stanzaId != null && !stanzaId.isEmpty()) return stanzaId;

        stanzaId = UniqStanzaHelper.getOriginId(message);
        if (stanzaId != null && !stanzaId.isEmpty()) return stanzaId;

        stanzaId = message.getStanzaId();
        return stanzaId;
    }

    public static Date getDelayStamp(Message message) {
        DelayInformation delayInformation = DelayInformation.from(message);
        if (delayInformation != null) {
            return delayInformation.getStamp();
        } else {
            return null;
        }
    }

    public boolean isGroupchat() {
        return isGroupchat;
    }
}
