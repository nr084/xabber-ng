package com.xabber.android.ui.preferences;

import androidx.appcompat.app.AlertDialog;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.RingtonePreference;
import android.provider.Settings;
import androidx.annotation.RequiresApi;
import androidx.annotation.StringRes;
import android.widget.Toast;

import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.call.CallRingtoneChannels;
import com.xabber.android.data.notification.MessageNotificationCreator;
import com.xabber.android.data.notification.NotificationChannelUtils;
import com.xabber.android.data.notification.custom_notification.CustomNotifyPrefsManager;

import static com.xabber.android.data.SettingsManager.NOTIFICATION_PREFERENCES;

@RequiresApi(api = Build.VERSION_CODES.O)
public class ChannelSettingsFragment extends BaseSoundPrefFragment<ChannelRingtoneHolder> {

    private static final int PICK_AUDIO_RINGTONE = 701;
    private static final int PICK_VIDEO_RINGTONE = 702;
    private NotificationManager notificationManager;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getPreferenceManager().setSharedPreferencesName(NOTIFICATION_PREFERENCES);
        addPreferencesFromResource(R.xml.preference_notifications);
        notificationManager = (NotificationManager) getActivity().getSystemService(Context.NOTIFICATION_SERVICE);

        Preference resetPreference = getPreferenceScreen().findPreference(getString(R.string.events_reset_key));
        if (resetPreference != null) {
            resetPreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                @Override
                public boolean onPreferenceClick(Preference preference) {
                    AlertDialog.Builder builder = new AlertDialog.Builder(getActivity());
                    builder.setMessage(R.string.events_reset_alert)
                            .setPositiveButton(R.string.category_reset, new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    Toast.makeText(getActivity(), R.string.events_reset_toast, Toast.LENGTH_SHORT).show();
                                    SettingsManager.resetPreferences(getActivity(), NOTIFICATION_PREFERENCES);
                                    NotificationChannelUtils.resetMessageChannels(notificationManager);
                                    CallRingtoneChannels.set(getActivity(), false, CallRingtoneChannels.SYSTEM_RINGTONE);
                                    CallRingtoneChannels.set(getActivity(), true, CallRingtoneChannels.SYSTEM_RINGTONE);
                                    ((NotificationsSettings) getActivity()).restartFragment();
                                }
                            })
                            .setNegativeButton(R.string.cancel, new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    dialog.dismiss();
                                }
                            });
                    builder.create().show();
                    return true;
                }
            });
        }

        Preference removeCustomNotifPreference = getPreferenceScreen()
                .findPreference(getString(R.string.events_remove_all_custom_key));
        if (removeCustomNotifPreference != null) {
            removeCustomNotifPreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                @Override
                public boolean onPreferenceClick(Preference preference) {
                    AlertDialog.Builder builder = new AlertDialog.Builder(getActivity());
                    builder.setMessage(R.string.events_remove_all_custom_summary)
                            .setPositiveButton(R.string.remove, new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    Toast.makeText(getActivity(), R.string.events_reset_toast, Toast.LENGTH_SHORT).show();
                                    CustomNotifyPrefsManager.getInstance().deleteAllNotifyPrefs(notificationManager);
                                    ((NotificationsSettings) getActivity()).restartFragment();
                                }
                            })
                            .setNegativeButton(R.string.cancel, new DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(DialogInterface dialog, int which) {
                                    dialog.dismiss();
                                }
                            });
                    builder.create().show();
                    return true;
                }
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        loadCallRingtone(false);
        loadCallRingtone(true);
        loadSound(R.string.events_sound_key, NotificationChannelUtils.ChannelType.privateChat);
        loadSound(R.string.events_sound_muc_key, NotificationChannelUtils.ChannelType.groupChat);
        loadSound(R.string.chats_attention_sound_key, NotificationChannelUtils.ChannelType.attention);
        ((com.xabber.android.ui.widget.NotificationRingtonePreference) findPreference(
                getString(R.string.ng_send_sound_key))).refreshSendSummary();

        loadVibro(R.string.events_vibro_chat_key, NotificationChannelUtils.ChannelType.privateChat);
        loadVibro(R.string.events_vibro_muc_key, NotificationChannelUtils.ChannelType.groupChat);
    }

    private void loadCallRingtone(boolean video) {
        Preference preference = findPreference(video ? "video_call_ringtone" : "audio_call_ringtone");
        NotificationChannel channel = CallRingtoneChannels.get(getActivity(), video);
        Uri sound = channel.getSound();
        preference.setSummary(CallRingtoneChannels.SYSTEM_RINGTONE.equals(sound)
                ? getString(R.string.ng_system_call_ringtone) : getSoundTitle(channel));
        preference.setOnPreferenceClickListener(item -> {
            NotificationChannel current = CallRingtoneChannels.get(getActivity(), video);
            Intent picker = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, CallRingtoneChannels.SYSTEM_RINGTONE)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current.getSound())
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, item.getTitle());
            try {
                startActivityForResult(picker, video ? PICK_VIDEO_RINGTONE : PICK_AUDIO_RINGTONE);
            } catch (ActivityNotFoundException e) {
                startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getActivity().getPackageName())
                        .putExtra(Settings.EXTRA_CHANNEL_ID, current.getId()));
            }
            return true;
        });
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_AUDIO_RINGTONE && requestCode != PICK_VIDEO_RINGTONE) return;
        if (resultCode != Activity.RESULT_OK || data == null || getActivity() == null) return;
        Uri sound = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        if (sound == null) return;
        boolean video = requestCode == PICK_VIDEO_RINGTONE;
        CallRingtoneChannels.set(getActivity(), video, sound);
        loadCallRingtone(video);
    }

    private void loadVibro(@StringRes int resid, final NotificationChannelUtils.ChannelType type) {
        ListPreference preference = (ListPreference) getPreferenceScreen().findPreference(getString(resid));
        preference.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                NotificationChannelUtils.updateMessageChannel(notificationManager, type, null,
                        MessageNotificationCreator.getVibroValue(((String)newValue), getActivity()),
                        null);
                return true;
            }
        });
    }

    private void loadSound(@StringRes int resid, final NotificationChannelUtils.ChannelType type) {
        NotificationChannel channel = NotificationChannelUtils.getMessageChannel(notificationManager, type);
        RingtonePreference preference = (RingtonePreference) getPreferenceScreen().findPreference(getString(resid));

        preference.setSummary(getSoundTitle(channel));
        preference.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                return trySetNewRingtone(new ChannelRingtoneHolder(newValue.toString(), type));
            }
        });
    }

    private String getSoundTitle(NotificationChannel channel) {
        if (channel == null) return null;
        Uri uri = channel.getSound();
        if (uri == null) return getString(R.string.ng_sound_silent);
        if (android.provider.Settings.System.DEFAULT_NOTIFICATION_URI.equals(uri)) return getString(R.string.ng_sound_default);
        if (uri.equals(com.xabber.android.ui.widget.NotificationRingtonePreference.bundledSound(getActivity(), R.raw.message_alert)))
            return getString(R.string.ng_sound_xabber);
        if (uri.equals(com.xabber.android.ui.widget.NotificationRingtonePreference.bundledSound(getActivity(), R.raw.notification_oh_oh)))
            return getString(R.string.ng_sound_oh_oh);
        if (uri.equals(com.xabber.android.ui.widget.NotificationRingtonePreference.bundledSound(getActivity(), R.raw.notification_bubbles)))
            return getString(R.string.ng_sound_bubbles);
        Ringtone ringtone = RingtoneManager.getRingtone(getActivity(), uri);
        if (ringtone != null) return ringtone.getTitle(getActivity());
        else return getString(R.string.ng_sound_unknown);
    }

    @Override
    protected void setNewRingtone(ChannelRingtoneHolder ringtoneHolder) {
        Uri sound = ringtoneHolder.uri.isEmpty() ? null : Uri.parse(ringtoneHolder.uri);
        NotificationChannelUtils.applyMessageSound(notificationManager, ringtoneHolder.type, sound);
        int key = switch (ringtoneHolder.type) {
            case privateChat -> R.string.events_sound_key;
            case groupChat -> R.string.events_sound_muc_key;
            case attention -> R.string.chats_attention_sound_key;
            default -> 0;
        };
        if (key != 0) loadSound(key, ringtoneHolder.type);
    }
}
