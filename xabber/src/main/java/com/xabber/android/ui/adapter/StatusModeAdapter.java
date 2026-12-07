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
package com.xabber.android.ui.adapter;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import com.xabber.android.R;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.account.StatusMode;
import com.xabber.android.data.entity.AccountJid;

import java.util.List;

public class StatusModeAdapter extends BaseAdapter {
    private static final List<StatusMode> MODES = List.of(StatusMode.chat, StatusMode.available,
            StatusMode.away, StatusMode.xa, StatusMode.dnd, StatusMode.unavailable);

    private final Activity activity;
    private final AccountJid account;
    private final boolean showMessages;

    public StatusModeAdapter(Activity activity, AccountJid account, boolean showMessages) {
        this.activity = activity;
        this.account = account;
        this.showMessages = showMessages;
    }

    @Override
    public int getCount() {
        return MODES.size();
    }

    @Override
    public StatusMode getItem(int position) {
        return MODES.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    public int positionOf(StatusMode mode) {
        return Math.max(0, MODES.indexOf(mode));
    }

    public String getStatusText(StatusMode mode) {
        String text = AccountManager.getInstance().getRememberedStatusText(account, mode);
        if (text != null) return text;
        return activity.getString(switch (mode) {
            case chat -> R.string.status_default_chat;
            case available -> R.string.status_default_available;
            case away -> R.string.status_default_away;
            case xa -> R.string.status_default_xa;
            case dnd -> R.string.status_default_dnd;
            default -> R.string.status_default_offline;
        });
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        return bind(position, convertView, parent, showMessages);
    }

    @Override
    public View getDropDownView(int position, View convertView, ViewGroup parent) {
        return bind(position, convertView, parent, true);
    }

    private View bind(int position, View recycled, ViewGroup parent, boolean preview) {
        View view = recycled == null
                ? activity.getLayoutInflater().inflate(R.layout.item_status_mode, parent, false) : recycled;
        StatusMode mode = getItem(position);
        ((ImageView) view.findViewById(R.id.icon)).setImageLevel(mode.getStatusLevel());
        ((TextView) view.findViewById(R.id.name)).setText(
                mode == StatusMode.unavailable ? R.string.status_disconnected : mode.getStringID());
        TextView message = view.findViewById(R.id.status_mode_message);
        String text = preview ? getStatusText(mode) : "";
        message.setText(text);
        message.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        return view;
    }
}
