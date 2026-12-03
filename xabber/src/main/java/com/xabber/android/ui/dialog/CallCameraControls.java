package com.xabber.android.ui.dialog;

import android.app.AlertDialog;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;
import com.xabber.android.R;
import com.xabber.android.data.call.OutgoingMediaSession;

public final class CallCameraControls {
    private CallCameraControls() {}

    public static void prepare(AlertDialog dialog, OutgoingMediaSession media) {
        android.content.Context context = dialog.getContext();
        org.webrtc.SurfaceViewRenderer renderer = new org.webrtc.SurfaceViewRenderer(context);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(context);
        int height = Math.round(context.getResources().getDisplayMetrics().density * 180);
        frame.addView(renderer, new android.widget.FrameLayout.LayoutParams(-1, height));
        frame.setVisibility(View.GONE);
        dialog.setView(frame);
        renderer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                org.webrtc.PeerConnectionFactory.initialize(org.webrtc.PeerConnectionFactory.InitializationOptions
                        .builder(context.getApplicationContext()).createInitializationOptions());
                renderer.init(null, null);
                java.util.concurrent.atomic.AtomicBoolean firstFrame = new java.util.concurrent.atomic.AtomicBoolean(true);
                renderer.setScalingType(org.webrtc.RendererCommon.ScalingType.SCALE_ASPECT_FIT);
                media.setRemoteVideoSink(videoFrame -> {
                    if (firstFrame.getAndSet(false)) frame.post(() -> frame.setVisibility(View.VISIBLE));
                    renderer.onFrame(videoFrame);
                });
            }
            @Override public void onViewDetachedFromWindow(View view) {
                media.setRemoteVideoSink(null);
                renderer.release();
            }
        });
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, dialog.getContext().getString(R.string.ng_camera_off),
                (android.content.DialogInterface.OnClickListener) null);
        dialog.setButton(AlertDialog.BUTTON_NEUTRAL, dialog.getContext().getString(R.string.ng_camera_switch),
                (android.content.DialogInterface.OnClickListener) null);
    }

    public static void activate(AlertDialog dialog, OutgoingMediaSession media) {
        Button toggle = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button swap = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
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
