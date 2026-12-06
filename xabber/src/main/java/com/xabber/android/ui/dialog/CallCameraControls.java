package com.xabber.android.ui.dialog;

import android.view.View;
import android.widget.Button;
import android.widget.Toast;
import com.xabber.android.R;
import com.xabber.android.data.call.OutgoingMediaSession;

public final class CallCameraControls {
    private Button toggle;
    private Button swap;

    public void prepare(CallScreen screen, OutgoingMediaSession media, CallControls controls) {
        android.content.Context context = screen.getContext();
        org.webrtc.SurfaceViewRenderer renderer = new org.webrtc.SurfaceViewRenderer(context);
        renderer.setVisibility(View.INVISIBLE);
        screen.addRemoteVideo(renderer);
        renderer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                org.webrtc.PeerConnectionFactory.initialize(org.webrtc.PeerConnectionFactory.InitializationOptions
                        .builder(context.getApplicationContext()).createInitializationOptions());
                renderer.init(null, null);
                java.util.concurrent.atomic.AtomicBoolean firstFrame = new java.util.concurrent.atomic.AtomicBoolean(true);
                renderer.setScalingType(org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FIT);
                media.setRemoteVideoSink(videoFrame -> {
                    if (firstFrame.getAndSet(false)) renderer.post(() -> screen.showRemoteVideo(renderer));
                    renderer.onFrame(videoFrame);
                });
            }
            @Override public void onViewDetachedFromWindow(View view) {
                media.setRemoteVideoSink(null);
                renderer.release();
            }
        });
        android.widget.LinearLayout row = new android.widget.LinearLayout(context);
        row.setGravity(android.view.Gravity.CENTER);
        toggle = new Button(context);
        swap = new Button(context);
        toggle.setText(R.string.ng_camera_off);
        swap.setText(R.string.ng_camera_switch);
        CallControls.styleControl(toggle, R.drawable.ng_call_camera);
        CallControls.styleControl(swap, R.drawable.ng_call_camera_switch);
        toggle.setAllCaps(false);
        swap.setAllCaps(false);
        int gap = Math.round(context.getResources().getDisplayMetrics().density * 4);
        row.setPadding(0, gap * 2, 0, 0);
        var toggleSize = new android.widget.LinearLayout.LayoutParams(0, -2, 1);
        toggleSize.setMarginEnd(gap);
        var swapSize = new android.widget.LinearLayout.LayoutParams(0, -2, 1);
        swapSize.setMarginStart(gap);
        row.addView(toggle, toggleSize);
        row.addView(swap, swapSize);
        toggle.setVisibility(View.GONE);
        swap.setVisibility(View.GONE);
        controls.panel().addView(row, 0);
    }

    public void activate(CallScreen dialog, OutgoingMediaSession media) {
        toggle.setVisibility(View.VISIBLE);
        swap.setVisibility(OutgoingMediaSession.canSwitchCamera(dialog.getContext()) ? View.VISIBLE : View.GONE);
        toggle.setOnClickListener(v -> {
            boolean enable = toggle.isSelected();
            toggle.setEnabled(false);
            swap.setEnabled(false);
            media.setCameraEnabled(enable, success -> toggle.post(() -> {
                if (!dialog.isShowing()) return;
                if (success) toggle.setSelected(!enable);
                else showFailure(toggle);
                toggle.setText(toggle.isSelected() ? R.string.ng_camera_on : R.string.ng_camera_off);
                CallControls.setControlIcon(toggle, toggle.isSelected()
                        ? R.drawable.ng_call_camera_off : R.drawable.ng_call_camera);
                toggle.setEnabled(true);
                swap.setEnabled(!toggle.isSelected());
            }));
        });
        swap.setOnClickListener(v -> {
            toggle.setEnabled(false);
            swap.setEnabled(false);
            media.switchCamera(success -> swap.post(() -> {
                if (!dialog.isShowing()) return;
                if (!success) showFailure(swap);
                toggle.setEnabled(true);
                swap.setEnabled(true);
            }));
        });
    }

    private static void showFailure(View view) {
        Toast.makeText(view.getContext(), R.string.ng_camera_error, Toast.LENGTH_SHORT).show();
    }
}
