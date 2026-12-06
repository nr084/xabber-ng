package com.xabber.android.ui.preferences;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import com.xabber.android.R;
import com.xabber.android.data.intent.AccountIntentBuilder;
import com.xabber.android.ui.activity.OmemoDevicesActivity;

public class SecuritySettingsFragment extends PreferenceFragment {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        var account = AccountIntentBuilder.getAccount(getActivity().getIntent());
        if (account != null) {
            var screen = getPreferenceManager().createPreferenceScreen(getActivity());
            var devices = new Preference(getActivity());
            devices.setTitle(R.string.omemo_my_devices);
            devices.setSummary(R.string.omemo_my_devices_summary);
            devices.setIntent(OmemoDevicesActivity.createOwnIntent(getActivity(), account));
            screen.addPreference(devices);
            var appSettings = new Preference(getActivity());
            appSettings.setTitle(R.string.ng_app_encryption_settings);
            appSettings.setIntent(new Intent(getActivity(), SecuritySettings.class));
            screen.addPreference(appSettings);
            setPreferenceScreen(screen);
            return;
        }
        addPreferencesFromResource(R.xml.preference_security);
        findPreference("clear_xmpp_certificate_pins").setOnPreferenceClickListener(preference -> {
            new AlertDialog.Builder(getActivity())
                    .setTitle(R.string.ng_settings_clear)
                    .setMessage(R.string.ng_settings_clear_summary)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok, (dialog, button) ->
                            getActivity().getSharedPreferences("xmpp_certificate_pins", Context.MODE_PRIVATE)
                                    .edit().clear().apply())
                    .show();
            return true;
        });
    }
}
