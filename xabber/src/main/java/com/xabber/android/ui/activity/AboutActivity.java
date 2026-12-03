/*
 * Copyright (c) 2013, Redsolution LTD. All rights reserved.
 * Modified for xabber-ng, 2026. SPDX-License-Identifier: GPL-3.0-only
 * This program is distributed without any warranty. See LICENSE.
 */
package com.xabber.android.ui.activity;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.Toolbar;

import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.Application;

/** Product identity and preserved upstream attribution. */
public class AboutActivity extends ManagedActivity {
    public static Intent createIntent(Context context) {
        return new Intent(context, AboutActivity.class);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark
                ? R.style.ThemeDark : R.style.Theme);
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        setContentView(R.layout.activity_about);

        Toolbar toolbar = findViewById(R.id.toolbar_default);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_left);
        if (toolbar.getNavigationIcon() != null) {
            android.content.res.TypedArray values = obtainStyledAttributes(
                    new int[]{android.R.attr.textColorPrimary});
            int tint = values.getColor(0, 0xFF18233A);
            values.recycle();
            toolbar.getNavigationIcon().mutate().setTint(tint);
        }
        toolbar.setNavigationContentDescription(R.string.ng_back);
        toolbar.setNavigationOnClickListener(view -> finish());
        ((TextView) findViewById(R.id.about_version))
                .setText(Application.getInstance().getVersionName());
        findViewById(R.id.about_github).setOnClickListener(view -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/redsolution/xabber-android")));
            } catch (ActivityNotFoundException ignored) {
                Toast.makeText(this, R.string.ng_cannot_open_link, Toast.LENGTH_LONG).show();
            }
        });
    }
}
