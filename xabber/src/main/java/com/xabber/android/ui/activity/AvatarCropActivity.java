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
        var title = (android.widget.TextView) findViewById(R.id.avatar_crop_title);
        title.setTextColor(light ? 0xFF1D293D : 0xFFF0F4FF);
        ViewCompat.setAccessibilityHeading(title, true);
        ((android.widget.TextView) findViewById(R.id.avatar_crop_hint))
                .setTextColor(light ? 0xFF4D5C74 : 0xFFB2BFD5);
        styleAction(R.id.btn_cancel, light ? 0xFFE2E9F4 : 0xFF27354D,
                light ? 0xFF263752 : 0xFFE1E9FD);
        styleAction(R.id.btn_done, light ? 0xFF244E89 : 0xFFB7CCFF,
                light ? Color.WHITE : 0xFF192E56);
        ViewCompat.setOnApplyWindowInsetsListener(content, (view, insets) -> {
            var bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.requestApplyInsets(content);
    }

    private void styleAction(int id, int fill, int foreground) {
        var button = (android.widget.Button) findViewById(id);
        var shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(15 * getResources().getDisplayMetrics().density);
        var ripple = android.content.res.ColorStateList.valueOf((foreground & 0x00FFFFFF) | 0x29000000);
        button.setBackgroundTintList(null);
        button.setBackground(new android.graphics.drawable.RippleDrawable(ripple, shape, null));
        button.setTextColor(foreground);
        button.setTextSize(15);
        button.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        button.setStateListAnimator(null);
    }
}
