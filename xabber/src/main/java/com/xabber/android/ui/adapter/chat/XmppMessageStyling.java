package com.xabber.android.ui.adapter.chat;

import android.graphics.Typeface;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;

import java.util.regex.Pattern;

public final class XmppMessageStyling {
    private static final Pattern INLINE = Pattern.compile(
            "(?<![\\p{L}\\p{N}_:/])([*_~`])(?=\\S)([^\\r\\n]+?)(?<=\\S)\\1(?![\\p{L}\\p{N}_/])");

    private XmppMessageStyling() {}

    static CharSequence render(String body) {
        var matcher = INLINE.matcher(body);
        var styled = new SpannableStringBuilder();
        int tail = 0;
        while (matcher.find()) {
            styled.append(body, tail, matcher.start());
            int start = styled.length();
            styled.append(matcher.group(2));
            Object span = style(matcher.group(1).charAt(0));
            styled.setSpan(span, start, styled.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tail = matcher.end();
        }
        styled.append(body, tail, body.length());
        return styled;
    }

    public static void preview(Editable draft) {
        for (PreviewSpan old : draft.getSpans(0, draft.length(), PreviewSpan.class)) {
            draft.removeSpan(old);
        }
        var matcher = INLINE.matcher(draft);
        while (matcher.find()) {
            var style = style(matcher.group(1).charAt(0));
            draft.setSpan(new PreviewSpan(style), matcher.start(2), matcher.end(2),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static android.text.style.CharacterStyle style(char marker) {
        return switch (marker) {
            case '*' -> new StyleSpan(Typeface.BOLD);
            case '_' -> new StyleSpan(Typeface.ITALIC);
            case '~' -> new StrikethroughSpan();
            default -> new TypefaceSpan("monospace");
        };
    }

    private static final class PreviewSpan extends android.text.style.MetricAffectingSpan {
        private final android.text.style.CharacterStyle style;

        PreviewSpan(android.text.style.CharacterStyle style) {
            this.style = style;
        }

        @Override public void updateDrawState(android.text.TextPaint paint) {
            style.updateDrawState(paint);
        }

        @Override public void updateMeasureState(android.text.TextPaint paint) {
            if (style instanceof android.text.style.MetricAffectingSpan metric) {
                metric.updateMeasureState(paint);
            }
        }
    }
}
