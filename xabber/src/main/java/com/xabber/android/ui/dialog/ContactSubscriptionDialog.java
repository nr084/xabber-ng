package com.xabber.android.ui.dialog;

import androidx.appcompat.app.AlertDialog;
import android.app.DialogFragment;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import com.xabber.android.data.message.MessageUpdateEvent;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.NetworkException;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.roster.PresenceManager;

public class ContactSubscriptionDialog extends BaseContactDialog {

    public static DialogFragment newInstance(AccountJid account, UserJid contact) {
        DialogFragment fragment = new ContactSubscriptionDialog();
        setArguments(account, contact, fragment);
        return fragment;
    }

    @Override
    protected int getDialogTitleTextResource() {
        return R.string.subscription_request_message;
    }

    @Override
    protected String getMessage() {
        return getString(R.string.contact_subscribe_confirm, getAccount().getFullJid().asBareJid().toString());
    }

    @Override
    protected int getNegativeButtonTextResource() {
        return R.string.decline_contact;
    }

    @Override
    protected int getPositiveButtonTextResource() {
        return R.string.accept_contact;
    }

    @Override
    protected Integer getNeutralButtonTextResourceOrNull() {
        return null;
    }

    @Override
    protected void onPositiveButtonClick() {
        onAccept();
    }

    @Override
    protected void onNegativeButtonClick() {
        onDecline();
    }

    @Override
    protected void onNeutralButtonClick() {

    }

    @Override
    public void onStart() {
        super.onStart();
        EventBus.getDefault().register(this);
        AlertDialog dialog = (AlertDialog) getDialog();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> onAccept());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(view -> onDecline());
        dismissIfAnswered();
    }

    @Override
    public void onStop() {
        EventBus.getDefault().unregister(this);
        super.onStop();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onMessageUpdate(MessageUpdateEvent event) {
        if (getAccount().equals(event.getAccount())
                && getContact().getBareUserJid().equals(event.getUser())) {
            dismissIfAnswered();
        }
    }

    private void dismissIfAnswered() {
        if (!PresenceManager.getInstance().hasSubscriptionRequest(getAccount(), getContact())) {
            dismissAllowingStateLoss();
        }
    }

    public void onAccept() {
        answer(true);
    }

    public void onDecline() {
        answer(false);
    }

    private void answer(boolean accept) {
        AlertDialog dialog = (AlertDialog) getDialog();
        var positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        var negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        positive.setEnabled(false);
        negative.setEnabled(false);
        AccountJid account = getAccount();
        UserJid contact = getContact();
        Application app = Application.getInstance();
        app.runInBackgroundUserRequest(() -> {
            try {
                PresenceManager.getInstance().answerSubscription(account, contact, accept);
            } catch (NetworkException failure) {
                app.onError(failure);
                app.runOnUiThread(() -> {
                    positive.setEnabled(true);
                    negative.setEnabled(true);
                });
            }
        });
    }
}
