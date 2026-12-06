// SPDX-License-Identifier: GPL-3.0-only
package com.xabber.android.ui.widget;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import androidx.viewpager.widget.ViewPager;

/** Chat page changes come from explicit controls. Message swipes belong to the chat. */
public final class ChatPageContainer extends ViewPager {
    public ChatPageContainer(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        return false;
    }
}
