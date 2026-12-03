package com.xabber.android.ui.activity;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.xabber.android.R;

/** A deliberately database-independent recovery screen. It never resets or deletes data. */
public final class StorageRecoveryActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().getDecorView().setBackgroundColor(Color.rgb(15, 23, 42));
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(false);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_VERTICAL);
        int spacing = (int) (24 * getResources().getDisplayMetrics().density);
        content.setPadding(spacing, spacing, spacing, spacing);
        scroll.addView(content);

        TextView brand = text("xabber-ng", 17, Color.rgb(94, 234, 212));
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        content.addView(brand);
        TextView title = text(getString(R.string.ng_storage_title), 28, Color.WHITE);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(0, spacing, 0, spacing / 2);
        content.addView(title);
        TextView explanation = text(getString(R.string.ng_storage_explanation), 17, Color.rgb(203, 213, 225));
        explanation.setLineSpacing(spacing / 4f, 1f);
        content.addView(explanation);
        TextView instructions = text(getString(R.string.ng_storage_instructions), 16, Color.rgb(203, 213, 225));
        instructions.setPadding(0, spacing, 0, spacing);
        instructions.setLineSpacing(spacing / 4f, 1f);
        content.addView(instructions);

        Button settings = new Button(this);
        settings.setText(R.string.ng_storage_settings);
        settings.setAllCaps(false);
        settings.setOnClickListener(view -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        content.addView(settings);
        Button close = new Button(this);
        close.setText(R.string.ng_storage_close);
        close.setAllCaps(false);
        close.setOnClickListener(view -> finishAndRemoveTask());
        content.addView(close);

        setContentView(scroll);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(scroll);
    }

    private TextView text(String value, int sizeSp, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        return view;
    }
}
