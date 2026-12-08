package com.xabber.android.ui.dialog;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.widget.NestedScrollView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.tabs.TabLayout;
import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.utils.Utils;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.function.Consumer;

public final class StickerPickerDialog extends BottomSheetDialog {
    private static final int[][] TAB_STATES = {{android.R.attr.state_selected}, {}};
    private static final String[][] PACKS = {
            {"👋", "👍", "🎉", "💛", "😎", "🙌"},
            {"🚀", "🪐", "🌙", "🌟", "🛸", "☄️"}
    };
    private static final int[][] PALETTES = {
            {0xFF6950A1, 0xFF326D8C, 0xFF963A69, 0xFF97630E, 0xFF315783, 0xFF386A52},
            {0xFF433E90, 0xFF8A4F69, 0xFF3B5D9C, 0xFF8D561B, 0xFF306B68, 0xFF944B3D}
    };

    public StickerPickerDialog(Context context, Consumer<Sticker> selected) {
        super(context, SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark
                ? R.style.NgStickerSheet_Dark : R.style.NgStickerSheet_Light);
        Context themed = getContext();
        boolean dark = SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark;
        int heading = themed.getColor(dark ? R.color.ng_dark_text : R.color.ng_light_text);
        int subdued = dark ? 0xFFA8B5CB : 0xFF53627D;
        int track = dark ? 0xFF222E42 : 0xFFEEF2F8;
        int active = dark ? 0xFF354D76 : 0xFFDCE8FE;
        int activeText = dark ? 0xFFEBF2FF : 0xFF24457A;
        LinearLayout content = new LinearLayout(themed);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(9), dp(20), dp(16));

        View handle = new View(themed);
        handle.setBackground(rounded(dark ? 0xFF586880 : 0xFFB7C4D8, 2));
        var handleSize = new LinearLayout.LayoutParams(dp(32), dp(4));
        handleSize.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(handle, handleSize);

        LinearLayout header = new LinearLayout(themed);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, dp(7), 0, dp(6));
        TextView title = new TextView(themed);
        title.setText(R.string.ng_stickers);
        title.setTextColor(heading);
        title.setTextSize(22);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        androidx.core.view.ViewCompat.setAccessibilityHeading(title, true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton close = new ImageButton(themed);
        close.setContentDescription(themed.getString(R.string.ng_close_stickers));
        close.setImageResource(R.drawable.ic_close);
        close.setImageTintList(ColorStateList.valueOf(subdued));
        close.setScaleType(ImageButton.ScaleType.CENTER);
        close.setBackground(new RippleDrawable(ColorStateList.valueOf(0x287F91AC), null,
                rounded(Color.WHITE, 20)));
        close.setOnClickListener(view -> dismiss());
        header.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        content.addView(header);

        TabLayout packs = new TabLayout(themed);
        packs.setBackground(rounded(track, 16));
        packs.setSelectedTabIndicatorHeight(0);
        packs.setTabRippleColor(ColorStateList.valueOf(0x187F91AC));
        packs.addTab(makePackTab(packs, R.string.ng_stickers_mood, subdued, active, activeText));
        packs.addTab(makePackTab(packs, R.string.ng_stickers_space, subdued, active, activeText));
        content.addView(packs, new LinearLayout.LayoutParams(-1, dp(48)));

        GridLayout grid = new GridLayout(themed);
        grid.setColumnCount(3);
        grid.setPadding(0, dp(8), 0, 0);
        content.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        packs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) { populate(grid, tab.getPosition(), selected); }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
        populate(grid, 0, selected);
        NestedScrollView scroll = new NestedScrollView(themed);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        setContentView(scroll);
    }

    @Override protected void onStart() {
        super.onStart();
        View sheet = findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        sheet.post(() -> {
            boolean dark = SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark;
            GradientDrawable surface = new GradientDrawable();
            surface.setColor(getContext().getColor(dark ? R.color.ng_dark_surface : R.color.ng_light_surface));
            int radius = dp(28);
            surface.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
            sheet.setBackground(surface);
        });
    }

    private TabLayout.Tab makePackTab(TabLayout tabs, int name, int subdued, int active, int activeText) {
        TextView label = new TextView(tabs.getContext());
        label.setText(name);
        label.setTextColor(new ColorStateList(TAB_STATES, new int[]{activeText, subdued}));
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextSize(14);
        label.setGravity(Gravity.CENTER);
        label.setLayoutParams(new ViewGroup.LayoutParams(-1, dp(38)));
        var selector = new StateListDrawable();
        selector.addState(TAB_STATES[0], new InsetDrawable(rounded(active, 12), dp(3), 0, dp(3), 0));
        selector.addState(TAB_STATES[1], rounded(Color.TRANSPARENT, 12));
        label.setBackground(selector);
        return tabs.newTab().setText(name).setCustomView(label);
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private int dp(int value) {
        return Utils.dipToPx(value, getContext());
    }

    private void populate(GridLayout grid, int pack, Consumer<Sticker> selected) {
        grid.removeAllViews();
        for (int index = 0; index < PACKS[pack].length; index++) {
            Sticker sticker = new Sticker(PACKS[pack][index], PALETTES[pack][index]);
            ImageButton button = new ImageButton(grid.getContext());
            button.setImageBitmap(sticker.render());
            button.setScaleType(ImageButton.ScaleType.FIT_CENTER);
            button.setPadding(dp(9), dp(5), dp(9), dp(5));
            button.setContentDescription(sticker.glyph());
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x287F91AC),
                    null, rounded(Color.WHITE, 18)));
            GridLayout.LayoutParams size = new GridLayout.LayoutParams(
                    GridLayout.spec(index / 3), GridLayout.spec(index % 3, 1f));
            size.width = 0;
            size.height = dp(88);
            size.setMargins(dp(3), dp(2), dp(3), dp(2));
            grid.addView(button, size);
            button.setOnClickListener(view -> {
                dismiss();
                selected.accept(sticker);
            });
        }
    }

    public record Sticker(String glyph, int color) {
        private Bitmap render() {
            Bitmap bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.save();
            canvas.rotate(-9, 128, 128);
            paint.setColor(Color.WHITE);
            canvas.drawRoundRect(25, 30, 231, 226, 65, 65, paint);
            paint.setColor(color);
            canvas.drawRoundRect(34, 39, 222, 217, 56, 56, paint);
            paint.setColor(0x35FFFFFF);
            canvas.drawCircle(68, 75, 12, paint);
            canvas.drawCircle(190, 185, 16, paint);
            canvas.drawCircle(199, 72, 7, paint);
            canvas.restore();
            paint.setColor(Color.WHITE);
            paint.setTextSize(115);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(glyph, 128, 128 - (paint.ascent() + paint.descent()) / 2, paint);
            return bitmap;
        }

        public File writeTo(File cacheDir) throws IOException {
            File file = File.createTempFile("sticker-", ".png", cacheDir);
            Bitmap image = render();
            try (FileOutputStream stream = new FileOutputStream(file)) {
                if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream))
                    throw new IOException("Unable to encode sticker");
            } catch (IOException failure) {
                file.delete();
                throw failure;
            } finally {
                image.recycle();
            }
            return file;
        }
    }
}
