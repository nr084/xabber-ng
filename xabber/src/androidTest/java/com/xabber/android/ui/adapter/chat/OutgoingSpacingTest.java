package com.xabber.android.ui.adapter.chat;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.R;
import org.junit.Test;
import static org.junit.Assert.*;

public class OutgoingSpacingTest {
    @Test public void timestampIsReadableOnBothBubblesInBothAppThemes() {
        android.app.Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        inst.runOnMainSync(() -> {
            for (int theme : new int[]{R.style.Theme, R.style.ThemeDark}) {
                Context ctx = new android.view.ContextThemeWrapper(inst.getTargetContext(), theme);
                View row = LayoutInflater.from(ctx).inflate(R.layout.item_message_outgoing, null);
                int timestamp = ((TextView)row.findViewById(R.id.message_time)).getCurrentTextColor();
                for (int attr : new int[]{R.attr.ng_incoming_bubble, R.attr.ng_outgoing_bubble}) {
                    android.util.TypedValue fill = new android.util.TypedValue();
                    assertTrue(ctx.getTheme().resolveAttribute(attr, fill, true));
                    assertTrue(androidx.core.graphics.ColorUtils.calculateContrast(timestamp, fill.data) >= 4.5);
                }
            }
        });
    }

    @Test public void shortOutgoingBubblesShareAnEdge() {
        android.app.Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        inst.runOnMainSync(() -> {
            Context context = new android.view.ContextThemeWrapper(inst.getTargetContext(), R.style.Theme);
            int edge = -1;
            for (int layout : new int[]{R.layout.item_message_outgoing, R.layout.item_message_incoming}) {
            View row = LayoutInflater.from(context).inflate(layout, null);
            ((TextView)row.findViewById(R.id.message_time)).setText("21:40");
            int width = Math.round(360 * context.getResources().getDisplayMetrics().density);
            for (String text : new String[]{"отвечаю", "zhdhs", "vdbs", "vdbdb"}) {
                ((TextView)row.findViewById(R.id.message_text)).setText(text);
                row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                row.layout(0, 0, width, row.getMeasuredHeight());
                View balloon = row.findViewById(R.id.message_balloon);

                android.graphics.Rect rect = new android.graphics.Rect(0, 0, balloon.getWidth(), balloon.getHeight());
                ((android.view.ViewGroup)row).offsetDescendantRectToMyCoords(balloon, rect);
                if (edge < 0) edge = rect.left;
                assertEquals(edge, rect.left);
                assertEquals(row.findViewById(R.id.avatar).getRight(), rect.left);
            }
            }
        });
    }
}
