package com.xabber.android.ui;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.R;
import org.junit.Test;
import static org.junit.Assert.*;

public class SystemEmojiInputTest {
    @Test public void keyboardCanInsertComplexEmojiAtSelection() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Context context = new ContextThemeWrapper(
                    InstrumentationRegistry.getInstrumentation().getTargetContext(), R.style.Theme);
            EditText input = LayoutInflater.from(context).inflate(R.layout.view_chat_input, null)
                    .findViewById(R.id.chat_input);
            input.setText("AB");
            input.setSelection(1);
            InputConnection keyboard = input.onCreateInputConnection(new EditorInfo());
            assertNotNull(keyboard);
            String emoji = "👩🏽‍💻🇷🇺";
            assertTrue(keyboard.commitText(emoji, 1));
            assertEquals("A" + emoji + "B", input.getText().toString());
            assertEquals(1 + emoji.length(), input.getSelectionStart());
        });
    }
}
