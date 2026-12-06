package com.xabber.android.ui.dialog;

import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ToggleButton;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.R;
import com.xabber.android.data.call.OutgoingMediaSession;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

import static org.junit.Assert.*;

public class CallControlsTest {
    @Test
    public void audioAndVideoPanelsExposeTheirControls() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            var context = new ContextThemeWrapper(instrumentation.getTargetContext(), R.style.Theme);
            CallScreen dialog = new CallScreen(context, R.string.ng_audio_call, "QA", R.string.ng_call_dialing);
            AtomicBoolean ended = new AtomicBoolean();
            try (CallControls controls = new CallControls(dialog, () -> ended.set(true))) {
                var callRow = (LinearLayout) controls.panel().getChildAt(0);
                var speaker = (ToggleButton) callRow.getChildAt(0);
                assertNotNull(speaker.getCompoundDrawables()[1]);
                var route = (Button) callRow.getChildAt(1);
                var end = (Button) callRow.getChildAt(2);
                assertEquals(context.getString(R.string.ng_call_end_action), end.getContentDescription());
                assertNotNull(end.getCompoundDrawables()[1]);
                assertTrue(end.performClick());
                assertTrue(ended.get());
                assertEquals(context.getString(R.string.ng_call_audio_device), route.getText());
                assertTrue(route.hasOnClickListeners());
                assertEquals(android.os.Build.VERSION.SDK_INT >= 31 ? View.VISIBLE : View.INVISIBLE,
                        route.getVisibility());

                var camera = new CallCameraControls();
                var media = new OutgoingMediaSession();
                try {
                    camera.prepare(dialog, media, controls);
                    camera.activate(dialog, media);
                    var cameraRow = (LinearLayout) controls.panel().getChildAt(0);
                    var toggle = (Button) cameraRow.getChildAt(1);
                    assertEquals(View.VISIBLE, toggle.getVisibility());
                    assertNotNull(toggle.getCompoundDrawables()[1]);
                    assertEquals(OutgoingMediaSession.canSwitchCamera(context) ? View.VISIBLE : View.INVISIBLE,
                            cameraRow.getChildAt(0).getVisibility());

                    var panel = controls.panel();
                    for (int dp : new int[]{240, 336}) {
                        int width = Math.round(dp * context.getResources().getDisplayMetrics().density);
                        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                        panel.layout(0, 0, width, panel.getMeasuredHeight());
                        for (View control : new View[]{route, end, toggle, cameraRow.getChildAt(0)}) {
                            assertEquals(speaker.getHeight(), control.getHeight());
                            assertTrue(Math.abs(speaker.getWidth() - control.getWidth()) <= 1);
                        }
                        assertEquals(route.getLeft(), toggle.getLeft());
                        assertEquals(speaker.getLeft(), cameraRow.getChildAt(0).getLeft());
                        assertSame(callRow, panel.getChildAt(1));
                    }
                } finally {
                    media.close(null);
                }
            }
        });
    }
}
