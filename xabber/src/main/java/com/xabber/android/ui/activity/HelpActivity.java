/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.TypedValue;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.appcompat.widget.Toolbar;

import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;

public final class HelpActivity extends ManagedActivity {
    private WebView manual;

    public static Intent createIntent(Context context) {
        return new Intent(context, HelpActivity.class);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark
                ? R.style.ThemeDark : R.style.Theme);
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;

        setContentView(R.layout.activity_help);
        Toolbar toolbar = findViewById(R.id.help_toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_left);
        if (toolbar.getNavigationIcon() != null) {
            var color = obtainStyledAttributes(new int[]{android.R.attr.textColorPrimary});
            toolbar.getNavigationIcon().mutate().setTint(color.getColor(0, 0xFF18233A));
            color.recycle();
        }
        toolbar.setNavigationContentDescription(R.string.ng_back);
        toolbar.setNavigationOnClickListener(view -> finish());

        manual = findViewById(R.id.help_manual);
        String language = getResources().getConfiguration().getLocales().get(0).getLanguage();
        String page = "file:///android_asset/manual/" + ("ru".equals(language) ? "ru" : "en") + ".html";
        TypedValue lightTheme = new TypedValue();
        boolean light = getTheme().resolveAttribute(android.R.attr.isLightTheme, lightTheme, true)
                && lightTheme.data != 0;
        manual.setBackgroundColor(light ? 0xFFF6F7FB : 0xFF151B27);
        manual.getSettings().setBlockNetworkLoads(true);
        manual.getSettings().setAllowFileAccess(false);
        manual.getSettings().setAllowContentAccess(false);
        manual.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !page.equals(request.getUrl().buildUpon().fragment(null).build().toString());
            }
        });
        if (savedInstanceState == null || manual.restoreState(savedInstanceState) == null) {
            manual.loadUrl(page);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (manual != null) manual.saveState(outState);
    }

    @Override
    protected void onDestroy() {
        if (manual != null) {
            ((android.view.ViewGroup) manual.getParent()).removeView(manual);
            manual.destroy();
            manual = null;
        }
        super.onDestroy();
    }
}
