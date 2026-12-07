package com.xabber.android.ui.widget;

import android.graphics.drawable.ColorDrawable;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class ChatPhotoPreviewTest {
    @Test public void replacementPhotoFitsBothBoundsAfterPlaceholderAndRebind() {
        ChatPhotoPreview preview = new ChatPhotoPreview(RuntimeEnvironment.getApplication(), null);
        int width = View.MeasureSpec.makeMeasureSpec(140, View.MeasureSpec.AT_MOST);
        int height = View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.AT_MOST);

        assertSize(preview, picture(40, 40), width, height, 40, 40);
        assertSize(preview, picture(800, 400), width, height, 140, 70);
        assertSize(preview, picture(400, 800), width, height, 60, 120);
        assertSize(preview, picture(30, 20), width, height, 30, 20);
    }

    private static ColorDrawable picture(int width, int height) {
        return new ColorDrawable(0xff4384ac) {
            @Override public int getIntrinsicWidth() { return width; }
            @Override public int getIntrinsicHeight() { return height; }
        };
    }

    private static void assertSize(ChatPhotoPreview preview, ColorDrawable image, int widthSpec,
                                   int heightSpec, int expectedWidth, int expectedHeight) {
        preview.setImageDrawable(image);
        preview.measure(widthSpec, heightSpec);
        preview.layout(0, 0, preview.getMeasuredWidth(), preview.getMeasuredHeight());
        assertEquals(expectedWidth, preview.getMeasuredWidth());
        assertEquals(expectedHeight, preview.getMeasuredHeight());
    }
}
