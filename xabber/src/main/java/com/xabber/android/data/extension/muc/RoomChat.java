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
package com.xabber.android.data.extension.muc;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.util.Pair;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.SettingsManager.ChatsShowStatusChange;
import com.xabber.android.data.account.StatusMode;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.database.messagerealm.ForwardId;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager;
import com.xabber.android.data.extension.references.ReferencesManager;
import com.xabber.android.data.message.AbstractChat;
import com.xabber.android.data.message.NotificationState;
import com.xabber.android.data.message.ChatAction;
import com.xabber.android.data.message.ForwardManager;
import com.xabber.android.data.message.NewIncomingMessageEvent;
import com.xabber.android.data.message.chat.ChatManager;
import com.xabber.android.data.roster.RosterManager;

import org.greenrobot.eventbus.EventBus;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.Message.Type;
import org.jivesoftware.smack.packet.Presence;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smackx.muc.MUCAffiliation;
import org.jivesoftware.smackx.muc.MUCRole;
import org.jivesoftware.smackx.muc.MultiUserChat;
import org.jivesoftware.smackx.muc.packet.MUCItem;
import org.jivesoftware.smackx.muc.packet.MUCUser;
import org.jxmpp.jid.EntityBareJid;
import org.jxmpp.jid.parts.Resourcepart;

import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import io.realm.Realm;
import io.realm.RealmList;

/**
 * Chat room.
 * <p/>
 * Warning: We are going to remove SMACK components.
 *
 * @author alexander.ivanov
 */
public class RoomChat extends AbstractChat {

    /**
     * Information about occupants for STRING-PREPed resource.
     */
    private final Map<Resourcepart, Occupant> occupants;
    /**
     * Invited user for the sent packet ID.
     */
    private final Map<String, UserJid> invites;
    /**
     * Joining was requested from the UI.
     */
    private boolean requested;
    /**
     * Nickname used in the room.
     */
    private Resourcepart nickname;
    private String password;
    private RoomState state;
    private String subject;
    private long historySince = -1;
    private boolean recoveringMembership;
    private MultiUserChat fetchingHistory;
    public record HistoryRecoveryChanged(RoomChat room) {}

    public boolean isRecoveringHistory() {
        return fetchingHistory != null;
    }

    private void setFetchingHistory(MultiUserChat membership) {
        fetchingHistory = membership;
        EventBus.getDefault().post(new HistoryRecoveryChanged(this));
    }
    private static final long ROOM_IDLE_CHECK = 15 * 60_000L;
    private final android.os.Handler roomHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private long lastRoomActivity;
    private final Runnable checkIdleRoom = this::checkIdleRoom;
    /**
     * SMACK MUC implementation.
     */
    private MultiUserChat multiUserChat;

    public static RoomChat create(AccountJid account, EntityBareJid user, Resourcepart nickname, String password) throws UserJid.UserJidCreateException {
        return new RoomChat(account, UserJid.from(user), nickname, password);
    }

    private RoomChat(AccountJid account, UserJid user, Resourcepart nickname, String password) {
        super(account, user, false);
        this.nickname = nickname;
        this.password = password;
        requested = false;
        state = RoomState.unavailable;
        multiUserChat = null;
        occupants = new HashMap<>();
        invites = new HashMap<>();
    }

    @NonNull
    @Override
    public EntityBareJid getTo() {
        return getRoom();
    }

    @Override
    public Type getType() {
        return Type.groupchat;
    }

    EntityBareJid getRoom() {
        return user.getJid().asEntityBareJidIfPossible();
    }

    public Resourcepart getNickname() {
        return nickname;
    }

    void setNickname(Resourcepart nickname) {
        this.nickname = nickname;
    }

    String getPassword() {
        return password;
    }

    void setPassword(String password) {
        this.password = password;
    }

    boolean isRequested() {
        return requested;
    }

    void setRequested(boolean requested) {
        this.requested = requested;
    }

