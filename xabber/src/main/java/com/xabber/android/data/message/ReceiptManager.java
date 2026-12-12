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

import com.xabber.android.data.Application;
import com.xabber.android.data.NetworkException;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.connection.ConnectionItem;
import com.xabber.android.data.connection.StanzaSender;
import com.xabber.android.data.connection.listeners.OnPacketListener;
import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.log.LogManager;

import org.greenrobot.eventbus.EventBus;
import org.jivesoftware.smack.ConnectionCreationListener;
import org.jivesoftware.smack.XMPPConnection;
import org.jivesoftware.smack.XMPPConnectionRegistry;
import org.jivesoftware.smack.packet.ExtensionElement;
import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smack.packet.Stanza;
import org.jivesoftware.smack.packet.StanzaError;
import org.jivesoftware.smackx.receipts.DeliveryReceipt;
import org.jivesoftware.smackx.receipts.DeliveryReceiptManager;
import org.jivesoftware.smackx.receipts.DeliveryReceiptRequest;
import org.jivesoftware.smackx.receipts.ReceiptReceivedListener;
import org.jxmpp.jid.Jid;

import io.realm.Realm;

/**
 * Manage message receive receipts as well as error replies.
 *
 * @author alexander.ivanov
 */
public class ReceiptManager implements OnPacketListener {

    private static ReceiptManager instance;

    static {
        // TODO: change to ifSubscribed when isSubscribedToMyPresence will work and problem with thread element will be solved
        DeliveryReceiptManager.setDefaultAutoReceiptMode(DeliveryReceiptManager.AutoReceiptMode.disabled);

    }

    public static ReceiptManager getInstance() {
        if (instance == null) {
            instance = new ReceiptManager();
        }

        return instance;
    }

    private ReceiptManager() { }

    @Override
    public void onStanza(ConnectionItem connection, Stanza packet) {
        if (com.xabber.android.data.extension.omemo.OmemoSessions.containsEncrypted(packet)) return;
        processReceipt(connection, packet);
    }

    /** Applies the original request only after the encrypted body has been authenticated. */
    public void onDecryptedMessage(ConnectionItem connection, Message original) {
        processReceipt(connection, original);
    }

    private void processReceipt(ConnectionItem connection, Stanza packet) {
        if (!(connection instanceof AccountItem)) {
            return;
        }
        final AccountJid account = ((AccountItem) connection).getAccount();
        final Jid from = packet.getFrom();
        if (from == null) {
            return;
        }
        if (!(packet instanceof Message)) {
            return;
        }
        final Message message = (Message) packet;
        if (message.getTo() != null && !message.getTo().asBareJid().equals(account.getFullJid().asBareJid())) return;
        if (message.getType() == Message.Type.groupchat || !from.isEntityJid()) return;
        DeliveryReceipt received = DeliveryReceipt.from(message);
        if (received != null && com.xabber.xmpp.security.MessageTrust.isAcknowledgementFor(
                account.getFullJid(), message)) {
            markAsDelivered(account, from, received.getId());
            return;
        }
        if (message.getType() == Message.Type.error) {
            Application.getInstance().runInBackgroundUserRequest(new Runnable() {
                @Override
                public void run() {
                    markAsError(account, message);
                }
            });
        } else {
            // TODO setDefaultAutoReceiptMode should be used
            for (ExtensionElement packetExtension : message.getExtensions()) {
                if (packetExtension instanceof DeliveryReceiptRequest) {
                    // XEP-0184 acknowledges the original stanza id, not a server SID.
                    String id = message.getStanzaId();
                    if (id == null) {
                        continue;
                    }
                    Message receipt = new Message(from);
                    receipt.addExtension(new DeliveryReceipt(id));
                    // the key problem is Thread - smack does not keep it in auto reply
                    if (message.getThread() != null && !message.getThread().isEmpty()) receipt.setThread(message.getThread());
                    receipt.setType(Message.Type.chat);
                    try {
                        StanzaSender.sendStanza(account, receipt);
                    } catch (NetworkException e) {
                        LogManager.exception(this, e);
                    }
                }
            }
        }
    }

    /** The caller has already authenticated the enclosing carbon copy. */
    public void processVerifiedCarbon(AccountJid account, Message message,
            org.jivesoftware.smackx.carbons.packet.CarbonExtension.Direction direction) {
        if (direction != org.jivesoftware.smackx.carbons.packet.CarbonExtension.Direction.received
                || !com.xabber.xmpp.security.MessageTrust.isAcknowledgementFor(account.getFullJid(),message)) return;
        DeliveryReceipt receipt=DeliveryReceipt.from(message);
        if(receipt!=null) Application.getInstance().runInBackgroundUserRequest(() -> markAsDelivered(account,message.getFrom(),receipt.getId()));
    }

    private void markAsError(final AccountJid account, final Message message) {
        Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm();
        realm.beginTransaction();
        MessageItem first = realm.where(MessageItem.class)
                .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                .equalTo(MessageItem.Fields.USER, message.getFrom().asBareJid().toString())
                .equalTo(MessageItem.Fields.INCOMING, false)
                .equalTo(MessageItem.Fields.STANZA_ID, message.getStanzaId()).findFirst();
        if (first != null) {
            first.setError(true);
            StanzaError error = message.getError();
            if (error != null) {
                String errorStr = error.toString();
                String descr = error.getDescriptiveText(null);
                first.setErrorDescription(errorStr + "\n" + descr);
            }
        }
        realm.commitTransaction();
        realm.close();
        EventBus.getDefault().post(new MessageUpdateEvent(account));
    }

    private void markAsDelivered(final AccountJid account, final Jid from, final String receiptId) {
        if (receiptId == null || receiptId.isEmpty() || from == null) return;
        try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
            MessageItem first = realm.where(MessageItem.class)
                    .equalTo(MessageItem.Fields.ACCOUNT, account.toString())
                    .equalTo(MessageItem.Fields.USER, from.asBareJid().toString())
                    .equalTo(MessageItem.Fields.INCOMING, false)
                    .equalTo(MessageItem.Fields.STANZA_ID, receiptId).findFirst();
            if (first == null) return;
            realm.executeTransaction(db -> first.setDelivered(true));
        }
        EventBus.getDefault().post(new MessageUpdateEvent(account));
    }
}
