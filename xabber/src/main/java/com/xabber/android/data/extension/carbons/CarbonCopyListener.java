package com.xabber.android.data.extension.carbons;


import com.xabber.android.data.Application;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.extension.chat_markers.ChatMarkerManager;
import com.xabber.android.data.extension.cs.ChatStateManager;
import com.xabber.android.data.message.MessageManager;

import org.jivesoftware.smack.packet.Message;
import org.jivesoftware.smackx.carbons.CarbonCopyReceivedListener;
import org.jivesoftware.smackx.carbons.packet.CarbonExtension;

class CarbonCopyListener implements CarbonCopyReceivedListener {

    private static final String LOG_TAG = CarbonCopyListener.class.getSimpleName();

    @SuppressWarnings("WeakerAccess")
    AccountJid account;

    CarbonCopyListener(AccountJid account) {
        this.account = account;
    }

    @Override
    public void onCarbonCopyReceived(final CarbonExtension.Direction direction,
                                     final Message carbonCopy, Message wrappingMessage) {
        if (!com.xabber.xmpp.security.MessageTrust.isCarbonFor(
                account.getFullJid(), wrappingMessage, carbonCopy, direction)) return;
        Application.getInstance().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (Application.getInstance().isClosing()) return;
                com.xabber.android.data.message.ReceiptManager.getInstance().processVerifiedCarbon(account,carbonCopy,direction);
                MessageManager.getInstance().processCarbonsMessage(account, carbonCopy, direction);
                ChatMarkerManager.getInstance().processCarbonsMessage(account, carbonCopy, direction);
                ChatStateManager.getInstance().processCarbonsMessage(account, carbonCopy, direction);
            }
        });
    }
}
