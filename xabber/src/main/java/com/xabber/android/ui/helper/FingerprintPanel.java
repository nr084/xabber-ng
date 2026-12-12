package com.xabber.android.ui.helper;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.xabber.android.R;

public final class FingerprintPanel {
    private final Context context;
    private final LinearLayout content;

    public FingerprintPanel(Context context, String instruction) {
        this.context = context;
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(12), dp(24), dp(12));
        content.addView(newText(instruction, 15));
    }

    public void addKey(String icon, String label, String fingerprint) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.ng_fingerprint_card);
        card.setPadding(dp(14), dp(10), dp(14), dp(12));
        var spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.topMargin = dp(10);
        content.addView(card, spacing);

        TextView title = newText(icon + "  " + label, 14);
        title.setTypeface(null, Typeface.BOLD);
        card.addView(title);

        TextView key = newText(fingerprint, 15);
        key.setTypeface(Typeface.MONOSPACE);
        key.setTextIsSelectable(true);
        key.setPadding(0, dp(6), 0, 0);
        card.addView(key);
    }

    public ScrollView view() {
        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);
        return scroll;
    }

    private TextView newText(String value, int size) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
