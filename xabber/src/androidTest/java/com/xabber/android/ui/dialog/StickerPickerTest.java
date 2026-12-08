package com.xabber.android.ui.dialog;

import android.graphics.BitmapFactory;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.material.tabs.TabLayout;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

import static org.junit.Assert.*;

public class StickerPickerTest {
    @Test
    public void selectsAnImageFromTheSecondPackAndExportsIt() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        AtomicReference<StickerPickerDialog.Sticker> selected = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> {
            var dialog = new StickerPickerDialog(context, selected::set);
            View content = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            assertNotNull(content);
            TabLayout tabs = find(content, TabLayout.class);
            GridLayout grid = find(content, GridLayout.class);
            assertEquals(2, tabs.getTabCount());
            assertEquals(6, grid.getChildCount());
            assertEquals("👋", grid.getChildAt(0).getContentDescription());
            tabs.selectTab(tabs.getTabAt(1));
            assertEquals("🚀", grid.getChildAt(0).getContentDescription());
            assertTrue(grid.getChildAt(0).performClick());
        });
        assertEquals("🚀", selected.get().glyph());
        var file = selected.get().writeTo(context.getCacheDir());
        try {
            var bitmap = BitmapFactory.decodeFile(file.getPath());
            assertNotNull(bitmap);
            assertEquals(256, bitmap.getWidth());
            assertEquals(256, bitmap.getHeight());
            assertEquals(0, bitmap.getPixel(0, 0));
            bitmap.recycle();
        } finally {
            file.delete();
        }
    }

    private static <T extends View> T find(View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof ViewGroup group) {
            for (int position = 0; position < group.getChildCount(); position++) {
                T child = find(group.getChildAt(position), type);
                if (child != null) return child;
            }
        }
        return null;
    }
}