    public RoomState getState() {
        return state;
    }

    void setState(RoomState state) {
        this.state = state;
        if (state == RoomState.available || state == RoomState.occupation) scheduleMembershipCheck();
        else roomHandler.removeCallbacks(checkIdleRoom);
        if (!state.inUse() && state != RoomState.waiting) {
            multiUserChat = null;
            occupants.clear();
            invites.clear();
        }
        if (state == RoomState.available) {
            sendMessages();
        }
    }

    Collection<Occupant> getOccupants() {
        return Collections.unmodifiableCollection(occupants.values());
    }

    String getSubject() {
        return subject == null ? "" : subject;
    }

    public MultiUserChat getMultiUserChat() {
        return multiUserChat;
    }

    void setMultiUserChat(MultiUserChat multiUserChat) {
        occupants.clear();
        invites.clear();
        this.multiUserChat = multiUserChat;
    }

    void putInvite(String packetID, UserJid user) {
        invites.put(packetID, user);
    }

    @Override
    protected MessageItem createNewMessageItem(String text) {
        return createMessageItem(nickname, text, null, null, null, false,
                false, false, false, UUID.randomUUID().toString(), null,
        null, null, account.getFullJid().toString(), null, true);
    }

    public void setRoomNotificationsEnabled(boolean enabled) {
        setNotificationState(new NotificationState(enabled ? NotificationState.NotificationMode.enabled
                : NotificationState.NotificationMode.disabled, 0), true);
    }

    @Override
    public boolean notifyAboutMessage() {
        int currentTime = (int) (System.currentTimeMillis() / 1000L);
        switch (notificationState.getMode()) {
            case enabled: return true;
            case disabled: return false;
            case snooze15m:
                return currentTime > notificationState.getTimestamp() + TimeUnit.MINUTES.toSeconds(15);
            case snooze1h:
                return currentTime > notificationState.getTimestamp() + TimeUnit.HOURS.toSeconds(1);
            case snooze2h:
                return currentTime > notificationState.getTimestamp() + TimeUnit.HOURS.toSeconds(2);
            case snooze1d:
                return currentTime > notificationState.getTimestamp() + TimeUnit.DAYS.toSeconds(1);
            default: return SettingsManager.eventsOnMuc();
        }
    }

    @Override
    protected boolean onPacket(UserJid bareAddress, Stanza stanza, boolean isCarbons) {
        return receivePacket(bareAddress, stanza, isCarbons, null, null);
    }

