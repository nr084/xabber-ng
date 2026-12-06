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

import android.content.Intent;
import androidx.annotation.NonNull;
import android.text.TextUtils;
import android.util.Pair;

import com.xabber.android.data.NetworkException;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.database.messagerealm.ForwardId;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager;
import com.xabber.android.data.extension.muc.MUCManager;
import com.xabber.android.data.extension.otr.OTRManager;
import com.xabber.android.data.extension.otr.OTRUnencryptedException;
import com.xabber.android.data.extension.otr.SecurityLevel;
import com.xabber.android.data.extension.references.RefUser;
import com.xabber.android.data.extension.references.ReferencesManager;
import com.xabber.android.data.groupchat.GroupchatUserManager;
import com.xabber.android.data.log.LogManager;

import net.java.otr4j.OtrException;

import org.greenrobot.eventbus.EventBus;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.Message.Type;
import org.jivesoftware.smack.packet.Presence;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smackx.delay.packet.DelayInformation;
import org.jivesoftware.smackx.muc.packet.MUCUser;
import org.jxmpp.jid.Jid;
import org.jxmpp.jid.impl.JidCreate;
import org.jxmpp.jid.parts.Domainpart;
import org.jxmpp.jid.parts.Resourcepart;

import java.util.Date;
import java.util.UUID;

import io.realm.RealmList;

/**
 * Represents normal chat.
 *
 * @author alexander.ivanov
 */
public class RegularChat extends AbstractChat {

    /**
     * Resource used for contact.
     */
    private Resourcepart resource;
    private volatile Resourcepart OTRresource;
    private Intent intent;


    RegularChat(AccountJid account, UserJid user, boolean isPrivateMucChat) {
        super(account, user, isPrivateMucChat);
        resource = null;
    }

    public Intent getIntent() {
        return intent;
    }

    public void setIntent(Intent intent) {
        this.intent = intent;
    }

    public Resourcepart getOTRresource() {
        return OTRresource;
    }

    public void setOTRresource(Resourcepart OTRresource) {
        this.OTRresource = OTRresource;
    }

    public Jid getOtrTarget() {
        Resourcepart target = OTRresource;
        if (target == null || isPrivateMucChat()) return user.getJid();
        return JidCreate.fullFrom(user.getJid().asEntityBareJidIfPossible(), target);
    }

    public Resourcepart getResource() {
        return resource;
    }

    @NonNull
    @Override
    public Jid getTo() {
        SecurityLevel level = OTRManager.getInstance().getSecurityLevel(account, user);
        if (OTRresource != null && (level == SecurityLevel.encrypted || level == SecurityLevel.verified)) {
            return getOtrTarget();
        } else {
            if (resource == null
                    || (MUCManager.getInstance().hasRoom(account, user.getJid().asEntityBareJidIfPossible()) && getType() != Message.Type.groupchat)) {
                return user.getJid();
            } else {
                return JidCreate.fullFrom(user.getJid().asEntityBareJidIfPossible(), resource);
            }
        }
    }

    @Override
    public Type getType() {
        return Type.chat;
    }

    @Override
    protected boolean canSendMessage() {
        if (OmemoSessions.getInstance().isRequired(account,user)) return true;
        if (super.canSendMessage()) {
            if (SettingsManager.securityOtrMode(account) != SettingsManager.SecurityOtrMode.required)
                return true;
            SecurityLevel securityLevel = OTRManager.getInstance()
                    .getSecurityLevel(account, user);
            if (securityLevel != SecurityLevel.plain)
                return true;
            try {
                OTRManager.getInstance().startSession(account, user);
            } catch (NetworkException e) {
            }
        }
        return false;
    }

    @Override
    protected String prepareText(String text) {
        text = super.prepareText(text);
        try {
            return OTRManager.getInstance().transformSending(account, user, text);
        } catch (OtrException e) {
            LogManager.exception(this, e);
            return null;
        }
    }

    @Override
    protected MessageItem createNewMessageItem(String text) {
        return createMessageItem(null, text, null, null, null, false,
                false, false, false, UUID.randomUUID().toString(),
                null, null, null,
                account.getFullJid().toString(), null, false);
    }

