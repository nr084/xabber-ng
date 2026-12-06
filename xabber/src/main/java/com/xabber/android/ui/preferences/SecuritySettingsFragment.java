package com.xabber.android.ui.preferences;

import android.app.AlertDialog;
import android.content.Context;
import android.preference.ListPreference;
import android.preference.PreferenceCategory;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import com.xabber.android.R;
import com.xabber.android.data.SettingsManager;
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
            var omemo = new PreferenceCategory(getActivity());
            omemo.setTitle(R.string.ng_settings_e2ee);
            screen.addPreference(omemo);
            omemo.addPreference(devices);

            var otr = new PreferenceCategory(getActivity());
            otr.setTitle(R.string.ng_settings_otr);
            screen.addPreference(otr);
            var mode = new ListPreference(getActivity());
            mode.setPersistent(false);
            mode.setTitle(R.string.ng_settings_otr_mode);
            mode.setEntries(R.array.security_otr_mode_entries);
            mode.setEntryValues(R.array.security_otr_mode_entryvalues);
            mode.setValue(SettingsManager.securityOtrModeValue(account));
            mode.setSummary("%s");
            mode.setOnPreferenceChangeListener((preference, value) -> {
                SettingsManager.setSecurityOtrMode(account, (String) value);
                return true;
            });
            otr.addPreference(mode);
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
