package com.xabber.android.ui.dialog;

import android.app.AlertDialog;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;
import com.xabber.android.R;
import com.xabber.android.data.call.OutgoingMediaSession;

public final class CallCameraControls {
    private Button toggle;
    private Button swap;
    private Button quality;
    private OutgoingMediaSession.VideoQuality selectedQuality = OutgoingMediaSession.VideoQuality.AUTO;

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
        var row = controls.createControlRow();
        toggle = new Button(context);
        swap = new Button(context);
        quality = new Button(context);
        toggle.setText(R.string.ng_camera_off);
        swap.setText(R.string.ng_camera_switch);
        quality.setText(R.string.ng_video_quality_auto);
        CallControls.styleControl(toggle, R.drawable.ng_call_camera);
        CallControls.styleControl(swap, R.drawable.ng_call_camera_switch);
        CallControls.styleControl(quality, R.drawable.ng_call_video_quality);
        controls.addControl(row, swap);
        controls.addControl(row, toggle);
        controls.addControl(row, quality);
        toggle.setVisibility(View.INVISIBLE);
        swap.setVisibility(View.INVISIBLE);
        row.setVisibility(View.GONE);
        controls.addCameraRow(row);
    }

    public void activate(CallScreen dialog, OutgoingMediaSession media) {
        ((View) toggle.getParent()).setVisibility(View.VISIBLE);
        toggle.setVisibility(View.VISIBLE);
        swap.setVisibility(OutgoingMediaSession.canSwitchCamera(dialog.getContext()) ? View.VISIBLE : View.INVISIBLE);
        quality.setOnClickListener(v -> chooseQuality(dialog, media));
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

    private void chooseQuality(CallScreen dialog, OutgoingMediaSession media) {
        var context = dialog.getContext();
        CharSequence[] choices = {
                context.getText(R.string.ng_video_quality_auto),
                context.getText(R.string.ng_video_quality_data_saver),
                context.getText(R.string.ng_video_quality_high)
        };
        new AlertDialog.Builder(context, R.style.NgPlatformAlertDialog_Dark)
                .setTitle(R.string.ng_video_quality)
                .setSingleChoiceItems(choices, selectedQuality.ordinal(), (picker, index) -> {
                    picker.dismiss();
                    var choice = OutgoingMediaSession.VideoQuality.values()[index];
                    if (choice == selectedQuality) return;
                    quality.setEnabled(false);
                    media.setVideoQuality(choice, success -> quality.post(() -> {
                        if (!dialog.isShowing()) return;
                        if (success) {
                            selectedQuality = choice;
                            quality.setText(choices[index]);
                            quality.setContentDescription(context.getString(
                                    R.string.ng_video_quality_selected, choices[index]));
                        } else {
                            Toast.makeText(context, R.string.ng_video_quality_error, Toast.LENGTH_SHORT).show();
                        }
                        quality.setEnabled(true);
                    }));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void showFailure(View view) {
        Toast.makeText(view.getContext(), R.string.ng_camera_error, Toast.LENGTH_SHORT).show();
    }
}
