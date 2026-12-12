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
package com.xabber.android.ui.activity;

import androidx.appcompat.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Build;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.xabber.android.R;
import com.xabber.android.data.ActivityManager;
import com.xabber.android.data.account.AccountErrorEvent;
import com.xabber.android.data.xaccount.XabberAccountManager;
import com.xabber.android.ui.dialog.AccountEnterPassDialog;
import com.xabber.android.ui.dialog.AccountErrorDialogFragment;
import com.xabber.android.ui.helper.PermissionsRequester;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import static com.xabber.android.data.account.AccountErrorEvent.Type.CONNECTION;

/**
 * Base class for all Activities.
 * <p/>
 * Adds custom activity logic.
 *
 * @author alexander.ivanov
 */
public abstract class ManagedActivity extends AppCompatActivity {

    private View insetContent;

    protected final void registerBackAction(Runnable action) {
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { action.run(); }
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (com.xabber.android.data.Application.getInstance().hasStorageInitializationFailed()) {
            super.onCreate(null);
            super.startActivity(new Intent(this, StorageRecoveryActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        if (!(this instanceof LoadActivity)
                && !com.xabber.android.data.Application.getInstance().isInitialized()
                && !com.xabber.android.data.Application.getInstance().isClosing()) {
            // After process death Android can restore any screen, including its fragments.
            // Do not restore database-backed UI until encrypted storage is available.
            super.onCreate(null);
            Intent resume = new Intent(getIntent()).setClass(this, getClass());
            super.startActivity(LoadActivity.createIntent(this, resume));
            finish();
            return;
        }
        ActivityManager.getInstance().onCreate(this);
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 35) {
            WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
            boolean light = com.xabber.android.data.SettingsManager.interfaceTheme()
                    == com.xabber.android.data.SettingsManager.InterfaceTheme.light;
            WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                    .setAppearanceLightStatusBars(light);
        }
    }

    @Override
    public void onContentChanged() {
        super.onContentChanged();
        if (Build.VERSION.SDK_INT < 35) return;
        View content = findViewById(android.R.id.content);
        if (content == null || content == insetContent) return;
        insetContent = content;
        final int left = content.getPaddingLeft();
        final int top = content.getPaddingTop();
        final int right = content.getPaddingRight();
        final int bottom = content.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets keyboard = windowInsets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(left + bars.left, top + bars.top, right + bars.right,
                    bottom + Math.max(bars.bottom, keyboard.bottom));
            // Legacy layouts contain fitsSystemWindows: consuming here prevents double padding.
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(content);
    }

    @Override
    protected void onResume() {
        if (com.xabber.android.data.Application.getInstance().hasStorageInitializationFailed()) {
            super.onResume();
            super.startActivity(new Intent(this, StorageRecoveryActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        EventBus.getDefault().register(this);
        ActivityManager.getInstance().onResume(this);
        super.onResume();
        if (this instanceof AccountAddActivity) {
            PermissionsRequester.offerNotificationPermission(this);
        } else if (this instanceof ContactListActivity || this instanceof AccountActivity) {
            if (!PermissionsRequester.offerNotificationPermission(this)) {
                offerConnectionPermissions();
            }
        }
    }

    private void offerConnectionPermissions() {
        if (PermissionsRequester.offerLocalNetworkPermission(this)) return;
        if (this instanceof ContactListActivity && !isFinishing()
                && !com.xabber.android.data.account.AccountManager.getInstance().getEnabledAccounts().isEmpty()
                && !com.xabber.android.data.SettingsManager.isBatteryOptimizationDisableSuggested()
                && com.xabber.android.ui.helper.BatteryHelper.isOptimizingBattery()
                && getFragmentManager().findFragmentByTag("battery_optimization") == null) {
            com.xabber.android.ui.dialog.BatteryOptimizationDisableDialog.newInstance()
                    .show(getFragmentManager(), "battery_optimization");
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PermissionsRequester.REQUEST_PERMISSION_LOCAL_NETWORK
                && PermissionsRequester.isPermissionGranted(grantResults)) {
            com.xabber.android.data.Application.getInstance().runInBackgroundUserRequest(() ->
                    com.xabber.android.data.account.AccountManager.getInstance().wakeUp());
        }
        if (requestCode == PermissionsRequester.REQUEST_PERMISSION_NOTIFICATIONS
                && (this instanceof ContactListActivity || this instanceof AccountActivity)) {
            offerConnectionPermissions();
        }
    }

    @Override
    protected void onPause() {
        if (EventBus.getDefault().isRegistered(this)) EventBus.getDefault().unregister(this);
        ActivityManager.getInstance().onPause(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        ActivityManager.getInstance().onDestroy(this);
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        ActivityManager.getInstance().onNewIntent(this, intent);
        super.onNewIntent(intent);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        ActivityManager.getInstance().onActivityResult(this, requestCode,
                resultCode, data);
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void startActivity(Intent intent) {
        ActivityManager.getInstance().updateIntent(this, intent);
        super.startActivity(intent);
    }

    @Override
    public void startActivityForResult(Intent intent, int requestCode) {
        ActivityManager.getInstance().updateIntent(this, intent);
        super.startActivityForResult(intent, requestCode);
    }

    @Subscribe(sticky = true)
    public void onAuthErrorEvent(AccountErrorEvent accountErrorEvent) {
        if (!accountErrorEvent.getType().equals(CONNECTION)) {
            // show enter pass dialog
            AccountEnterPassDialog.newInstance(accountErrorEvent)
                    .show(getFragmentManager(), AccountEnterPassDialog.class.getSimpleName());
        } else {
            // show error dialog
            AccountErrorDialogFragment.newInstance(accountErrorEvent)
                    .show(getFragmentManager(), AccountErrorDialogFragment.class.getSimpleName());
        }
        EventBus.getDefault().removeStickyEvent(accountErrorEvent);
    }

    @Subscribe(sticky = true, threadMode = ThreadMode.MAIN)
    public void onXabberAccountDeleted(XabberAccountManager.XabberAccountDeletedEvent event) {
        showAlert(getString(R.string.account_deleted));
    }

    public void showAlert(String message) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setMessage(message)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        EventBus.getDefault().removeStickyEvent(XabberAccountManager.XabberAccountDeletedEvent.class);
                    }
                });
        Dialog dialog = builder.create();
        dialog.show();
    }

}
