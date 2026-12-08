package com.xabber.android.ui.dialog;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import java.util.function.Consumer;

public final class StickerPickerDialog extends BottomSheetDialog {
    private static final int COLUMNS = 4;
    private static final int[][] TAB_STATES = {{android.R.attr.state_selected}, {}};
    public StickerPickerDialog(Context context, Consumer<StickerArtwork.Sticker> selected) {
        this(context, new StickerHistory(context), selected);
    }

    StickerPickerDialog(Context context, StickerHistory history, Consumer<StickerArtwork.Sticker> selected) {
        super(context, SettingsManager.interfaceTheme() == SettingsManager.InterfaceTheme.dark
                ? R.style.NgStickerSheet_Dark : R.style.NgStickerSheet_Light);
        Context themed = getContext();
        var catalog = StickerArtwork.load(themed);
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
        packs.setTabMode(TabLayout.MODE_SCROLLABLE);
        packs.setBackground(rounded(track, 16));
        packs.setSelectedTabIndicatorHeight(0);
        packs.setTabRippleColor(ColorStateList.valueOf(0x187F91AC));
        packs.addTab(makePackTab(packs, themed.getString(R.string.ng_stickers_recent), subdued, active, activeText));
        for (var pack : catalog) packs.addTab(makePackTab(packs, pack.title(), subdued, active, activeText));
        content.addView(packs, new LinearLayout.LayoutParams(-1, dp(48)));

        GridLayout grid = new GridLayout(themed);
        grid.setColumnCount(COLUMNS);
        grid.setPadding(0, dp(8), 0, 0);
        content.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        packs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                int position = tab.getPosition();
                if (position == 0) populateRecent(grid, catalog, history, selected);
                else populate(grid, catalog.get(position - 1).stickers(), selected, null);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
        populateRecent(grid, catalog, history, selected);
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

    private TabLayout.Tab makePackTab(TabLayout tabs, String name, int subdued, int active, int activeText) {
        TextView label = new TextView(tabs.getContext());
        label.setText(name);
        label.setTextColor(new ColorStateList(TAB_STATES, new int[]{activeText, subdued}));
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextSize(14);
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setLayoutParams(new ViewGroup.LayoutParams(-2, dp(38)));
        var selector = new StateListDrawable();
        selector.addState(TAB_STATES[0], rounded(active, 12));
        selector.addState(TAB_STATES[1], rounded(Color.TRANSPARENT, 12));
        label.setBackground(selector);
        label.setPaddingRelative(dp(14), 0, dp(14), 0);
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

    private void populateRecent(GridLayout grid, java.util.List<StickerArtwork.Pack> catalog,
                                StickerHistory history, Consumer<StickerArtwork.Sticker> selected) {
        populate(grid, history.ranked(catalog), selected, sticker -> {
            history.remove(sticker.id());
            populateRecent(grid, catalog, history, selected);
        });
    }

    private void populate(GridLayout grid, java.util.List<StickerArtwork.Sticker> stickers,
                          Consumer<StickerArtwork.Sticker> selected,
                          Consumer<StickerArtwork.Sticker> remove) {
        grid.removeAllViews();
        for (int index = 0; index < stickers.size(); index++) {
            var sticker = stickers.get(index);
            ImageButton button = new ImageButton(grid.getContext());
            button.setImageBitmap(sticker.render(144));
            button.setScaleType(ImageButton.ScaleType.FIT_CENTER);
            button.setPadding(dp(3), dp(2), dp(3), dp(2));
            button.setContentDescription(sticker.description());
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x287F91AC),
                    null, rounded(Color.WHITE, 18)));
            GridLayout.LayoutParams size = new GridLayout.LayoutParams(
                    GridLayout.spec(index / COLUMNS), GridLayout.spec(index % COLUMNS, 1f));
            size.width = 0;
            size.height = dp(66);
            size.setMargins(dp(1), dp(1), dp(1), dp(1));
            grid.addView(button, size);
            if (remove != null) {
                button.setOnLongClickListener(anchor -> {
                    var menu = new androidx.appcompat.widget.PopupMenu(anchor.getContext(), anchor, Gravity.END);
                    menu.getMenu().add(R.string.ng_stickers_remove_recent);
                    menu.setOnMenuItemClickListener(item -> {
                        remove.accept(sticker);
                        return true;
                    });
                    menu.show();
                    return true;
                });
            }
            button.setOnClickListener(view -> {
                dismiss();
                selected.accept(sticker);
            });
        }
    }
}
