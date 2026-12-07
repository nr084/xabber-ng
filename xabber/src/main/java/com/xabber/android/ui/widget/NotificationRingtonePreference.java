package com.xabber.android.ui.widget;

import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.media.RingtoneManager;
import android.preference.RingtonePreference;
import android.provider.Settings;
import android.util.AttributeSet;

import androidx.appcompat.app.AlertDialog;

import com.xabber.android.R;

public final class NotificationRingtonePreference extends RingtonePreference {
    public NotificationRingtonePreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override protected void onClick() {
        Context context = getContext();
        int[] labels = isSendSound()
                ? new int[] {R.string.ng_sound_silent, R.string.ng_sound_xabber, R.string.ng_sound_glide,
                        R.string.ng_sound_soft_click, R.string.ng_sound_external}
                : new int[] {R.string.ng_sound_default, R.string.ng_sound_xabber, R.string.ng_sound_oh_oh,
                        R.string.ng_sound_bubbles, R.string.ng_sound_external};
        CharSequence[] choices = new CharSequence[labels.length];
        for (int i = 0; i < labels.length; i++) choices[i] = context.getText(labels[i]);
        new AlertDialog.Builder(context)
                .setTitle(getTitle())
                .setItems(choices, (dialog, index) -> {
                    int label = labels[index];
                    if (label == R.string.ng_sound_external) {
                        openAndroidPicker();
                        return;
                    }
                    Uri uri = label == R.string.ng_sound_silent ? null : label == R.string.ng_sound_default
                            ? Settings.System.DEFAULT_NOTIFICATION_URI : bundledSound(context, soundResource(label));
                    if (callChangeListener(uri == null ? "" : uri.toString())) onSaveRingtone(uri);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void openAndroidPicker() {
        super.onClick();
    }

    private boolean isSendSound() {
        return getContext().getString(R.string.ng_send_sound_key).equals(getKey());
    }

    @Override protected void onSaveRingtone(Uri uri) {
        super.onSaveRingtone(uri);
        if (isSendSound()) refreshSendSummary();
    }

    public void refreshSendSummary() {
        Context context = getContext();
        Uri selected = com.xabber.android.data.SettingsManager.messageSendSound();
        int[] labels = {R.string.ng_sound_xabber, R.string.ng_sound_glide, R.string.ng_sound_soft_click};
        if (selected == null) {
            setSummary(R.string.ng_sound_silent);
            return;
        }
        for (int label : labels) {
            if (selected.equals(bundledSound(context, soundResource(label)))) {
                setSummary(label);
                return;
            }
        }
        var ringtone = RingtoneManager.getRingtone(context, selected);
        setSummary(ringtone == null ? context.getText(R.string.ng_sound_unknown) : ringtone.getTitle(context));
    }

    private static int soundResource(int label) {
        if (label == R.string.ng_sound_glide) return R.raw.message_send_glide;
        if (label == R.string.ng_sound_soft_click) return R.raw.message_send_soft_click;
        if (label == R.string.ng_sound_oh_oh) return R.raw.notification_oh_oh;
        if (label == R.string.ng_sound_bubbles) return R.raw.notification_bubbles;
        return R.raw.message_alert;
    }

    public static Uri bundledSound(Context context, int resourceId) {
        return new Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
                .authority(context.getPackageName())
                .appendPath("raw")
                .appendPath(context.getResources().getResourceEntryName(resourceId))
                .build();
    }
}
