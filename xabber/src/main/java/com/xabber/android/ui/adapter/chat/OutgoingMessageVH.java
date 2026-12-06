package com.xabber.android.ui.adapter.chat;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import androidx.annotation.StyleRes;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.xabber.android.R;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.utils.Utils;

public class OutgoingMessageVH extends FileMessageVH {

    OutgoingMessageVH(View itemView, MessageClickListener messageListener,
                      MessageLongClickListener longClickListener,
                      FileListener fileListener, @StyleRes int appearance) {
        super(itemView, messageListener, longClickListener, fileListener, appearance);
    }

    public void bind(MessageItem messageItem, MessagesAdapter.MessageExtraData extraData) {
        super.bind(messageItem, extraData);

        final Context context = extraData.getContext();
        boolean needTail = extraData.isNeedTail();

        setStatusIcon(messageItem);

        android.widget.ImageView avatar = itemView.findViewById(R.id.avatar);
        boolean avatars = extraData.isMuc() || extraData.getGroupchatUser() != null
                ? com.xabber.android.data.SettingsManager.chatsShowAvatarsMUC()
                : com.xabber.android.data.SettingsManager.chatsShowAvatars();
        avatar.setVisibility(!avatars ? View.GONE : needTail ? View.VISIBLE : View.INVISIBLE);
        if (avatars && needTail) avatar.setImageDrawable(com.xabber.android.data.extension.avatar.AvatarManager
                .getInstance().getAccountAvatar(messageItem.getAccount()));

        // setup PROGRESS
        progressBar.setVisibility(messageItem.isInProgress() ? View.VISIBLE : View.GONE);

        // setup FORWARDED
        boolean haveForwarded = messageItem.haveForwardedMessages();
        if (haveForwarded) {
            setupForwarded(messageItem, extraData);

            LinearLayout.LayoutParams forwardedParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);

            forwardedParams.setMargins(
                    Utils.dipToPx(1f, context),
                    Utils.dipToPx(2f, context),
                    Utils.dipToPx(needTail ? 11f : 12f, context),
                    Utils.dipToPx(0f, context));

            forwardLayout.setLayoutParams(forwardedParams);
        } else forwardLayout.setVisibility(View.GONE);

        // setup BACKGROUND
        Drawable shadowDrawable = context.getResources().getDrawable(
                haveForwarded ? (needTail ? R.drawable.fwd_out_shadow : R.drawable.fwd_shadow)
                        : (needTail ? R.drawable.msg_out_shadow : R.drawable.msg_shadow));
        shadowDrawable.setColorFilter(context.getResources().getColor(R.color.black), PorterDuff.Mode.MULTIPLY);
        messageBalloon.setBackgroundDrawable(context.getResources().getDrawable(
                haveForwarded ? (needTail ? R.drawable.fwd_out : R.drawable.fwd)
                            : (needTail ? R.drawable.ng_bubble_in : R.drawable.ng_bubble_middle)));
        messageShadow.setBackgroundDrawable(haveForwarded ? shadowDrawable : null);

        // setup BALLOON margins
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);

        layoutParams.setMargins(
                Utils.dipToPx(6f, context),
                Utils.dipToPx(haveForwarded ? 0f : 1f, context),
                Utils.dipToPx(haveForwarded ? (needTail ? 2f : 11f) : 6f, context),
                Utils.dipToPx(needTail ? 4f : 1f, context));
        messageShadow.setLayoutParams(layoutParams);
        alignAvatarWithBubble(avatar, null, layoutParams.bottomMargin);

        // setup MESSAGE padding
        boolean compactMedia = !haveForwarded && (messageItem.isImage() || messageItem.haveAttachments());
        messageBalloon.setPadding(
                Utils.dipToPx(compactMedia ? 3f : 12f, context),
                Utils.dipToPx(compactMedia ? 2f : 6f, context),
                Utils.dipToPx(haveForwarded && needTail ? 20f : (compactMedia ? 3f : 12f), context),
                Utils.dipToPx(compactMedia ? 2f : 6f, context));

        // setup BACKGROUND COLOR
        TypedValue typedValue = new TypedValue();
        context.getTheme().resolveAttribute(R.attr.chat_input_background, typedValue, true);
        int accountColor = com.xabber.android.ui.color.ColorManager.getInstance()
                .getAccountPainter().getAccountMainColor(messageItem.getAccount());
        boolean dark = com.xabber.android.data.SettingsManager.interfaceTheme()
                == com.xabber.android.data.SettingsManager.InterfaceTheme.dark;
        int bubbleColor = androidx.core.graphics.ColorUtils.blendARGB(
                typedValue.data, accountColor, dark ? 0.53f : 0.24f);
        setUpMessageBalloonBackground(messageBalloon, android.content.res.ColorStateList.valueOf(bubbleColor));

        // subscribe for FILE UPLOAD PROGRESS
        itemView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
                subscribeForUploadProgress(context);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                unsubscribeAll();
            }
        });
    }

    void setStatusIcon(MessageItem messageItem) {
        statusIcon.setVisibility(View.VISIBLE);
        progressBar.setVisibility(View.GONE);

        boolean isFileUploadInProgress = MessageItem.isUploadFileMessage(messageItem);

        if (isFileUploadInProgress)
            progressBar.setVisibility(View.VISIBLE);

        int messageIcon = R.drawable.ic_message_not_sent_14dp;

        if (messageItem.isError()) {
            messageIcon = R.drawable.ic_message_has_error_14dp;
        } else if (!isFileUploadInProgress && !messageItem.isSent()) {
            messageIcon = R.drawable.ic_message_not_sent_14dp;
        } else if (messageItem.isDisplayed() || messageItem.isReceivedFromMessageArchive()) {
            messageIcon = R.drawable.ic_message_displayed;
        } else if (messageItem.isDelivered() || messageItem.isForwarded()) {
            messageIcon = R.drawable.ic_message_delivered_14dp;
        } else if (messageItem.isSent()) {
            messageIcon = R.drawable.ic_message_acknowledged_14dp;
        }

        if (messageIcon != 0) statusIcon.setImageResource(messageIcon);
        else statusIcon.setVisibility(View.INVISIBLE);
    }
}