    @Override
    protected boolean onPacket(UserJid bareAddress, Stanza packet, boolean isCarbons) {
        if (!super.onPacket(bareAddress, packet, isCarbons))
            return false;
        final Resourcepart resource = packet.getFrom().getResourceOrNull();
        if (packet instanceof Presence) {
            final Presence presence = (Presence) packet;

            if (this.resource != null && presence.getType() == Presence.Type.unavailable
                    && resource != null && this.resource.equals(resource)) {
                this.resource = null;
            }

            if (packet.hasExtension(RefUser.NAMESPACE)) {
                this.isGroupchat = true;
            }

//            if (presence.getType() == Presence.Type.unavailable) {
//                OTRManager.getInstance().onContactUnAvailable(account, user);
//            }
        } else if (packet instanceof Message) {
            final Message message = (Message) packet;
            if (OmemoSessions.containsEncrypted(message)) return true;
            if (message.getType() == Message.Type.error)
                return true;
            if (message.hasExtension("retract", MessageRetraction.RETRACT)
                    && !isCarbons && !isPrivateMucChat() && !isGroupchat) {
                applyIncomingRetraction(message);
                return true;
            }
            if (message.getType() == Message.Type.chat && MessageReactions.receive(account, user, message, false))
                return true;

            MUCUser mucUser = MUCUser.from(message);
            if (mucUser != null && mucUser.getInvite() != null)
                return true;

            String text = HttpFileUploadManager.bodyIncludingFileMessages(message);
            if (text == null)
                return true;

            DelayInformation delayInformation = message.getExtension(DelayInformation.ELEMENT, DelayInformation.NAMESPACE);
            if (delayInformation != null && "Offline Storage".equals(delayInformation.getReason())) {
                return true;
            }

            String thread = message.getThread();
            updateThreadId(thread);

            if (resource != null && !resource.equals(Resourcepart.EMPTY)) {
                this.resource = resource;
            }

            boolean omemoDecrypted = OmemoSessions.isDecrypted(message);
            boolean encrypted = omemoDecrypted || OTRManager.getInstance().isEncrypted(text);

            if (!isCarbons && !omemoDecrypted && !text.isEmpty()) {
                try {
                    if ((text.startsWith("?OTR:") || text.startsWith("?OTR?")
                            || text.startsWith("?OTRv") || text.startsWith("?OTR,") || text.startsWith("?OTR|"))
                            && resource != null && !Resourcepart.EMPTY.equals(resource)
                            && !isPrivateMucChat()) {
                        if (SettingsManager.securityOtrMode(account) == SettingsManager.SecurityOtrMode.disabled
                                || OmemoSessions.getInstance().isRequired(account, user)) return true;
                        Resourcepart target = OTRresource;
                        if (target != null && !target.equals(resource)) return true;
                        OTRresource = resource;
                    }
                    text = OTRManager.getInstance().transformReceiving(account, user, text);
                } catch (OtrException e) {
                    if (e.getCause() instanceof OTRUnencryptedException) {
                        text = ((OTRUnencryptedException) e.getCause()).getText();
                        encrypted = false;
                    } else {
                        LogManager.exception(this, e);
                        // Invalid message received.
                        return true;
                    }
                }
            }

            // groupchat
            String gropchatUserId = null;
            RefUser groupchatUser = ReferencesManager.getGroupchatUserFromReferences(packet);
            if (groupchatUser != null) {
                gropchatUserId = groupchatUser.getId();
                GroupchatUserManager.getInstance().saveGroupchatUser(groupchatUser);
            }

            RealmList<Attachment> attachments = HttpFileUploadManager.parseFileMessage(packet);

            String uid = UUID.randomUUID().toString();
            RealmList<ForwardId> forwardIds = parseForwardedMessage(true, packet, uid);
            String originalStanza = packet.toXML().toString();
            String originalFrom = packet.getFrom().toString();

            // forward comment (to support previous forwarded xep)
            String forwardComment = ForwardManager.parseForwardComment(packet);
            if (forwardComment != null) text = forwardComment;

            // System message received.
            if ((text == null || text.trim().equals("")) && (forwardIds == null || forwardIds.isEmpty()) && attachments.isEmpty())
                return true;

            // modify body with references
            Pair<String, String> bodies = ReferencesManager.modifyBodyWithReferences(message, text);
            text = bodies.first;
            String markupText = bodies.second;

            if (!encrypted && !isCarbons && !isPrivateMucChat() && !isGroupchat
                    && attachments.isEmpty() && (forwardIds == null || forwardIds.isEmpty())
                    && applyIncomingCorrection(message, text, markupText)) {
                return true;
            }

            // create message with file-attachments
            if (attachments.size() > 0)
                createAndSaveFileMessage(true, uid, resource, text, markupText, null,
                        null, getDelayStamp(message), true, true, encrypted,
                        isOfflineMessage(account.getFullJid().getDomain(), packet),
                        getStanzaId(message), attachments, originalStanza, null,
                        originalFrom, false, false, gropchatUserId);

                // create message without attachments
            else createAndSaveNewMessage(true, uid, resource, text, markupText, null,
                    null, getDelayStamp(message), true, true, encrypted,
                    isOfflineMessage(account.getFullJid().getDomain(), packet),
                    getStanzaId(message), originalStanza, null,
                    originalFrom, forwardIds,false, false, gropchatUserId);

            EventBus.getDefault().post(new NewIncomingMessageEvent(account, user));
        }
        return true;
    }

