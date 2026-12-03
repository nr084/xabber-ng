/*
 * Copyright (c) 2017, Redsolution LTD. All rights reserved.
 * Modified for xabber-ng, 2026. SPDX-License-Identifier: GPL-3.0-only
 */
package com.xabber.android.ui.activity;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.ui.preferences.PreferenceEditor;

/** An account-provider-neutral first run screen. */
public class TutorialActivity extends ManagedActivity {
    public static Intent createIntent(Context context) {
        return new Intent(context, TutorialActivity.class);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        setTheme(SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark
                ? R.style.ThemeDark : R.style.Theme);
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;

        setContentView(R.layout.activity_tutorial);
        findViewById(R.id.ng_add_account).setOnClickListener(view ->
                startActivity(AccountAddActivity.createIntent(this)));
        findViewById(R.id.ng_settings).setOnClickListener(view ->
                startActivity(PreferenceEditor.createIntent(this)));
        findViewById(R.id.ng_learn_xmpp).setOnClickListener(view -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://xmpp.org/about/")));
            } catch (ActivityNotFoundException ignored) {
                Toast.makeText(this, R.string.ng_cannot_open_link, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        if (AccountManager.getInstance().hasAccounts()) {
            Intent intent = ContactListActivity.createIntent(this);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        }
    }
}
