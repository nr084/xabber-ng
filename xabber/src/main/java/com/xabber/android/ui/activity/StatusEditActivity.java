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
package com.xabber.android.ui.activity;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.widget.Toolbar;
import android.view.ContextMenu;
import android.view.ContextMenu.ContextMenuInfo;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.AdapterView.AdapterContextMenuInfo;
import android.widget.AdapterView.OnItemClickListener;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.account.AccountItem;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.account.SavedStatus;
import com.xabber.android.data.account.StatusMode;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.intent.AccountIntentBuilder;
import com.xabber.android.ui.adapter.StatusEditorAdapter;
import com.xabber.android.ui.adapter.StatusModeAdapter;
import com.xabber.android.ui.color.BarPainter;
import com.xabber.android.ui.helper.ToolbarHelper;

import java.util.EnumMap;

public class StatusEditActivity extends ManagedListActivity implements OnItemClickListener {

    private static final String SAVED_TEXT = "com.xabber.android.ui.activity.StatusEditor.SAVED_TEXT";
    private static final String SAVED_DRAFTS = "com.xabber.android.ui.activity.StatusEditor.SAVED_DRAFTS";
    private static final String SAVED_MODE = "com.xabber.android.ui.activity.StatusEditor.SAVED_MODE";

    private AccountJid account;
    private Spinner statusModeView;
    private EditText statusTextView;
    private StatusModeAdapter modes;
    private StatusMode editingMode;
    private final EnumMap<StatusMode, String> drafts = new EnumMap<>(StatusMode.class);

    private SavedStatus actionWithItem;
    private StatusEditorAdapter adapter;
    private View savedStatusesTextView;
    private View clearHistoryButton;

    public static Intent createIntent(Context context) {
        return StatusEditActivity.createIntent(context, null);
    }

    public static Intent createIntent(Context context, AccountJid account) {
        return new AccountIntentBuilder(context, StatusEditActivity.class).setAccount(account).build();
    }

    private static AccountJid getAccount(Intent intent) {
        return AccountIntentBuilder.getAccount(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) {
            return;
        }

        actionWithItem = null;

        setContentView(R.layout.activity_status);

        Toolbar toolbar = ToolbarHelper.setUpDefaultToolbar(this,
                getText(R.string.status_editor), R.drawable.ic_clear_white_24dp);
        toolbar.setNavigationContentDescription(android.R.string.cancel);
        toolbar.setNavigationOnClickListener(view -> finish());
        findViewById(R.id.action_change_status).setOnClickListener(view -> changeStatus());

        Intent intent = getIntent();
        account = StatusEditActivity.getAccount(intent);

        BarPainter barPainter = new BarPainter(this, toolbar);

        if (account != null) {
            barPainter.updateWithAccountName(account);
        } else {
            barPainter.setDefaultColor();
        }

        ListView listView = getListView();
        listView.setOnItemClickListener(this);
        registerForContextMenu(listView);
        adapter = new StatusEditorAdapter(this);

        View form = getLayoutInflater().inflate(R.layout.status_editor_header, listView, false);
        listView.addHeaderView(form, null, false);
        View footer = getLayoutInflater().inflate(R.layout.status_history_footer, listView, false);
        listView.addFooterView(footer, null, false);
        clearHistoryButton = footer.findViewById(R.id.clear_status_history_button);
        clearHistoryButton.setOnClickListener(view -> clearStatusHistory());
        setListAdapter(adapter);

        TextView scope = form.findViewById(R.id.status_scope);
        scope.setText(account == null ? getText(R.string.status_scope_all) : account.getFullJid().asBareJid().toString());
        statusTextView = form.findViewById(R.id.status_text);
        statusModeView = form.findViewById(R.id.status_icon);
        modes = new StatusModeAdapter(this, account, false);
        statusModeView.setAdapter(modes);
        savedStatusesTextView = form.findViewById(R.id.saved_statuses_textview);

        StatusMode statusMode;
        String statusText;
        if (savedInstanceState == null || !savedInstanceState.containsKey(SAVED_MODE)) {
            if (account == null) {
                statusMode = SettingsManager.statusMode();
                statusText = modes.getStatusText(statusMode);
            } else {
                AccountItem accountItem = AccountManager.getInstance().getAccount(account);
                if (accountItem == null) {
                    Application.getInstance().onError(R.string.NO_SUCH_ACCOUNT);
                    finish();
                    return;
                }
                statusMode = accountItem.isEnabled() ? accountItem.getRawStatusMode() : StatusMode.unavailable;
                statusText = modes.getStatusText(statusMode);
            }
        } else {
            statusMode = StatusMode.valueOf(savedInstanceState.getString(SAVED_MODE));
            statusText = savedInstanceState.getString(SAVED_TEXT);
            Bundle savedDrafts = savedInstanceState.getBundle(SAVED_DRAFTS);
            if (savedDrafts != null) {
                for (String name : savedDrafts.keySet()) {
                    drafts.put(StatusMode.valueOf(name), savedDrafts.getString(name));
                }
            }
        }
        showStatus(statusMode, statusText);
        statusModeView.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                StatusMode mode = modes.getItem(position);
                if (editingMode == mode) return;
                saveDraft();
                editingMode = mode;
                String draft = drafts.get(mode);
                statusTextView.setText(draft == null ? modes.getStatusText(mode) : draft);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (editingMode == null) return;
        outState.putString(SAVED_MODE, editingMode.name());
        outState.putString(SAVED_TEXT, statusTextView.getText().toString());
        Bundle savedDrafts = new Bundle();
        drafts.forEach((mode, text) -> savedDrafts.putString(mode.name(), text));
        outState.putBundle(SAVED_DRAFTS, savedDrafts);
    }

