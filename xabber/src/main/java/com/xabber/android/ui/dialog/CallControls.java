package com.xabber.android.ui.dialog;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.PowerManager;
import android.view.Gravity;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ToggleButton;
import com.xabber.android.R;

public final class CallControls implements AutoCloseable {
    private final AudioManager audio;
    private final int previousMode;
    private final boolean previousSpeaker;
    private final AudioDeviceInfo previousDevice;
    private final LinearLayout panel;
    private boolean routeChanged;
    private final ToggleButton speaker;
    private final PowerManager.WakeLock proximity;
    private boolean proximityEnabled;
    private boolean modeChanged;
    private Object communicationListener;
    private AlertDialog deviceDialog;

    @SuppressWarnings("deprecation")
    public CallControls(CallScreen screen, Runnable hangUp) {
        android.content.Context context = screen.getContext();
        audio = context.getSystemService(AudioManager.class);
        previousMode = audio.getMode();
        previousSpeaker = audio.isSpeakerphoneOn();
        previousDevice = Build.VERSION.SDK_INT >= 31 ? audio.getCommunicationDevice() : null;
        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), 0, dp(16), dp(14));
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(14), 0, dp(8));

        PowerManager power = context.getSystemService(PowerManager.class);
        proximity = power != null && power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)
                ? power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "xabber:audio-call") : null;
        speaker = new ToggleButton(context);
        speaker.setAllCaps(false);
        speaker.setTextOn(context.getString(R.string.ng_call_speaker_on));
        speaker.setTextOff(context.getString(R.string.ng_call_speaker));
        speaker.setChecked(previousDevice == null ? previousSpeaker :
                previousDevice.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        styleControl(speaker, speaker.isChecked() ? R.drawable.ng_call_speaker_on : R.drawable.ng_call_speaker);
        row.addView(speaker, new LinearLayout.LayoutParams(-2, -2));
        speaker.setOnClickListener(v -> {
            if (!setSpeaker(speaker.isChecked())) {
                speaker.setChecked(!speaker.isChecked());
                android.widget.Toast.makeText(context, R.string.ng_call_route_unavailable,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
            setControlIcon(speaker, speaker.isChecked() ? R.drawable.ng_call_speaker_on : R.drawable.ng_call_speaker);
            updateProximity();
        });

        ImageButton end = new ImageButton(context);
        end.setImageResource(R.drawable.ng_call_end);
        end.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        end.setContentDescription(context.getString(R.string.ng_call_end_action));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xFFBD252D);
        end.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), circle, null));
        end.setOnClickListener(v -> hangUp.run());
        LinearLayout.LayoutParams endSize = new LinearLayout.LayoutParams(dp(64), dp(64));
        endSize.setMarginStart(dp(24));
        row.addView(end, endSize);
        panel.addView(row);
        if (Build.VERSION.SDK_INT >= 31) {
            android.widget.Button route = new android.widget.Button(context);
            route.setText(R.string.ng_call_audio_device);
            route.setAllCaps(false);
            styleControl(route, R.drawable.ng_call_audio_device);
            route.setOnClickListener(v -> chooseAudioDevice());
            LinearLayout.LayoutParams routeSize = new LinearLayout.LayoutParams(-2, -2);
            routeSize.gravity = Gravity.CENTER;
            panel.addView(route, routeSize);
        }
        screen.setControls(panel);
    }

    LinearLayout panel() { return panel; }

    @android.annotation.TargetApi(31)
    private void chooseAudioDevice() {
        var devices = audio.getAvailableCommunicationDevices();
        if (devices.isEmpty()) return;
        var context = panel.getContext();
        CharSequence[] labels = new CharSequence[devices.size()];
        int selected = -1;
        AudioDeviceInfo current = audio.getCommunicationDevice();
        for (int i = 0; i < devices.size(); i++) {
            AudioDeviceInfo device = devices.get(i);
            labels[i] = switch (device.getType()) {
                case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> context.getString(R.string.ng_call_earpiece);
                case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> context.getString(R.string.ng_call_speaker);
                default -> device.getProductName();
            };
            if (current != null && current.getId() == device.getId()) selected = i;
        }
        deviceDialog = new AlertDialog.Builder(context).setTitle(R.string.ng_call_audio_device)
                .setSingleChoiceItems(labels, selected, (dialog, index) -> {
                    useCommunicationMode();
                    AudioDeviceInfo device = devices.get(index);
                    if (audio.setCommunicationDevice(device)) {
                        routeChanged = true;
                        speaker.setChecked(device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
                        setControlIcon(speaker, speaker.isChecked()
                                ? R.drawable.ng_call_speaker_on : R.drawable.ng_call_speaker);
                        updateProximity();
                    } else {
                        android.widget.Toast.makeText(context, R.string.ng_call_route_unavailable,
                                android.widget.Toast.LENGTH_SHORT).show();
                    }
                    dialog.dismiss();
                }).show();
    }

    public void enableProximity() {
        if (proximityEnabled || proximity == null) return;
        proximityEnabled = true;
        useCommunicationMode();
        if (Build.VERSION.SDK_INT >= 31) {
            AudioManager.OnCommunicationDeviceChangedListener listener = device -> updateProximity();
            audio.addOnCommunicationDeviceChangedListener(panel.getContext().getMainExecutor(), listener);
            communicationListener = listener;
        }
        updateProximity();
    }

    @SuppressWarnings("deprecation")
    private void updateProximity() {
        if (proximity == null) return;
        AudioDeviceInfo device = Build.VERSION.SDK_INT >= 31 ? audio.getCommunicationDevice() : null;
        boolean earpiece = Build.VERSION.SDK_INT >= 31
                ? device != null && device.getType() == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                : !audio.isWiredHeadsetOn() && !audio.isBluetoothScoOn() && !audio.isSpeakerphoneOn();
        boolean atEar = proximityEnabled && !speaker.isChecked() && earpiece;
        if (atEar && !proximity.isHeld()) proximity.acquire();
        if (!atEar && proximity.isHeld()) proximity.release();
    }

    static void styleControl(android.widget.Button button, int icon) {
        float density = button.getResources().getDisplayMetrics().density;
        var resources = button.getResources();
        var theme = button.getContext().getTheme();
        var background = new StateListDrawable();
        int active = resources.getColor(R.color.ng_call_control_active, theme);
        background.addState(new int[]{android.R.attr.state_checked}, roundedControl(active, density));
        background.addState(new int[]{android.R.attr.state_selected}, roundedControl(active, density));
        background.addState(new int[0], roundedControl(resources.getColor(R.color.ng_call_control_surface, theme), density));
        button.setStateListAnimator(null);
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(resources.getColor(R.color.ng_call_control_ripple, theme)), background, null));
        setControlIcon(button, icon);
        button.setCompoundDrawablePadding(Math.round(5 * density));
        int height = Math.round(64 * density);
        button.setMinHeight(height);
        button.setMinimumHeight(height);
        int horizontal = Math.round(14 * density);
        int vertical = Math.round(7 * density);
        button.setPadding(horizontal, vertical, horizontal, vertical);
    }

    static void setControlIcon(android.widget.Button button, int icon) {
        button.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        button.setCompoundDrawableTintList(button.getTextColors());
    }

    private static GradientDrawable roundedControl(int color, float density) {
        var shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(20 * density);
        return shape;
    }

    private int dp(int value) {
        return Math.round(panel.getResources().getDisplayMetrics().density * value);
    }

    @SuppressWarnings("deprecation")
    private boolean setSpeaker(boolean enabled) {
        useCommunicationMode();
        routeChanged = true;
        if (Build.VERSION.SDK_INT < 31) {
            audio.setSpeakerphoneOn(enabled);
            return true;
        }
        if (!enabled) {
            audio.clearCommunicationDevice();
            return true;
        }
        for (AudioDeviceInfo device : audio.getAvailableCommunicationDevices()) {
            if (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                return audio.setCommunicationDevice(device);
            }
        }
        return false;
    }

    private void useCommunicationMode() {
        if (audio.getMode() != AudioManager.MODE_IN_COMMUNICATION) {
            audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
            modeChanged = true;
        }
    }

    @Override @SuppressWarnings("deprecation")
    public void close() {
        if (deviceDialog != null) {
            deviceDialog.dismiss();
            deviceDialog = null;
        }
        proximityEnabled = false;
        if (Build.VERSION.SDK_INT >= 31 && communicationListener != null) {
            audio.removeOnCommunicationDeviceChangedListener(
                    (AudioManager.OnCommunicationDeviceChangedListener) communicationListener);
            communicationListener = null;
        }
        updateProximity();
        if (routeChanged) {
            routeChanged = false;
            if (Build.VERSION.SDK_INT >= 31) {
                audio.clearCommunicationDevice();
            } else {
                audio.setSpeakerphoneOn(previousSpeaker);
            }
        }
        if (modeChanged) {
            modeChanged = false;
            audio.setMode(previousMode);
        }
    }
}
