/**
 * Copyright (c) 2013, Redsolution LTD. All rights reserved.
 *
 * This file is part of Xabber project; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License, Version 3.
 *
 * Xabber is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License,
 * along with this program. If not, see http://www.gnu.org/licenses/.
 */
package com.xabber.android.ui.dialog;

import androidx.appcompat.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.file.FileManager;
import com.xabber.android.data.message.MessageManager;
import com.xabber.android.data.roster.RosterManager;
import com.xabber.android.service.AttachmentStorage;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

/** Export to a user-selected document, or grant temporary access to one shared HTML file. */
public class ChatExportDialogFragment extends DialogFragment {
    public static final String ARGUMENT_ACCOUNT = "com.xabber.android.ui.dialog.ChatExportDialogFragment.ARGUMENT_ACCOUNT";
    public static final String ARGUMENT_USER = "com.xabber.android.ui.dialog.ChatExportDialogFragment.ARGUMENT_USER";
    private static final String PENDING_NAME = "pending_document_name";

    private AccountJid account;
    private UserJid user;
    private EditText nameView;
    private CheckBox sendView;
    private String pendingName;
    private ExportViewModel exporter;

    private final ActivityResultLauncher<String> createDocument = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/html"), destination -> {
                String name = pendingName;
                pendingName = null;
                if (destination != null && name != null) exporter.export(account, user, name, destination);
                updateControls();
            });

    public static ChatExportDialogFragment newInstance(AccountJid account, UserJid user) {
        ChatExportDialogFragment fragment = new ChatExportDialogFragment();
        Bundle arguments = new Bundle();
        arguments.putParcelable(ARGUMENT_ACCOUNT, account);
        arguments.putParcelable(ARGUMENT_USER, user);
        fragment.setArguments(arguments);
        return fragment;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        account = requireArguments().getParcelable(ARGUMENT_ACCOUNT);
        user = requireArguments().getParcelable(ARGUMENT_USER);
        if (state != null) pendingName = state.getString(PENDING_NAME);
        exporter = new ViewModelProvider(this).get(ExportViewModel.class);
        exporter.result.observe(this, result -> {
            updateControls();
            if (result == null) return;
            exporter.result.setValue(null);
            if (result.failed) {
                Toast.makeText(requireContext(), R.string.ng_export_failed, Toast.LENGTH_LONG).show();
                return;
            }
            if (result.sharedFile != null) {
                try {
                    Uri uri = FileManager.getFileUri(result.sharedFile);
                    Intent share = new Intent(Intent.ACTION_SEND).setType("text/html")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    share.setClipData(ClipData.newRawUri("Chat export", uri));
                    startActivity(Intent.createChooser(share, getString(R.string.export_chat)));
                } catch (RuntimeException unavailable) {
                    Toast.makeText(requireContext(), R.string.ng_export_failed, Toast.LENGTH_LONG).show();
                    return;
                }
            } else {
                Toast.makeText(requireContext(), R.string.ng_export_saved, Toast.LENGTH_LONG).show();
            }
            dismiss();
        });
    }

    @Override public Dialog onCreateDialog(Bundle state) {
        View layout = requireActivity().getLayoutInflater().inflate(R.layout.export_chat, null);
        nameView = layout.findViewById(R.id.name);
        sendView = layout.findViewById(R.id.send);
        nameView.setText(getString(R.string.export_chat_mask,
                AccountManager.getInstance().getVerboseName(account),
                RosterManager.getInstance().getName(account, user)));
        return new AlertDialog.Builder(requireContext())
                .setTitle(R.string.export_chat_title)
                .setView(layout)
                .setPositiveButton(R.string.export_chat, null)
                .setNegativeButton(android.R.string.cancel, null).create();
    }

    @Override public void onStart() {
        super.onStart();
        ((AlertDialog) requireDialog()).getButton(Dialog.BUTTON_POSITIVE).setOnClickListener(view -> startExport());
        updateControls();
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(PENDING_NAME, pendingName);
    }

    private void startExport() {
        if (exporter.busy || pendingName != null) return;
        String name = nameView.getText().toString().trim();
        if (name.isEmpty()) {
            nameView.setError(getString(R.string.ng_export_name_required));
            return;
        }
        name = AttachmentStorage.safeFileName(name);
        if (!name.toLowerCase(Locale.ROOT).endsWith(".html")) name += ".html";
        if (sendView.isChecked()) exporter.export(account, user, name, null);
        else {
            pendingName = name;
            createDocument.launch(name);
        }
        updateControls();
    }

    private void updateControls() {
        if (!(getDialog() instanceof AlertDialog) || exporter == null) return;
        boolean busy = exporter.busy || pendingName != null;
        AlertDialog dialog = (AlertDialog) getDialog();
        if (dialog.getButton(Dialog.BUTTON_POSITIVE) != null) {
            dialog.getButton(Dialog.BUTTON_POSITIVE).setEnabled(!busy);
            dialog.getButton(Dialog.BUTTON_NEGATIVE).setEnabled(!busy);
        }
        if (nameView != null) nameView.setEnabled(!busy);
        if (sendView != null) sendView.setEnabled(!busy);
        setCancelable(!busy);
    }

    /** Keeps one export alive across rotation without retaining an Activity or Dialog. */
    public static final class ExportViewModel extends ViewModel {
        final MutableLiveData<ExportResult> result = new MutableLiveData<>();
        volatile boolean busy;

        public void export(AccountJid account, UserJid user, String name, Uri destination) {
            if (busy) return;
            busy = true;
            Application app = Application.getInstance();
            app.runInBackgroundUserRequest(() -> {
                File exported = null;
                ExportResult outcome;
                try {
                    exported = MessageManager.getInstance().exportChat(account, user, name);
                    if (destination != null) {
                        try (FileInputStream input = new FileInputStream(exported);
                             OutputStream output = app.getContentResolver().openOutputStream(destination, "wt")) {
                            if (output == null) throw new IOException("Document provider did not open the file");
                            byte[] buffer = new byte[64 * 1024];
                            int count;
                            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                            output.flush();
                        }
                    }
                    outcome = new ExportResult(destination == null ? exported : null, false);
                } catch (Exception failure) {
                    outcome = new ExportResult(null, true);
                } finally {
                    if (destination != null && exported != null) exported.delete();
                }
                busy = false;
                result.postValue(outcome);
            });
        }
    }

    private static final class ExportResult {
        final File sharedFile;
        final boolean failed;
        ExportResult(File sharedFile, boolean failed) { this.sharedFile = sharedFile; this.failed = failed; }
    }
}
