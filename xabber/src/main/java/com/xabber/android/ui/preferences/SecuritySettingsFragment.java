package com.xabber.android.ui.preferences;

import android.app.AlertDialog;
import android.content.Context;
import android.preference.ListPreference;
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
            var pq = new Preference(getActivity());
            pq.setTitle(R.string.omemo_my_devices);
            pq.setSummary(R.string.ng_monocles_account_summary);
            pq.setIntent(OmemoDevicesActivity.createOwnPqIntent(getActivity(), account));
            var policy = new ListPreference(getActivity());
            policy.setPersistent(false);
            policy.setTitle(R.string.ng_account_encryption_policy);
            policy.setDialogTitle(R.string.ng_account_encryption_policy);
            policy.setEntries(R.array.ng_account_encryption_labels);
            policy.setEntryValues(new CharSequence[]{"chat_manual", "chat_no_otr", "monocles_pq", "omemo2",
                    "omemo", "otr", "chat_auto_otr", "disabled"});
            policy.setValue(SettingsManager.accountChatEncryption(account).name());
            policy.setSummary("%s");
            policy.setOnPreferenceChangeListener((preference, value) -> {
                var selected = SettingsManager.AccountChatEncryption.valueOf((String) value);
                if (!SettingsManager.setAccountChatEncryption(account, selected)) {
                    com.xabber.android.data.Application.getInstance().onError(R.string.omemo_storage_error);
                    return false;
                }
                return true;
            });
            screen.addPreference(pq);
            screen.addPreference(policy);
            screen.addPreference(devices);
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
