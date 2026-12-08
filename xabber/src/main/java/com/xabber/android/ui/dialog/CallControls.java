package com.xabber.android.ui.dialog;

import android.app.AlertDialog;
import android.content.Context;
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
import android.view.View;
import android.widget.Button;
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
    private android.media.AudioDeviceCallback devicesListener;
    private final PowerManager.WakeLock proximity;
    private boolean proximityEnabled;
    private boolean modeChanged;
    private Object communicationListener;
    private AlertDialog deviceDialog;

    @SuppressWarnings("deprecation")
    public CallControls(CallScreen screen, Runnable hangUp, java.util.function.Consumer<Boolean> microphoneMuted) {
        Context context = screen.getContext();
        audio = context.getSystemService(AudioManager.class);
        previousMode = audio.getMode();
        previousSpeaker = audio.isSpeakerphoneOn();
        previousDevice = Build.VERSION.SDK_INT >= 31 ? audio.getCommunicationDevice() : null;
        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(0, 0, 0, dp(4));
        LinearLayout row = createControlRow();

        PowerManager power = context.getSystemService(PowerManager.class);
        proximity = power != null && power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)
                ? power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "xabber:audio-call") : null;
        speaker = new ToggleButton(context);
        speaker.setTextOn(context.getString(R.string.ng_call_speaker_on));
        speaker.setTextOff(context.getString(R.string.ng_call_speaker));
        speaker.setChecked(previousDevice == null ? previousSpeaker :
                previousDevice.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
        styleControl(speaker, speaker.isChecked() ? R.drawable.ng_call_speaker_on : R.drawable.ng_call_speaker);
        addControl(row, speaker);
        speaker.setOnClickListener(v -> {
            if (!setSpeaker(speaker.isChecked())) {
                speaker.setChecked(!speaker.isChecked());
                android.widget.Toast.makeText(context, R.string.ng_call_route_unavailable,
                        android.widget.Toast.LENGTH_SHORT).show();
            }
            setControlIcon(speaker, speaker.isChecked() ? R.drawable.ng_call_speaker_on : R.drawable.ng_call_speaker);
            updateProximity();
        });

        ToggleButton microphone = new ToggleButton(context);
        microphone.setTextOff(context.getString(R.string.ng_call_mic));
        microphone.setTextOn(context.getString(R.string.ng_call_mic_muted));
        styleControl(microphone, R.drawable.ng_call_microphone);
        microphone.setOnCheckedChangeListener((button, muted) -> {
            microphoneMuted.accept(muted);
            setControlIcon(microphone, muted ? R.drawable.ng_call_microphone_off : R.drawable.ng_call_microphone);
        });
        addControl(row, microphone);

        Button route = new Button(context);
        route.setText(R.string.ng_call_audio_device);
        styleControl(route, R.drawable.ng_call_audio_device);
        route.setOnClickListener(v -> chooseAudioDevice());
        route.setVisibility(Build.VERSION.SDK_INT >= 31 ? View.VISIBLE : View.GONE);
        addControl(row, route);

        Button end = new Button(context);
        end.setText(R.string.ng_call_end_label);
        end.setContentDescription(context.getString(R.string.ng_call_end_action));
        styleControl(end, R.drawable.ng_call_end, true);
        end.setOnClickListener(v -> hangUp.run());
        addControl(row, end);
        panel.addView(row);
        screen.setControls(panel);
    }

    LinearLayout panel() { return panel; }

    LinearLayout createControlRow() {
        LinearLayout row = new LinearLayout(panel.getContext());
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, dp(8), 0, 0);
        return row;
    }

    void addControl(LinearLayout row, View control) {
        float fontScale = panel.getResources().getConfiguration().fontScale;
        int height = dp(70 + Math.round(32 * Math.max(0, fontScale - 1)));
        var size = new LinearLayout.LayoutParams(0, height, 1);
        size.setMarginStart(dp(4));
        size.setMarginEnd(dp(4));
        row.addView(control, size);
    }

    void addCameraRow(LinearLayout row) {
        panel.addView(row, 0);
    }

    @android.annotation.TargetApi(31)
    private void chooseAudioDevice() {
        if (deviceDialog != null) deviceDialog.dismiss();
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
        deviceDialog = new AlertDialog.Builder(context, R.style.NgPlatformAlertDialog_Dark).setTitle(R.string.ng_call_audio_device)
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

    public void activate(boolean useProximity) {
        proximityEnabled = useProximity;
        useCommunicationMode();
        if (Build.VERSION.SDK_INT >= 31 && communicationListener == null) {
            AudioManager.OnCommunicationDeviceChangedListener listener = device -> syncRoute();
            audio.addOnCommunicationDeviceChangedListener(panel.getContext().getMainExecutor(), listener);
            communicationListener = listener;
            devicesListener = new android.media.AudioDeviceCallback() {
                @Override public void onAudioDevicesAdded(AudioDeviceInfo[] devices) { refreshDevicePicker(); }
                @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) { refreshDevicePicker(); }
            };
            audio.registerAudioDeviceCallback(devicesListener,
                    new android.os.Handler(android.os.Looper.getMainLooper()));
            syncRoute();
        }
        updateProximity();
    }

    private void refreshDevicePicker() {
        syncRoute();
        if (deviceDialog != null && deviceDialog.isShowing()) chooseAudioDevice();
    }

    private void syncRoute() {
        if (Build.VERSION.SDK_INT >= 31) {
            AudioDeviceInfo device = audio.getCommunicationDevice();
            speaker.setChecked(device != null && device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER);
            setControlIcon(speaker, speaker.isChecked() ? R.drawable.ng_call_speaker_on : R.drawable.ng_call_speaker);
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

    static void styleControl(Button button, int icon) {
        styleControl(button, icon, false);
    }

    private static void styleControl(Button button, int icon, boolean destructive) {
        float density = button.getResources().getDisplayMetrics().density;
        var resources = button.getResources();
        var theme = button.getContext().getTheme();
        var background = new StateListDrawable();
        int active = resources.getColor(R.color.ng_call_control_active, theme);
        int surface = resources.getColor(
                destructive ? R.color.ng_call_control_end : R.color.ng_call_control_surface, theme);
        background.addState(new int[]{android.R.attr.state_checked}, roundedControl(active, density));
        background.addState(new int[]{android.R.attr.state_selected}, roundedControl(active, density));
        background.addState(new int[0], roundedControl(surface, density));
        button.setStateListAnimator(null);
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(resources.getColor(R.color.ng_call_control_ripple, theme)), background, null));
        button.setAllCaps(false);
        button.setTextColor(new ColorStateList(
                new int[][]{new int[]{-android.R.attr.state_enabled}, new int[0]},
                new int[]{0xFF9BA4B2, Color.WHITE}));
        button.setTextSize(12);
        button.setMaxLines(2);
        button.setEllipsize(android.text.TextUtils.TruncateAt.END);
        button.setGravity(Gravity.CENTER);
        button.setAlpha(1);
        setControlIcon(button, icon);
        button.setCompoundDrawablePadding(Math.round(5 * density));
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        int inset = Math.round(6 * density);
        button.setPadding(inset, inset, inset, inset);
    }

    static void setControlIcon(Button button, int icon) {
        button.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        button.setCompoundDrawableTintList(button.getTextColors());
    }

    private static GradientDrawable roundedControl(int color, float density) {
        var shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(18 * density);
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
        if (devicesListener != null) {
            audio.unregisterAudioDeviceCallback(devicesListener);
            devicesListener = null;
        }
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
