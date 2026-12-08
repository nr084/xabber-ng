package com.xabber.android.ui.adapter.chat;

import android.graphics.Typeface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.text.style.ReplacementSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;

import java.util.regex.Pattern;

public final class XmppMessageStyling {
    private static final Pattern INLINE = Pattern.compile(
            "(?<!\\S)([*_~`])(?=\\S)([^\\r\\n]+?)(?<=\\S)\\1");

    private XmppMessageStyling() {}

    public static CharSequence renderMessage(String body, String stanza) {
        return !com.xabber.android.data.SettingsManager.chatsFormatText()
                || (stanza != null && stanza.contains("urn:xmpp:styling:0")) ? body : render(body);
    }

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
        for (PreviewStrike old : draft.getSpans(0, draft.length(), PreviewStrike.class)) {
            draft.removeSpan(old);
        }
        for (HiddenDirective old : draft.getSpans(0, draft.length(), HiddenDirective.class)) {
            draft.removeSpan(old);
        }
        if (!com.xabber.android.data.SettingsManager.chatsFormatText()) return;
        var matcher = INLINE.matcher(draft);
        while (matcher.find()) {
            char marker = matcher.group(1).charAt(0);
            Object preview = marker == '~' ? new PreviewStrike() : new PreviewSpan(style(marker));
            draft.setSpan(preview, matcher.start(2), matcher.end(2),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            draft.setSpan(new HiddenDirective(), matcher.start(), matcher.start(2), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            draft.setSpan(new HiddenDirective(), matcher.end(2), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    public static boolean isHiddenDirectiveAt(Editable draft, int offset) {
        return offset >= 0 && offset < draft.length()
                && draft.getSpans(offset, offset + 1, HiddenDirective.class).length != 0;
    }

    private static final class PreviewStrike extends StrikethroughSpan {}

    private static final class HiddenDirective extends ReplacementSpan {
        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            return 0;
        }

        @Override public void draw(Canvas canvas, CharSequence text, int start, int end,
                                   float x, int top, int baseline, int bottom, Paint paint) {}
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
