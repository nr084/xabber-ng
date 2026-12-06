package com.xabber.android.ui.activity;

import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.soundcloud.android.crop.CropImageActivity;
import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;

/** Applies the app theme behind the platform bars and insets the crop controls. */
public final class AvatarCropActivity extends CropImageActivity {
    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean light = SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.light;
        int background = getColor(light ? R.color.avatar_crop_surface_light : R.color.avatar_crop_surface_dark);
        var window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(light && Build.VERSION.SDK_INT < 26 ? Color.BLACK : Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        var controller = WindowCompat.getInsetsController(window, window.getDecorView());
        controller.setAppearanceLightStatusBars(light);
        controller.setAppearanceLightNavigationBars(light);
        View content = findViewById(android.R.id.content);
        content.setBackgroundColor(background);
        findViewById(R.id.done_cancel_bar).setBackgroundColor(background);
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(content);
    }
}
