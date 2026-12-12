package com.xabber.android.ui.adapter.chat;

import android.content.Context;
import android.view.View;

import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.message.ChatAction;
import com.xabber.android.data.roster.RosterManager;
import com.xabber.android.utils.StringUtils;

import java.util.Date;

public class ActionMessageVH extends BasicMessageVH {
    private final android.content.res.ColorStateList defaultTextColors;

    public ActionMessageVH(View itemView) {
        super(itemView);
        defaultTextColors = messageText.getTextColors();
    }

    public void bind(MessageItem messageItem, Context context, AccountJid account, boolean isMUC) {
        ChatAction action = MessageItem.getChatAction(messageItem);
        switch (action) {
            case otr_verified, otr_encryption, otr_plain, otr_finish -> {
                boolean dark = com.xabber.android.data.SettingsManager.interfaceTheme()
                        == com.xabber.android.data.SettingsManager.InterfaceTheme.dark;
                int color = com.xabber.android.ui.helper.EncryptionColors.forProtocol(
                        com.xabber.android.data.message.MessageEncryption.OTR, dark);
                messageText.setTextColor(androidx.core.content.ContextCompat.getColor(context, color));
            }
            default -> messageText.setTextColor(defaultTextColors);
        }
        String time = StringUtils.getSmartTimeText(context, new Date(messageItem.getTimestamp()));

        String name;
        if (isMUC) {
            name = messageItem.getResource().toString();
        } else {
            name = RosterManager.getInstance().getBestContact(account, messageItem.getUser()).getName();
        }
        messageText.setText(time + ": "
                + action.getText(context, name, MessageItem.getSpannable(messageItem).toString()));
    }
}