    private boolean receivePacket(UserJid bareAddress, Stanza stanza, boolean isCarbons,
                                  Date archivedAt, String archiveId) {
        if (!super.onPacket(bareAddress, stanza, isCarbons)) {
            return false;
        }

//        MUCUser mucUserExtension = MUCUser.from(stanza);
//        if (mucUserExtension != null && mucUserExtension.getInvite() != null) {
//            return false;
//        }

        if (archivedAt == null) lastRoomActivity = android.os.SystemClock.elapsedRealtime();
        final org.jxmpp.jid.Jid from = stanza.getFrom();
        final Resourcepart resource = from.getResourceOrNull();
        if (stanza instanceof Message) {
            final Message message = (Message) stanza;

            if (message.hasExtension("retract", com.xabber.android.data.message.MessageRetraction.RETRACT)) {
                if (!isCarbons) receiveModeration(message);
                return true;
            }

            if (message.getType() == Message.Type.error) {
                UserJid invite = invites.remove(message.getStanzaId());
                if (invite != null) {
                    newAction(nickname, invite.toString(), ChatAction.invite_error, true);
                }
                return true;
            }
            MUCUser mucUser = MUCUser.from(stanza);
            if (message.getType() == Message.Type.groupchat &&
                    com.xabber.android.data.message.MessageReactions.receive(account, user, message, true)) return true;
            if (mucUser != null && mucUser.getDecline() != null) {
                onInvitationDeclined(mucUser.getDecline().getFrom(), mucUser.getDecline().getReason());
                return true;
            }
            if (mucUser != null && mucUser.getStatus() != null && mucUser.getStatus().contains(MUCUser.Status.create("100"))
                    && ChatManager.getInstance().isSuppress100(account, user)) {
                    // 'This room is not anonymous'
                    return true;
            }
            String text = HttpFileUploadManager.bodyIncludingFileMessages(message);
            if (text == null) text = com.xabber.android.data.call.ConferenceInvitation.displayText(message);
            final String subject = message.getSubject();
            if (text == null && subject == null) {
                return true;
            }
            if (subject != null) {
                if (archivedAt != null) return true;
                if (subject.equals(this.subject)) {
                    return true;
                }
                boolean hadSubjectSnapshot = this.subject != null;
                this.subject = subject;
                RosterManager.onContactChanged(account, bareAddress);
                if (hadSubjectSnapshot) {
                    newAction(resource, subject, ChatAction.subject, true);
                }
            } else {
                boolean notify = true;

                Date delay = archivedAt == null ? getDelayStamp(message) : archivedAt;

                if (delay != null) {
                    notify = false;
                }

                // forward comment (to support previous forwarded xep)
                String forwardComment = ForwardManager.parseForwardComment(stanza);
                if (forwardComment != null) text = forwardComment;

                // modify body with references
                Pair<String, String> bodies = ReferencesManager.modifyBodyWithReferences(message, text);
                text = bodies.first;
                String markupText = bodies.second;

                String originalFrom = stanza.getFrom().toString();

                String roomId = com.xabber.xmpp.sid.UniqStanzaHelper.getStanzaId(message);
                String messageKey = roomId != null ? roomId : archiveId != null ? archiveId : getStanzaId(message);
                String messageUId = getMessageIdIfInHistory(messageKey, text, originalFrom);
                if (messageUId == null && isSelf(resource)) {
                    String origin = com.xabber.xmpp.sid.UniqStanzaHelper.getOriginId(message);
                    messageUId = findLocalOutgoing(origin != null ? origin : message.getStanzaId(), text);
                }
                if (messageUId != null) {
                    if (isSelf(resource)) {
                        markMessageAsDelivered(messageUId, originalFrom, message);
                    }
                    return true;
                }

                if (isSelf(resource)) {
                    notify = false;
                }

                updateThreadId(message.getThread());

                RealmList<Attachment> attachments = HttpFileUploadManager.parseFileMessage(stanza);

                String uid = UUID.randomUUID().toString();
                RealmList<ForwardId> forwardIds = parseForwardedMessage(true, stanza, uid);
                String originalStanza = stanza.toXML().toString();

                // create message with file-attachments
                if (attachments.size() > 0)
                    createAndSaveFileMessage(true, uid, resource, text, markupText, null,
                            null, delay, true, notify,
                            false, false, messageKey, attachments,
                            originalStanza, null, originalFrom, true, archivedAt != null, null);

                    // create message without attachments
                else createAndSaveNewMessage(true, uid, resource, text, markupText, null,
                        null, delay, true, notify,
                        false, false, messageKey,
                        originalStanza, null, originalFrom, forwardIds, true, archivedAt != null, null);

                EventBus.getDefault().post(new NewIncomingMessageEvent(account, user));
            }
        } else if (stanza instanceof Presence) {
            Presence presence = (Presence) stanza;
            if (presence.getType() == Presence.Type.available) {
                Occupant oldOccupant = occupants.get(resource);
                Occupant newOccupant = createOccupant(resource, presence);
                newOccupant.setJid(from);
                occupants.put(resource, newOccupant);
                if (oldOccupant == null) {
                    onAvailable(resource);
                    RosterManager.onContactChanged(account, user);
                } else {
                    boolean changed = false;
                    if (oldOccupant.getAffiliation() != newOccupant.getAffiliation()) {
                        changed = true;
                        onAffiliationChanged(resource, newOccupant.getAffiliation());
                    }
                    if (oldOccupant.getRole() != newOccupant.getRole()) {
                        changed = true;
                        onRoleChanged(resource, newOccupant.getRole());
                    }
                    if (oldOccupant.getStatusMode() != newOccupant.getStatusMode()
                            || !oldOccupant.getStatusText().equals(newOccupant.getStatusText())) {
                        changed = true;
                        onStatusChanged(resource, newOccupant.getStatusMode(), newOccupant.getStatusText());
                    }
                    if (changed) {
                        RosterManager.onContactChanged(account, user);
                    }
                }
            } else if (presence.getType() == Presence.Type.unavailable && state == RoomState.available) {
                occupants.remove(resource);
                MUCUser mucUser = MUCUser.from(presence);
                if (mucUser != null && mucUser.getStatus() != null) {
                    if (mucUser.getStatus().contains(MUCUser.Status.KICKED_307)) {
                        onKick(resource, mucUser.getItem().getActor());
                    } else if (mucUser.getStatus().contains(MUCUser.Status.BANNED_301)){
                        onBan(resource, mucUser.getItem().getActor());
                    } else if (mucUser.getStatus().contains(MUCUser.Status.NEW_NICKNAME_303)) {
                        Resourcepart newNick = mucUser.getItem().getNick();
                        if (newNick == null) {
                            return true;
                        }
                        onRename(resource, newNick);
                        Occupant occupant = createOccupant(newNick, presence);
                        occupants.put(newNick, occupant);
                    } else if (mucUser.getStatus().contains(MUCUser.Status.REMOVED_AFFIL_CHANGE_321)) {
                        onRevoke(resource, mucUser.getItem().getActor());
                    }
                } else {
                    onLeave(resource);
                }
                RosterManager.onContactChanged(account, user);
            }
        }
        return true;
    }

