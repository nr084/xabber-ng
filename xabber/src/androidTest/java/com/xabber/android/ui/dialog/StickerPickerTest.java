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
    public void switchesBetweenIllustratedPacksAndExportsASticker() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        AtomicReference<StickerArtwork.Sticker> selected = new AtomicReference<>();
        var storage = context.getSharedPreferences("sticker_history_test", 0);
        storage.edit().clear().commit();
        var history = new StickerHistory(storage);
        instrumentation.runOnMainSync(() -> {
            var dialog = new StickerPickerDialog(context, history, selected::set);
            View content = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            assertNotNull(content);
            TabLayout tabs = find(content, TabLayout.class);
            GridLayout grid = find(content, GridLayout.class);
            assertEquals(TabLayout.MODE_SCROLLABLE, tabs.getTabMode());
            assertEquals(11, tabs.getTabCount());
            assertEquals(4, grid.getColumnCount());
            var catalog = StickerArtwork.load(context);
            assertEquals(0, grid.getChildCount());
            var examples = catalog.get(0).stickers();
            history.record(examples.get(0).id(), 100);
            history.record(examples.get(0).id(), 200);
            history.record(examples.get(1).id(), 300);
            history.record(examples.get(2).id(), 400);
            assertEquals(java.util.List.of(examples.get(0), examples.get(2), examples.get(1)), history.ranked(catalog));
            history.remove(examples.get(0).id());
            tabs.selectTab(tabs.getTabAt(1));
            tabs.selectTab(tabs.getTabAt(0));
            assertEquals(2, grid.getChildCount());
            assertEquals(examples.get(2).description(), grid.getChildAt(0).getContentDescription());
            var drawings = new java.util.HashSet<Integer>();
            for (int position = 0; position < catalog.size(); position++) {
                tabs.selectTab(tabs.getTabAt(position + 1));
                assertEquals(20, grid.getChildCount());
                for (int index = 0; index < grid.getChildCount(); index++) {
                    var sticker = catalog.get(position).stickers().get(index);
                    assertEquals(sticker.description(), grid.getChildAt(index).getContentDescription());
                    var artwork = sticker.render(64);
                    assertEquals(0, artwork.getPixel(0, 0));
                    int[] pixels = new int[64 * 64];
                    artwork.getPixels(pixels, 0, 64, 0, 0, 64, 64);
                    assertTrue(drawings.add(java.util.Arrays.hashCode(pixels)));
                    artwork.recycle();
                }
            }
            assertEquals(200, drawings.size());
            tabs.selectTab(tabs.getTabAt(2));
            assertTrue(grid.getChildAt(0).performClick());
        });
        assertEquals(StickerArtwork.load(context).get(1).stickers().get(0).description(), selected.get().description());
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
