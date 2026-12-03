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
package com.xabber.android.ui.widget;

import android.content.Context;
import android.database.DataSetObserver;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.SpinnerAdapter;
import android.widget.TextView;
import androidx.appcompat.widget.AppCompatSpinner;

/** An account picker with a disabled prompt row; uses only public Android APIs. */
public class NoDefaultSpinner extends AppCompatSpinner {
    private PromptAdapter promptAdapter;

    public NoDefaultSpinner(Context context) { super(context); }
    public NoDefaultSpinner(Context context, AttributeSet attrs) { super(context, attrs); }
    public NoDefaultSpinner(Context context, AttributeSet attrs, int defStyle) { super(context, attrs, defStyle); }

    @Override public void setAdapter(SpinnerAdapter adapter) {
        if (promptAdapter != null) promptAdapter.detach();
        if (adapter == null) {
            promptAdapter = null;
            super.setAdapter(null);
            return;
        }
        promptAdapter = new PromptAdapter(adapter);
        super.setAdapter(promptAdapter);
        // Put the prompt after the real items so existing account indices stay unchanged.
        super.setSelection(adapter.getCount(), false);
    }

    private void selectPrompt(int position) { super.setSelection(position, false); }

    private final class PromptAdapter extends BaseAdapter implements SpinnerAdapter {
        private final SpinnerAdapter delegate;
        private int previousCount;
        private final DataSetObserver observer = new DataSetObserver() {
            @Override public void onChanged() {
                boolean wasPrompt = getSelectedItemPosition() == previousCount;
                previousCount = delegate.getCount();
                notifyDataSetChanged();
                if (wasPrompt) selectPrompt(previousCount);
            }
            @Override public void onInvalidated() { notifyDataSetInvalidated(); }
        };

        PromptAdapter(SpinnerAdapter delegate) {
            this.delegate = delegate;
            previousCount = delegate.getCount();
            delegate.registerDataSetObserver(observer);
        }

        void detach() { delegate.unregisterDataSetObserver(observer); }
        @Override public int getCount() { return delegate.getCount() + 1; }
        @Override public Object getItem(int position) {
            return position == delegate.getCount() ? null : delegate.getItem(position);
        }
        @Override public long getItemId(int position) {
            return position == delegate.getCount() ? Long.MIN_VALUE : delegate.getItemId(position);
        }
        @Override public boolean hasStableIds() { return delegate.hasStableIds(); }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return position < delegate.getCount(); }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            if (position < delegate.getCount()) return delegate.getView(position, null, parent);
            return prompt(parent, android.R.layout.simple_spinner_item);
        }
        @Override public View getDropDownView(int position, View convertView, ViewGroup parent) {
            if (position < delegate.getCount()) return delegate.getDropDownView(position, null, parent);
            return prompt(parent, android.R.layout.simple_spinner_dropdown_item);
        }
        private View prompt(ViewGroup parent, int layout) {
            TextView view = (TextView) LayoutInflater.from(getContext()).inflate(layout, parent, false);
            view.setText(getPrompt());
            view.setEnabled(false);
            return view;
        }
    }
}
