package com.xabber.android.ui.adapter.chat;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.R;
import com.xabber.android.data.database.messagerealm.MessageItem;
import org.junit.Test;
import static org.junit.Assert.assertTrue;

public class OutgoingStatusTest {
    @Test public void showsSentWithoutReceiptAndUpdatesRecycledIcon() {
        android.app.Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        inst.runOnMainSync(() -> {
            Context context = new android.view.ContextThemeWrapper(inst.getTargetContext(), R.style.Theme);
            View row = LayoutInflater.from(context).inflate(R.layout.item_message_outgoing, null);
            OutgoingMessageVH holder = new OutgoingMessageVH(row, null, null, null, 0);
            ImageView icon = row.findViewById(R.id.message_status_icon);
            MessageItem message = new MessageItem();
            assertIcon(holder, icon, message, R.drawable.ic_message_not_sent_14dp);
            message.setSent(true);
            assertIcon(holder, icon, message, R.drawable.ic_message_acknowledged_14dp);
            message.setDelivered(true);
            assertIcon(holder, icon, message, R.drawable.ic_message_delivered_14dp);
            message.setError(true);
            assertIcon(holder, icon, message, R.drawable.ic_message_has_error_14dp);
        });
    }

    private static void assertIcon(OutgoingMessageVH holder, ImageView icon, MessageItem message, int resource) {
        holder.setStatusIcon(message);
        android.graphics.drawable.Drawable expected = icon.getContext().getDrawable(resource);
        assertTrue("Unexpected status icon for " + resource, render(expected).sameAs(render(icon.getDrawable())));
    }

    private static Bitmap render(android.graphics.drawable.Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, 48, 48);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }
}
