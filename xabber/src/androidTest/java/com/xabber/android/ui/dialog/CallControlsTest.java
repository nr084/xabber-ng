package com.xabber.android.ui.dialog;

import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.ImageButton;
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
                var end = (ImageButton) callRow.getChildAt(1);
                assertEquals(context.getString(R.string.ng_call_end_action), end.getContentDescription());
                assertTrue(end.performClick());
                assertTrue(ended.get());
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    var route = (android.widget.Button) controls.panel().getChildAt(1);
                    assertEquals(context.getString(R.string.ng_call_audio_device), route.getText());
                    assertTrue(route.hasOnClickListeners());
                } else {
                    assertEquals(1, controls.panel().getChildCount());
                }

                var camera = new CallCameraControls();
                var media = new OutgoingMediaSession();
                try {
                    camera.prepare(dialog, media, controls);
                    camera.activate(dialog, media);
                    var cameraRow = (LinearLayout) controls.panel().getChildAt(0);
                    var toggle = (android.widget.Button) cameraRow.getChildAt(0);
                    assertEquals(View.VISIBLE, toggle.getVisibility());
                    assertNotNull(toggle.getCompoundDrawables()[1]);
                    assertEquals(OutgoingMediaSession.canSwitchCamera(context) ? View.VISIBLE : View.GONE,
                            cameraRow.getChildAt(1).getVisibility());
                } finally {
                    media.close(null);
                }
            }
        });
    }
}