    public boolean canModerate(MessageItem item) {
        Occupant own = occupants.get(nickname);
        return own != null && own.getRole() == org.jivesoftware.smackx.muc.MUCRole.moderator
                && item.isFromMUC() && !item.isRetracted() && item.getOriginalStanza() != null
                && !item.isEncrypted() && !item.haveAttachments() && !item.haveForwardedMessages();
    }

    public void moderate(MessageItem item, java.util.function.Consumer<Boolean> done) {
        if (!canModerate(item)) { done.accept(false); return; }
        EntityBareJid room = getRoom();
        String originalXml = item.getOriginalStanza();
        Application.getInstance().runInBackgroundUserRequest(() -> {
            boolean accepted = false;
            try {
                Message original = org.jivesoftware.smack.util.PacketParserUtils.parseStanza(originalXml);
                var accountItem = com.xabber.android.data.account.AccountManager.getInstance().getAccount(account);
                var connection = accountItem == null ? null : accountItem.getConnection();
                String id = com.xabber.xmpp.sid.UniqStanzaHelper.getStanzaId(original);
                if (room != null && original.getFrom() != null && room.equals(original.getFrom().asBareJid())
                        && id != null && !id.isEmpty() && connection != null && connection.isAuthenticated()) {
                    var disco = org.jivesoftware.smackx.disco.ServiceDiscoveryManager.getInstanceFor(connection);
                    if (disco.supportsFeature(room, com.xabber.android.data.message.MessageRetraction.MODERATE)
                            && disco.supportsFeature(room, org.jivesoftware.smackx.sid.element.StanzaIdElement.NAMESPACE)) {
                        connection.createStanzaCollectorAndSend(
                                com.xabber.android.data.message.MessageRetraction.moderate(room, id)).nextResultOrThrow();
                        accepted = true;
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception unavailable) {
                // The server can reject the request if our role changed or moderation is unavailable.
            }
            boolean result = accepted;
            Application.getInstance().runOnUiThread(() -> done.accept(result));
        });
    }

    public void receiveModeration(Message message) {
        EntityBareJid room = getRoom();
        String id = com.xabber.android.data.message.MessageRetraction.targetId(message);
        if (room == null || id == null || !room.equals(message.getFrom())
                || message.getType() != Message.Type.groupchat) return;
        Application.getInstance().runInBackgroundUserRequest(() -> {
            var item = com.xabber.android.data.account.AccountManager.getInstance().getAccount(account);
            var connection = item == null ? null : item.getConnection();
            if (connection == null || !connection.isAuthenticated()) return;
            try {
                if (!org.jivesoftware.smackx.disco.ServiceDiscoveryManager.getInstanceFor(connection)
                        .supportsFeature(room, org.jivesoftware.smackx.sid.element.StanzaIdElement.NAMESPACE)) return;
                Application.getInstance().runOnUiThread(() -> applyModeration(message, room, id));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception unavailable) {
                // Ignore room IDs when their origin cannot be verified.
            }
        });
    }

    private void applyModeration(Message moderation, EntityBareJid room, String id) {
        Realm realm = MessageDatabaseManager.getInstance().getRealmUiThread();
        MessageItem item = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .equalTo(MessageItem.Fields.STANZA_ID, id)
                .findFirst();
        if (item == null || item.isEncrypted() || item.haveAttachments()
                || item.haveForwardedMessages() || item.getOriginalStanza() == null) return;
        try {
            Message original = org.jivesoftware.smack.util.PacketParserUtils.parseStanza(item.getOriginalStanza());
            if (!com.xabber.android.data.message.MessageRetraction.matchesRoomModeration(moderation, original, room)) return;
        } catch (Exception malformed) {
            return;
        }
        realm.executeTransaction(db -> item.retractText());
        org.greenrobot.eventbus.EventBus.getDefault().post(
                new com.xabber.android.data.message.MessageUpdateEvent(account, user));
    }

    @Override
    protected String parseInnerMessage(boolean ui, Message message, Date timestamp, String parentMessageId) {
        if (message.getType() == Message.Type.error) return null;

        final org.jxmpp.jid.Jid from = message.getFrom();
        final Resourcepart resource = from.getResourceOrNull();
        String text = message.getBody();
        if (text == null) text = com.xabber.android.data.call.ConferenceInvitation.displayText(message);
        final String subject = message.getSubject();

        if (text == null) return null;
        if (subject != null) return null;

        RealmList<Attachment> attachments = HttpFileUploadManager.parseFileMessage(message);

        String uid = UUID.randomUUID().toString();
        RealmList<ForwardId> forwardIds = parseForwardedMessage(ui, message, uid);
        String originalStanza = message.toXML().toString();
        String originalFrom = message.getFrom().toString();
        boolean fromMUC = message.getType().equals(Type.groupchat);

        // forward comment (to support previous forwarded xep)
        String forwardComment = ForwardManager.parseForwardComment(message);
        if (forwardComment != null) text = forwardComment;

        // modify body with references
        Pair<String, String> bodies = ReferencesManager.modifyBodyWithReferences(message, text);
        text = bodies.first;
        String markupText = bodies.second;

        // create message with file-attachments
        if (attachments.size() > 0)
            createAndSaveFileMessage(ui, uid, resource, text, markupText, null, timestamp, getDelayStamp(message),
                    true, false, false, false, getStanzaId(message), attachments,
                    originalStanza, parentMessageId, originalFrom, fromMUC, true, null);

            // create message without attachments
        else createAndSaveNewMessage(ui, uid, resource, text, markupText, null, timestamp, getDelayStamp(message),
                true, false, false, false, getStanzaId(message),
                originalStanza, parentMessageId, originalFrom, forwardIds, fromMUC, true, null);

        return uid;
    }

    private void markMessageAsDelivered(final String messageUId, final String originalFrom, Message echo) {
        String roomId = com.xabber.xmpp.sid.UniqStanzaHelper.getStanzaId(echo);
        String roomXml = echo.toXML().toString();
        Application.getInstance().runInBackground(new Runnable() {
            @Override
            public void run() {
                try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
                realm.executeTransaction(new Realm.Transaction() {
                    @Override
                    public void execute(Realm realm) {
                        MessageItem message = realm.where(MessageItem.class)
                                .equalTo(MessageItem.Fields.UNIQUE_ID, messageUId).findFirst();
                        if (message == null) return;
                        message.setDelivered(true);
                        message.setOriginalFrom(originalFrom);
                        if (roomId != null) {
                            message.setStanzaId(roomId);
                            message.setPacketId(echo.getStanzaId());
                            message.setOriginalStanza(roomXml);
                            message.setSent(true);
                            message.setInProgress(false);
                        }
                    }
                });
                }
            }
        });
    }

    @Nullable
    private String findLocalOutgoing(String id, String body) {
        if (id == null || id.isEmpty()) return null;
        MessageItem item = MessageDatabaseManager.getInstance().getRealmUiThread().where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .equalTo(MessageItem.Fields.INCOMING, false)
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .equalTo(MessageItem.Fields.STANZA_ID, id)
                .equalTo(MessageItem.Fields.TEXT, body).findFirst();
        return item == null ? null : item.getUniqueId();
    }

    @Nullable
    private String getMessageIdIfInHistory(String stanzaId, String body, String from) {
        if (stanzaId == null) return null;
        Realm realm = MessageDatabaseManager.getInstance().getRealmUiThread();
        MessageItem message = realm
                .where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .equalTo(MessageItem.Fields.ORIGINAL_FROM, from)
                .equalTo(MessageItem.Fields.TEXT, body)
                .equalTo(MessageItem.Fields.STANZA_ID, stanzaId)
                .findFirst();
        if (message != null) return message.getUniqueId();
        else return null;
    }

    /**
     * @return Whether status change action should be added to the chat history.
     */
    private boolean showStatusChange() {
        return SettingsManager.chatsShowStatusChange() != ChatsShowStatusChange.never;
    }

    /**
     * @return Whether resource is own nickname.
     * @param resource
     */
    private boolean isSelf(Resourcepart resource) {
        return nickname != null && resource != null && nickname.equals(resource);
    }

    /**
     * Informs that the invitee has declined the invitation.
     */
    private void onInvitationDeclined(EntityBareJid from, String reason) {
        // TODO
    }

    /**
     * A occupant becomes available.
     * @param resource
     */
    private void onAvailable(Resourcepart resource) {
        if (isSelf(resource)) {
            setState(RoomState.available);
            if (multiUserChat != null) catchUpHistory(multiUserChat);
            if (isRequested()) {
                if (showStatusChange()) {
                    createAndSaveNewMessage(true, UUID.randomUUID().toString(), resource, Application.getInstance().getString(
                                    R.string.action_join_complete_to, user), null,
                            ChatAction.complete, null, null, true, true,
                            false, false, null,
                            null, null, null, null, true, false, null);
                }
                active = true;
                setRequested(false);
            }
        } else {
            if (state == RoomState.available) {
                if (showStatusChange()) {
                    newAction(resource, null, ChatAction.join, true);
                }
            }
        }
    }

    /**
     * Warning: this method should be placed with packet provider.
     *
     * @return New occupant based on presence information.
     */
    private Occupant createOccupant(Resourcepart resource, Presence presence) {
        Occupant occupant = new Occupant(resource);
        org.jxmpp.jid.Jid jid = null;
        MUCAffiliation affiliation = MUCAffiliation.none;
        MUCRole role = MUCRole.none;


        StatusMode statusMode = StatusMode.unavailable;
        String statusText = null;
        MUCUser mucUser = MUCUser.from(presence);
        if (mucUser != null) {
            MUCItem item = mucUser.getItem();
            if (item != null) {
                jid = item.getJid();
                try {
                    affiliation = item.getAffiliation();
                } catch (NoSuchElementException e) {
                }
                try {
                    role = item.getRole();
                } catch (NoSuchElementException e) {
                }
                statusMode = StatusMode.createStatusMode(presence);
                statusText = presence.getStatus();
            }
        }
        if (statusText == null) {
            statusText = "";
        }
        occupant.setJid(jid);
        occupant.setAffiliation(affiliation);
        occupant.setRole(role);
        occupant.setStatusMode(statusMode);
        occupant.setStatusText(statusText);
        return occupant;
    }

    private void onAffiliationChanged(Resourcepart resource, MUCAffiliation affiliation) {
    }

    private void onRoleChanged(Resourcepart resource, MUCRole role) {
    }

    private void onStatusChanged(Resourcepart resource, StatusMode statusMode, String statusText) {
    }

    /**
     * A occupant leaves room.
     * @param resource
     */
    private void onLeave(Resourcepart resource) {
        if (showStatusChange()) {
            newAction(resource, null, ChatAction.leave, true);
        }
        if (isSelf(resource)) {
            setState(RoomState.waiting);
            RosterManager.onContactChanged(account, user);
        }
    }

    /**
     * A occupant was kicked.
     *
     * @param resource
     * @param actor
     */
    private void onKick(Resourcepart resource, org.jxmpp.jid.Jid actor) {
        if (showStatusChange()) {
            if (actor != null) newAction(resource, actor.toString(), ChatAction.kick, true);
            else newAction(resource, "", ChatAction.kick, true);
        }
        if (isSelf(resource)) {
            MUCManager.getInstance().leaveRoom(account, getRoom());
        }
    }

    /**
     * A occupant was banned.
     *
     * @param resource
     * @param actor
     */
    private void onBan(Resourcepart resource, org.jxmpp.jid.Jid actor) {
        if (showStatusChange()) {
            newAction(resource, actor.toString(), ChatAction.ban, true);
        }
        if (isSelf(resource)) {
            MUCManager.getInstance().leaveRoom(account, getRoom());
        }
    }

    /**
     * A occupant has changed his nickname in the room.
     *
     * @param resource
     * @param newNick
     */
    private void onRename(Resourcepart resource, Resourcepart newNick) {
        if (showStatusChange()) {
            newAction(resource, newNick.toString(), ChatAction.nickname, true);
        }
    }

    /**
     * A user's membership was revoked from the room
     *
     * @param resource
     * @param actor
     */
    private void onRevoke(Resourcepart resource, org.jxmpp.jid.Jid actor) {
        if (showStatusChange()) {
            newAction(resource, actor.toString(), ChatAction.kick, true);
        }
        if (isSelf(resource)) {
            MUCManager.getInstance().leaveRoom(account, getRoom());
        }
    }

    @Override
    protected void onComplete() {
        super.onComplete();
        if (getState() == RoomState.waiting && !recoveringMembership) {
            var owner = com.xabber.android.data.account.AccountManager.getInstance().getAccount(account);
            if (owner != null && getMultiUserChat() != null && getMultiUserChat().isJoined()) {
                recoverAfterStreamResume(owner.getConnection());
                return;
            }
            rememberHistoryBoundary();
            MUCManager.getInstance().joinRoom(account, getRoom(), false);
        }
    }

    private void scheduleMembershipCheck() {
        roomHandler.removeCallbacks(checkIdleRoom);
        roomHandler.postDelayed(checkIdleRoom, ROOM_IDLE_CHECK);
    }

    private void checkIdleRoom() {
        var owner = com.xabber.android.data.account.AccountManager.getInstance().getAccount(account);
        if (owner == null || !owner.getConnection().isAuthenticated()
                || (state != RoomState.available && state != RoomState.occupation)) return;
        if (android.os.SystemClock.elapsedRealtime() - lastRoomActivity >= ROOM_IDLE_CHECK) {
            checkMembership(owner.getConnection(), false);
        }
        scheduleMembershipCheck();
    }

    public void restoreAfterAuthentication(org.jivesoftware.smack.XMPPConnection connection, boolean resumed) {
        if (!connection.isAuthenticated()) return;
        if (resumed || (state == RoomState.waiting && multiUserChat != null && multiUserChat.isJoined())) {
            recoverAfterStreamResume(connection);
        } else if (state == RoomState.waiting && !recoveringMembership) {
            rememberHistoryBoundary();
            MUCManager.getInstance().joinRoom(account, getRoom(), false);
        }
    }

    private void recoverAfterStreamResume(org.jivesoftware.smack.XMPPConnection connection) {
        checkMembership(connection, true);
    }

    private void checkMembership(org.jivesoftware.smack.XMPPConnection connection, boolean recoverHistory) {
        if (recoveringMembership || (state != RoomState.waiting && state != RoomState.available
                && state != RoomState.occupation)) return;
        if (recoverHistory) rememberHistoryBoundary();
        MultiUserChat membership = getMultiUserChat();
        if (membership == null || !membership.isJoined()) {
            if (state == RoomState.waiting) MUCManager.getInstance().joinRoom(account, getRoom(), false);
            return;
        }
        var occupant = org.jxmpp.jid.impl.JidCreate.fullFrom(getRoom(), membership.getNickname());
        recoveringMembership = true;
        Application.getInstance().runInBackgroundUserRequest(() -> {
            boolean absent = RoomArchive.selfPing(connection, occupant);
            Application.getInstance().runOnUiThread(() -> {
                recoveringMembership = false;
                if (getMultiUserChat() != membership || state == RoomState.unavailable
                        || !connection.isAuthenticated()) return;
                if (absent) {
                    setState(RoomState.waiting);
                    MUCManager.getInstance().joinRoom(account, getRoom(), false);
                } else {
                    if (state == RoomState.waiting) setState(RoomState.available);
                    if (recoverHistory) catchUpHistory(membership);
                }
            });
        });
    }

    void catchUpHistory(MultiUserChat membership) {
        if (fetchingHistory == membership) return;
        setFetchingHistory(membership);
        rememberHistoryBoundary();
        long since = historySince;
        Application.getInstance().runInBackgroundUserRequest(() -> {
                RoomArchive.fetch(membership, since, (message, stamp, archiveId) ->
                        Application.getInstance().runOnUiThread(() -> {
                            if (getMultiUserChat() == membership
                                    && (state == RoomState.available || state == RoomState.occupation)) {
                                receivePacket(user, message, false, stamp, archiveId);
                            }
                        }));
                Application.getInstance().runOnUiThread(() -> {
                    if (fetchingHistory == membership) setFetchingHistory(null);
                });
        });
    }

    void rememberHistoryBoundary() {
        if (historySince >= 0) return;
        Realm realm = MessageDatabaseManager.getInstance().getRealmUiThread();
        var history = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .isNull(MessageItem.Fields.ACTION);
        Number live = history.isNull(MessageItem.Fields.DELAY_TIMESTAMP).max(MessageItem.Fields.TIMESTAMP);
        Number delayed = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, user.toString())
                .isNull(MessageItem.Fields.PARENT_MESSAGE_ID)
                .isNull(MessageItem.Fields.ACTION)
                .max(MessageItem.Fields.DELAY_TIMESTAMP);
        historySince = Math.max(live == null ? 0 : live.longValue(), delayed == null ? 0 : delayed.longValue());
    }

    @Override
    protected void onDisconnect() {
        super.onDisconnect();
        historySince = -1;
        if (fetchingHistory != null) setFetchingHistory(null);
        if (state != RoomState.unavailable) {
            rememberHistoryBoundary();
            setState(RoomState.waiting);
        }
    }
}
