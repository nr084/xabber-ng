package com.xabber.android.ui.adapter.chat;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;

/** Draws an opaque preview without placing the hidden message in the view's text. */
public final class SpoilerMask extends ReplacementSpan {
    private SpoilerMask() {}

    public static CharSequence render(CharSequence label) {
        SpannableString mask = new SpannableString(label);
        mask.setSpan(new SpoilerMask(), 0, mask.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return mask;
    }

    @Override public int getSize(Paint paint, CharSequence text, int start, int end,
                                 Paint.FontMetricsInt metrics) {
        return Math.round(paint.getTextSize() * 5);
    }

    @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                               int top, int baseline, int bottom, Paint paint) {
        float size = paint.getTextSize();
        int oldAlpha = paint.getAlpha();
        paint.setAlpha(oldAlpha * 3 / 4);
        for (int i = 0; i < 80; i++) {
            int bits = Integer.rotateLeft(i * 0x9E3779B9, 7);
            float dx = (bits & 255) * size * 4.9f / 255;
            float dy = ((bits >>> 8) & 255) * size * 0.66f / 255;
            canvas.drawCircle(x + dx, baseline - size * 0.72f + dy, size * 0.045f, paint);
        }
        paint.setAlpha(oldAlpha);
    }
}
