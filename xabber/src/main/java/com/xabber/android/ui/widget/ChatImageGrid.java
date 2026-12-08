package com.xabber.android.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.LinearLayout;
import com.xabber.android.utils.Utils;

/** Fits an album to the space left by the containing message bubble. */
public final class ChatImageGrid extends LinearLayout {
    public ChatImageGrid(Context context, AttributeSet attributes) {
        super(context, attributes);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = resolveSize(Utils.dipToPx(260, getContext()), widthSpec);
        int height = resolveSize(Math.round(width * 200f / 260f), heightSpec);
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }
}