    private void setStatus(StatusMode statusMode, String statusText) {
        AccountManager.getInstance().applyUserStatus(account, statusMode, statusText);
    }

    private void saveDraft() {
        if (editingMode != null) drafts.put(editingMode, statusTextView.getText().toString());
    }

    private void showStatus(StatusMode statusMode, String statusText) {
        saveDraft();
        int position = modes.positionOf(statusMode);
        editingMode = modes.getItem(position);
        statusModeView.setSelection(position);
        statusTextView.setText(statusText);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        adapter.onChange();
        setStatusHistoryVisibility();
    }

    private void setStatusHistoryVisibility() {
        boolean isHistoryEmpty = AccountManager.getInstance().getSavedStatuses().isEmpty();
        int visibility = isHistoryEmpty ? View.GONE : View.VISIBLE;

        clearHistoryButton.setVisibility(visibility);
        savedStatusesTextView.setVisibility(visibility);
    }

    private void clearStatusHistory() {
        AccountManager.getInstance().clearSavedStatuses();
        adapter.onChange();
        setStatusHistoryVisibility();
    }

    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);
        actionWithItem = null;
        if (!(menuInfo instanceof AdapterContextMenuInfo info)
                || !(getListView().getItemAtPosition(info.position) instanceof SavedStatus status)) {
            return;
        }
        actionWithItem = status;

        MenuInflater inflater = getMenuInflater();
        inflater.inflate(R.menu.item_status, menu);
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        if (actionWithItem == null) return super.onContextItemSelected(item);
        if ((item.getItemId()) == R.id.action_select_status) {
            setStatus(actionWithItem.getStatusMode(), actionWithItem.getStatusText());
            finish();
            return true;
        }
        else if ((item.getItemId()) == R.id.action_edit_status) {
            showStatus(actionWithItem.getStatusMode(), actionWithItem.getStatusText());
            statusTextView.requestFocus();
            return true;
        }
        else if ((item.getItemId()) == R.id.action_remove_status) {
            AccountManager.getInstance().removeSavedStatus(actionWithItem);
            adapter.onChange();
            setStatusHistoryVisibility();
            return true;
        }
        return false;
    }

    private void changeStatus() {
        setStatus(editingMode, statusTextView.getText().toString());
        finish();
    }

    @Override
    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
        if (!(parent.getItemAtPosition(position) instanceof SavedStatus savedStatus)) return;
        setStatus(savedStatus.getStatusMode(), savedStatus.getStatusText());
        finish();
    }

}
