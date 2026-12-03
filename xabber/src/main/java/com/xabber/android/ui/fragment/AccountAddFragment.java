package com.xabber.android.ui.fragment;

import android.app.Activity;
import android.app.Fragment;
import android.os.Bundle;
import android.text.method.LinkMovementMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.NetworkException;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.xaccount.XabberAccountManager;
import com.xabber.android.ui.activity.AccountActivity;
import com.xabber.android.ui.activity.AccountAddActivity;
import com.xabber.android.ui.dialog.OrbotInstallerDialog;
import com.xabber.android.ui.helper.OrbotHelper;

public class AccountAddFragment extends Fragment implements View.OnClickListener {

    private CheckBox storePasswordView;
    private CheckBox chkSync;
    private CheckBox chkRequireTLS;
    private CheckBox chkUseTOR;
    private CheckBox createAccountCheckBox;
    private LinearLayout passwordConfirmView;
    private CheckBox manualEndpoint;
    private EditText endpointHost;
    private EditText endpointPort;
    private EditText userView;
    private EditText passwordView;
    private EditText passwordConfirmEditText;

    public static AccountAddFragment newInstance() {
        return new AccountAddFragment();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_account_add, container, false);

        storePasswordView = (CheckBox) view.findViewById(R.id.store_password);
        chkSync = (CheckBox) view.findViewById(R.id.chkSync);
        if (XabberAccountManager.getInstance().getAccount() == null) {
            chkSync.setVisibility(View.GONE);
            chkSync.setChecked(false);
        }

        chkRequireTLS = view.findViewById(R.id.chkRequireTLS);
        chkUseTOR = view.findViewById(R.id.chkUseTOR);
        createAccountCheckBox = (CheckBox) view.findViewById(R.id.register_account);
        createAccountCheckBox.setOnClickListener(this);

        userView = (EditText) view.findViewById(R.id.account_user_name);
        passwordView = (EditText) view.findViewById(R.id.account_password);
        passwordConfirmEditText = (EditText) view.findViewById(R.id.confirm_password);

        passwordConfirmView = (LinearLayout) view.findViewById(R.id.confirm_password_layout);

        ((TextView) view.findViewById(R.id.account_help))
                .setMovementMethod(LinkMovementMethod.getInstance());

        manualEndpoint = view.findViewById(R.id.manual_endpoint);
        endpointHost = view.findViewById(R.id.endpoint_host);
        endpointPort = view.findViewById(R.id.endpoint_port);
        View endpointFields = view.findViewById(R.id.endpoint_fields);
        manualEndpoint.setOnCheckedChangeListener((button, checked) ->
                endpointFields.setVisibility(checked ? View.VISIBLE : View.GONE));
        return view;
    }

    @Override
    public void onClick(View v) {
        if ((v.getId()) == R.id.register_account) {
            if(createAccountCheckBox.isChecked()) {
                passwordConfirmView.setVisibility(View.VISIBLE);
            } else {
                passwordConfirmView.setVisibility(View.GONE);
            }
        }
    }

    public void addAccount() {
        if (chkUseTOR.isChecked() && !OrbotHelper.isOrbotInstalled()) {
            OrbotInstallerDialog.newInstance().show(getFragmentManager(), OrbotInstallerDialog.class.getName());
            return;
        }

        if (createAccountCheckBox.isChecked() &&
                !passwordView.getText().toString().contentEquals(passwordConfirmEditText.getText().toString())) {
            Toast.makeText(getActivity(), getString(R.string.CONFIRM_PASSWORD), Toast.LENGTH_LONG).show();
            return;
        }

        String host = "";
        int port = 5222;
        if (manualEndpoint.isChecked()) {
            host = endpointHost.getText().toString().trim();
            if (host.isEmpty()) {
                endpointHost.setError(getString(R.string.account_host));
                endpointHost.requestFocus();
                return;
            }
            try {
                port = Integer.parseInt(endpointPort.getText().toString());
            } catch (NumberFormatException invalid) {
                port = 0;
            }
            if (port < 1 || port > 65535) {
                endpointPort.setError(getString(R.string.account_invalid_port_range));
                endpointPort.requestFocus();
                return;
            }
        }
        AccountJid account;
        try {
            account = AccountManager.getInstance().addAccount(
                    userView.getText().toString().trim(),
                    passwordView.getText().toString(),
                    "",
                    false,
                    storePasswordView.isChecked(),
                    chkSync.isChecked(),
                    chkUseTOR.isChecked(),
                    createAccountCheckBox.isChecked(), true,
                    chkRequireTLS.isChecked(), host, port);
        } catch (NetworkException e) {
            Application.getInstance().onError(e);
            return;
        }

        // update remote settings
        if (chkSync.isChecked()) XabberAccountManager.getInstance().updateSettingsWithSaveLastAccount(account);

        getActivity().setResult(Activity.RESULT_OK, AccountAddActivity.createAuthenticatorResult(account));
        startActivity(AccountActivity.createIntent(getActivity(), account));
        getActivity().finish();
    }
}
