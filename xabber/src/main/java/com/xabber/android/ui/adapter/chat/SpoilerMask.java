package com.xabber.android.ui.adapter.chat;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;

/** Draws an opaque preview without placing the hidden message in the view's text. */
public final class SpoilerMask extends ReplacementSpan {
    private final int length;

    private SpoilerMask(int length) {
        this.length = length;
    }

    public static CharSequence render(CharSequence label, String hidden) {
        int count = maskedLength(hidden, 960);
        var mask = new android.text.SpannableStringBuilder();
        while (count > 0) {
            if (mask.length() > 0) mask.append(' ');
            int start = mask.length();
            int segment = Math.min(count, 10);
            mask.append("•".repeat(segment));
            mask.setSpan(new SpoilerMask(segment), start, mask.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            count -= segment;
        }
        return withLabel(mask, label);
    }

    public static CharSequence preview(CharSequence label, String hidden) {
        // TextView can ellipsize individual glyphs in the one-line roster preview.
        String pattern = "⠿⣻⢽⣷⣾⡿⣽⣟";
        int count = maskedLength(hidden, 30);
        var mask = new SpannableString(
                pattern.repeat((count + pattern.length() - 1) / pattern.length()).substring(0, count));
        return withLabel(mask, label);
    }

    private static int maskedLength(String hidden, int limit) {
        int count = hidden == null ? 0 : hidden.codePointCount(0, hidden.length());
        return Math.max(1, Math.min(count, limit));
    }

    private static CharSequence withLabel(android.text.Spannable mask, CharSequence label) {
        mask.setSpan(new android.text.style.TtsSpan.TextBuilder(label.toString()).build(),
                0, mask.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return new SpannableString(mask);
    }

    @Override public int getSize(Paint paint, CharSequence text, int start, int end,
                                 Paint.FontMetricsInt metrics) {
        return Math.round(paint.getTextSize() * 0.54f * length);
    }

    @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                               int top, int baseline, int bottom, Paint paint) {
        float size = paint.getTextSize();
        int oldAlpha = paint.getAlpha();
        paint.setAlpha(oldAlpha * 3 / 4);
        for (int i = 0; i < length * 8; i++) {
            int bits = Integer.rotateLeft(i * 0x9E3779B9, 7);
            float dx = (bits & 255) * size * 0.51f * length / 255;
            float dy = ((bits >>> 8) & 255) * size * 0.66f / 255;
            canvas.drawCircle(x + dx, baseline - size * 0.72f + dy, size * 0.045f, paint);
        }
        paint.setAlpha(oldAlpha);
    }
}
