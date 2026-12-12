package com.xabber.android.ui.adapter.chat;

import android.preference.PreferenceManager;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatFormattingPreferenceTest {
    @Test
    public void defaultsOnAndDisablingClearsDraftAndPreviewStyles() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        var preferences = PreferenceManager.getDefaultSharedPreferences(context);
        String key = context.getString(R.string.ng_chat_formatting_key);
        boolean stored = preferences.contains(key);
        boolean previous = preferences.getBoolean(key, true);
        instrumentation.runOnMainSync(() -> {
            try {
                preferences.edit().remove(key).commit();
                assertTrue(SettingsManager.chatsFormatText());
                String body = "Here is ~the text~";
                var draft = new SpannableStringBuilder(body);
                XmppMessageStyling.preview(draft);
                var rendered = (Spanned) XmppMessageStyling.renderMessage(body, null);
                assertEquals("Here is the text", rendered.toString());
                assertEquals(1, rendered.getSpans(0, rendered.length(), StrikethroughSpan.class).length);
                assertEquals(1, draft.getSpans(0, draft.length(), StrikethroughSpan.class).length);

                preferences.edit().putBoolean(key, false).commit();
                assertFalse(SettingsManager.chatsFormatText());
                XmppMessageStyling.preview(draft);
                assertEquals(0, draft.getSpans(0, draft.length(), StrikethroughSpan.class).length);
                assertEquals(body, XmppMessageStyling.renderMessage(body, null));
            } finally {
                var editor = preferences.edit();
                if (stored) editor.putBoolean(key, previous);
                else editor.remove(key);
                editor.commit();
            }
        });
    }
    @Test
    public void spoilerMaskTracksLengthWithoutExposingOriginalText() {
        var shortMask = SpoilerMask.render("Spoiler", "Secret");
        var longMask = SpoilerMask.render("Spoiler", "Very long confidential text ".repeat(20));
        var preview = SpoilerMask.preview("Spoiler", "Very long confidential text ".repeat(20));
        assertEquals(6, shortMask.length());
        assertTrue(longMask.length() > preview.length());
        for (CharSequence mask : new CharSequence[]{shortMask, longMask}) {
            assertTrue(mask.toString().matches("[• ]+"));
        }
        assertEquals(30, preview.length());
        assertTrue(preview.toString().matches("\\p{InBraille_Patterns}+"));
    }

}
