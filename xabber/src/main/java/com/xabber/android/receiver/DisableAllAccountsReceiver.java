package com.xabber.android.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;

public final class DisableAllAccountsReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        var application = Application.getInstance();
        if (application.isInitialized() && !application.isClosing()) {
            AccountManager.getInstance().disableAllAccounts();
        }
    }
}
