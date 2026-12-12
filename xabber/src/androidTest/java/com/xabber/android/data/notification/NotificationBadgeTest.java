package com.xabber.android.data.notification;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.R;
import org.junit.Test;
import static org.junit.Assert.*;

public class NotificationBadgeTest {
    @Test public void applicationBadgeHasGoldBehindWholeSystemMask() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Drawable icon = context.getDrawable(context.getApplicationInfo().icon);
        assertTrue(icon instanceof AdaptiveIconDrawable);
        Bitmap pixels = draw(((AdaptiveIconDrawable) icon).getBackground());
        for (int y = 0; y < 72; y++)
            for (int x = 0; x < 72; x++)
                assertEquals(255, Color.alpha(pixels.getPixel(x, y)));
        assertEquals(0xfffff5c9, pixels.getPixel(36, 0));
        assertEquals(0xffffe98f, pixels.getPixel(36, 71));
    }

    @Test public void statusGlyphKeepsTransparentMargin() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Bitmap pixels = draw(context.getDrawable(R.drawable.ic_stat_online));
        for (int i = 0; i < 72; i++) {
            assertEquals(0, Color.alpha(pixels.getPixel(i, 0)));
            assertEquals(0, Color.alpha(pixels.getPixel(i, 71)));
            assertEquals(0, Color.alpha(pixels.getPixel(0, i)));
            assertEquals(0, Color.alpha(pixels.getPixel(71, i)));
        }
    }

    private static Bitmap draw(Drawable drawable) {
        Bitmap pixels = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 72, 72);
        drawable.draw(new Canvas(pixels));
        return pixels;
    }
}