    private void applyIncomingRetraction(Message request) {
        String packetId = MessageRetraction.targetId(request);
        if (request.getFrom() == null || packetId == null) return;
        var database = com.xabber.android.data.database.MessageDatabaseManager.getInstance();
        boolean onMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper();
        io.realm.Realm realm = onMain ? database.getRealmUiThread() : database.getNewBackgroundRealm();
        try {
            MessageItem item = realm.where(MessageItem.class)
                    .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                    .equalTo(MessageItem.Fields.USER, user.toString())
                    .equalTo(MessageItem.Fields.PACKET_ID, packetId)
                    .equalTo(MessageItem.Fields.INCOMING, true)
                    .findFirst();
            if (item == null || item.isEncrypted() || item.haveAttachments()
                    || item.haveForwardedMessages() || item.getOriginalStanza() == null) return;
            try {
                Message original = org.jivesoftware.smack.util.PacketParserUtils.parseStanza(item.getOriginalStanza());
                if (!MessageRetraction.matchesPrivateMessage(request, original)) return;
            } catch (Exception malformed) {
                return;
            }
            realm.executeTransaction(db -> item.retractText());
            EventBus.getDefault().post(new MessageUpdateEvent(account, user));
        } finally {
            if (!onMain) realm.close();
        }
    }

    private boolean applyIncomingCorrection(Message correction, String text, String markup) {
        if (MessageCorrection.originalId(correction) == null) return false;
        var database = com.xabber.android.data.database.MessageDatabaseManager.getInstance();
        boolean onMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper();
        io.realm.Realm realm = onMain ? database.getRealmUiThread() : database.getNewBackgroundRealm();
        try {
            DelayInformation delay = DelayInformation.from(correction);
            long editedAt = delay == null ? System.currentTimeMillis() : delay.getStamp().getTime();
            boolean[] applied = {false};
            realm.executeTransaction(db -> applied[0] = MessageCorrection.applyToSavedIncoming(
                    db, account, user, correction, text, markup, editedAt));
            if (applied[0]) EventBus.getDefault().post(new MessageUpdateEvent(account, user));
            return applied[0];
        } finally {
            if (!onMain) realm.close();
        }
    }

    @Override
    protected String parseInnerMessage(boolean ui, Message message, Date timestamp, String parentMessageId) {
        if (message.getType() == Message.Type.error) return null;

        MUCUser mucUser = MUCUser.from(message);
        if (mucUser != null && mucUser.getInvite() != null) return null;

        final Jid fromJid = message.getFrom();
        Resourcepart resource = null;
        if (fromJid != null) resource = fromJid.getResourceOrNull();
        String text = HttpFileUploadManager.bodyIncludingFileMessages(message);
        if (text == null) return null;

        boolean encrypted = OTRManager.getInstance().isEncrypted(text);

        RealmList<Attachment> attachments = HttpFileUploadManager.parseFileMessage(message);

        String uid = UUID.randomUUID().toString();
        RealmList<ForwardId> forwardIds = parseForwardedMessage(ui, message, uid);
        String originalStanza = message.toXML().toString();
        String originalFrom = "";
        if (fromJid != null) originalFrom = fromJid.toString();
        boolean fromMuc = message.getType().equals(Type.groupchat);

        // groupchat
        String gropchatUserId = null;
        RefUser groupchatUser = ReferencesManager.getGroupchatUserFromReferences(message);
        if (groupchatUser != null) {
            gropchatUserId = groupchatUser.getId();
            GroupchatUserManager.getInstance().saveGroupchatUser(groupchatUser, timestamp.getTime());
        }

        // forward comment (to support previous forwarded xep)
        String forwardComment = ForwardManager.parseForwardComment(message);
        if (forwardComment != null && !forwardComment.isEmpty()) text = forwardComment;

        // modify body with references
        Pair<String, String> bodies = ReferencesManager.modifyBodyWithReferences(message, text);
        text = bodies.first;
        String markupText = bodies.second;

        // create message with file-attachments
        if (attachments.size() > 0)
            createAndSaveFileMessage(ui, uid, resource, text, markupText, null,
                    timestamp, getDelayStamp(message), true, false, encrypted,
                    false, getStanzaId(message), attachments,
                    originalStanza, parentMessageId, originalFrom, fromMuc, true, gropchatUserId);

            // create message without attachments
        else createAndSaveNewMessage(ui, uid, resource, text, markupText, null,
                timestamp, getDelayStamp(message), true, false, encrypted,
                false, getStanzaId(message), originalStanza,
                parentMessageId, originalFrom, forwardIds, fromMuc, true, gropchatUserId);

        return uid;
    }

    /**
     * @return Whether message was delayed by server.
     */
    public static boolean isOfflineMessage(Domainpart server, Stanza stanza) {
        DelayInformation delayInformation = DelayInformation.from(stanza);

        return delayInformation != null
                && TextUtils.equals(delayInformation.getFrom(), server);
    }

    @Override
    protected void onComplete() {
        super.onComplete();
        sendMessages();
    }
}
