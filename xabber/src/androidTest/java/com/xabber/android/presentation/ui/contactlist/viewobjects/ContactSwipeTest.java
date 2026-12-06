package com.xabber.android.presentation.ui.contactlist.viewobjects;

import android.graphics.Canvas;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.platform.app.InstrumentationRegistry;

import com.xabber.android.R;

import org.junit.Test;

import java.util.ArrayList;

import eu.davidea.flexibleadapter.FlexibleAdapter;
import eu.davidea.flexibleadapter.helpers.ItemTouchHelperCallback;
import eu.davidea.flexibleadapter.items.IFlexible;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ContactSwipeTest {
    @Test
    public void compactContactHasSafeFallbackAndChatRetainsSwipe() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            var context = new ContextThemeWrapper(instrumentation.getTargetContext(), R.style.Theme);
            var parent = new RecyclerView(context);
            parent.setLayoutManager(new LinearLayoutManager(context));
            var inflater = LayoutInflater.from(context);
            var adapter = new FlexibleAdapter<IFlexible>(new ArrayList<>(), null, false);
            var callback = new ItemTouchHelperCallback(adapter);

            var contact = new ContactVO(0, 0, "QA contact", "", 0, 0, null,
                    0, null, null, 0, false, null, "", false, null, 0,
                    null, false, null, null, 0, false, false);
            View compactRow = inflater.inflate(contact.getLayoutRes(), parent, false);
            assertNull(compactRow.findViewById(R.id.foregroundView));
            assertFalse(contact.isSwipeable());
            var compactHolder = contact.createViewHolder(compactRow, adapter);
            assertSame(compactRow, compactHolder.getFrontView());
            callback.onChildDraw(new Canvas(), parent, compactHolder, 12f, 0f,
                    ItemTouchHelper.ACTION_STATE_SWIPE, true);
            assertEquals(12f, compactRow.getTranslationX(), 0f);

            var chat = new ChatVO(0, 0, "QA chat", "", 0, 0, null,
                    0, null, null, 0, false, null, "", false, null, 0,
                    null, false, null, null, null, 0, false, false);
            View chatRow = inflater.inflate(chat.getLayoutRes(), parent, false);
            View chatFront = chatRow.findViewById(R.id.foregroundView);
            assertNotNull(chatFront);
            assertTrue(chat.isSwipeable());
            var chatHolder = chat.createViewHolder(chatRow, adapter);
            assertSame(chatFront, chatHolder.getFrontView());
            callback.onChildDraw(new Canvas(), parent, chatHolder, 12f, 0f,
                    ItemTouchHelper.ACTION_STATE_SWIPE, true);
            assertEquals(12f, chatFront.getTranslationX(), 0f);
            assertEquals(0f, chatRow.getTranslationX(), 0f);
        });
    }
}
