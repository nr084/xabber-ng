package com.xabber.android.ui.adapter.accountoptions;


import androidx.recyclerview.widget.RecyclerView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import com.xabber.android.R;
import com.xabber.android.data.account.AccountItem;


public class AccountOptionsAdapter extends RecyclerView.Adapter<AccountOptionViewHolder>
        implements AccountOptionClickListener {

    private final AccountOption[] options;
    private final Listener listener;
    private final AccountItem accountItem;

    public interface Listener {
        void onAccountOptionClick(AccountOption option);
    }

    public AccountOptionsAdapter(AccountOption[] options, Listener listener, AccountItem accountItem) {
        this.options = options;
        this.listener = listener;
        this.accountItem = accountItem;
    }

    @Override
    public AccountOptionViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        View itemView = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_account_option, parent, false);

        return new AccountOptionViewHolder(itemView, this);
    }

    @Override
    public void onBindViewHolder(AccountOptionViewHolder holder, int position) {
        AccountOption accountOption = options[position];

        holder.title.setEnabled(true);
        holder.description.setEnabled(true);
        holder.icon.setImageResource(accountOption.getIconId());
        holder.icon.clearColorFilter();
        if (accountOption == AccountOption.OMEMO_DEVICES) {
            holder.icon.setColorFilter(0xFF757575);
        }
        holder.title.setText(accountOption.getTitleId());
        holder.description.setText(accountOption.getDescription());

        if (position == 0) {
            holder.separator.setVisibility(View.GONE);
        } else {
            holder.separator.setVisibility(View.VISIBLE);
        }



        if (accountOption.equals(AccountOption.SESSIONS)) {
            if (accountItem.getConnectionSettings().getXToken() != null &&
                    !accountItem.getConnectionSettings().getXToken().isExpired()) {
                holder.title.setEnabled(true);
                holder.description.setEnabled(true);
                holder.description.setText(R.string.account_active_sessions_summary);
            } else {
                holder.title.setEnabled(false);
                holder.description.setEnabled(false);
                holder.description.setText(R.string.account_active_sessions_disabled);
            }
        }
    }

    @Override
    public int getItemCount() {
        return options.length;
    }

    @Override
    public void onAccountOptionClick(int adapterPosition) {
        listener.onAccountOptionClick(options[adapterPosition]);
    }
}
