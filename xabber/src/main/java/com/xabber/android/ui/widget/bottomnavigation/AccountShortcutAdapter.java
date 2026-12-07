package com.xabber.android.ui.widget.bottomnavigation;

import androidx.recyclerview.widget.RecyclerView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.xabber.android.R;

import java.util.ArrayList;

import de.hdodenhof.circleimageview.CircleImageView;

/**
 * Created by valery.miller on 06.10.17.
 */

public class AccountShortcutAdapter extends RecyclerView.Adapter<AccountShortcutAdapter.ViewHolder> {

    private final ArrayList<AccountShortcutVO> items;
    private final View.OnClickListener listener;
    private final View.OnLongClickListener longClickListener;
    private boolean switcherEnabled;

    public AccountShortcutAdapter(ArrayList<AccountShortcutVO> items,
                                  View.OnClickListener listener, View.OnLongClickListener longClickListener) {
        this.items = items;
        this.listener = listener;
        this.longClickListener = longClickListener;
    }

    void update(boolean switcherEnabled) {
        this.switcherEnabled = switcherEnabled;
        notifyDataSetChanged();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {

        public CircleImageView ivAvatar;
        public ImageView ivStatus;

        public ViewHolder(View v) {
            super(v);
            ivAvatar = (CircleImageView) v.findViewById(R.id.ivAvatar);
            ivStatus = (ImageView) v.findViewById(R.id.ivStatus);
        }
    }


    @Override
    public AccountShortcutAdapter.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.avatar_view_xsmall, parent, false);

        view.setOnClickListener(listener);
        return new AccountShortcutAdapter.ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(AccountShortcutAdapter.ViewHolder holder, int position) {

        AccountShortcutVO account = items.get(position);
        holder.itemView.setOnLongClickListener(switcherEnabled ? longClickListener : null);
        holder.itemView.setLongClickable(switcherEnabled);
        holder.ivAvatar.setImageDrawable(account.getAvatar());
        //holder.ivAvatar.setBorderColor(account.getAccountColorIndicator());
        holder.ivStatus.setImageLevel(account.getStatusLevel());
    }

    @Override
    public int getItemCount() {
        return items.size();
    }
}
