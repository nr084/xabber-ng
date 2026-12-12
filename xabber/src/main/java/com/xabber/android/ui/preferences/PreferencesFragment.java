package com.xabber.android.ui.preferences;


import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceManager;
import android.widget.BaseAdapter;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

import com.xabber.android.R;
import com.xabber.android.ui.activity.PreferenceSummaryHelperActivity;
import java.util.Locale;

public class PreferencesFragment extends android.preference.PreferenceFragment implements SharedPreferences.OnSharedPreferenceChangeListener {

    private OnPreferencesFragmentInteractionListener mListener;
    private Preference languagePreference;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.preference_editor);
        findPreference(getString(R.string.preference_chats))
                .setIntent(new android.content.Intent(getActivity(), ChatGlobalSettings.class));
        languagePreference = findPreference(getString(R.string.ng_app_language_key));
        languagePreference.setOnPreferenceClickListener(preference -> {
            showLanguagePicker();
            return true;
        });

        Preference about = getPreferenceScreen().findPreference(getString(R.string.preference_about_key));
        about.setSummary(getString(R.string.application_title_full) + "\n" + mListener.getVersionName());

        PreferenceSummaryHelperActivity.updateSummary(getPreferenceScreen());
    }

    @Override
    public void onResume() {
        super.onResume();
        Locale current = AppCompatDelegate.getApplicationLocales().get(0);
        languagePreference.setSummary(current == null ? getString(R.string.ng_app_language_system)
                : current.getDisplayName(current));
        BaseAdapter adapter = (BaseAdapter) getPreferenceScreen().getRootAdapter();
        adapter.notifyDataSetChanged();
        PreferenceManager.getDefaultSharedPreferences(getActivity())
                .registerOnSharedPreferenceChangeListener(this);
    }

    private void showLanguagePicker() {
        String[] tags = {"", "en", "ru"};
        CharSequence[] names = {getString(R.string.ng_app_language_system), "English", "Русский"};
        Locale current = AppCompatDelegate.getApplicationLocales().get(0);
        String language = current == null ? "" : current.getLanguage();
        int selected = java.util.Arrays.asList(tags).indexOf(language);
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.ng_app_language)
                .setSingleChoiceItems(names, selected, (dialog, index) -> {
                    dialog.dismiss();
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags[index]));
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void onPause() {
        super.onPause();
        PreferenceManager.getDefaultSharedPreferences(getActivity())
                .unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onAttach(Activity activity) {
        super.onAttach(activity);
        try {
            mListener = (OnPreferencesFragmentInteractionListener) activity;
        } catch (ClassCastException e) {
            throw new ClassCastException(activity.toString()
                    + " must implement OnPreferencesFragmentInteractionListener");
        }
    }

    @Override
    public void onDetach() {
        super.onDetach();
        mListener = null;
    }

    public interface OnPreferencesFragmentInteractionListener {
        String getVersionName();
        void onThemeChanged();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (key.equals(getString(R.string.interface_theme_key))) {
            mListener.onThemeChanged();
        }
    }
}
