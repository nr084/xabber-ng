package com.xabber.android.ui.widget.bottomnavigation;

import android.app.Activity;
import androidx.fragment.app.Fragment;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.ArrayAdapter;
import android.widget.ListPopupWindow;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.SearchView;
import android.widget.TextView;

import com.xabber.android.R;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.AccountJid;

import java.util.ArrayList;
import java.util.Collections;

/**
 * Created by valery.miller on 05.10.17.
 */

public class BottomMenu extends Fragment implements View.OnClickListener {

    public interface OnClickListener {
        void onRecentClick();
        void onMenuClick();
        void onAccountShortcutClick(AccountJid jid);
        void onSearchClick();
        void onSearch(String filter);
    }

    private OnClickListener listener;
    private RecyclerView accountList;
    private RelativeLayout searchLayout;
    private LinearLayout controlView;
    private RelativeLayout expandSearchLayout;
    private SearchView searchView;
    private TextView tvUnreadCount;
    private View recentButton;
    private AccountShortcutAdapter adapter;
    private AccountJid displayedAccount;
    private ListPopupWindow accountPopup;

    private ArrayList<AccountShortcutVO> items = new ArrayList<>();

    public static BottomMenu newInstance() {
        return new BottomMenu();
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);

        try {
            listener = (OnClickListener) context;
        } catch (ClassCastException e) {
            throw new ClassCastException(context.toString() + " must implement OnClickListener");
        }
    }

    @Override
    public void onAttach(Activity activity) {
        super.onAttach(activity);

        try {
            listener = (OnClickListener) activity;
        } catch (ClassCastException e) {
            throw new ClassCastException(activity.toString() + " must implement OnClickListener");
        }
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, @Nullable ViewGroup container, Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.ng_bottom_navigation, container, false);
        recentButton = view.findViewById(R.id.recentButtonView);
        view.findViewById(R.id.btnRecent).setOnClickListener(this);
        view.findViewById(R.id.btnMenu).setOnClickListener(this);
        view.findViewById(R.id.btnAddContact).setOnClickListener(v -> startActivity(
                com.xabber.android.ui.activity.ContactAddActivity.createIntent(requireContext(),
                        AccountManager.getInstance().getSelectedAccount())));
        searchLayout = (RelativeLayout) view.findViewById(R.id.searchLayout);
        searchLayout.setOnClickListener(this);
        controlView = (LinearLayout) view.findViewById(R.id.controlView);
        expandSearchLayout = (RelativeLayout) view.findViewById(R.id.expandSearchLayout);

        accountList = (RecyclerView) view.findViewById(R.id.accountList);
        RecyclerView.LayoutManager layoutManager = new LinearLayoutManager(getActivity(), LinearLayoutManager.HORIZONTAL, false);
        accountList.setLayoutManager(layoutManager);

        adapter = new AccountShortcutAdapter(items, this, this::showAccountSwitcher);
        accountList.setAdapter(adapter);

        searchView = (SearchView) view.findViewById(R.id.searchView);
        searchView.setQueryHint(getString(R.string.contact_search_hint));

        searchView.setOnQueryTextListener(new android.widget.SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                return false;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                listener.onSearch(newText);
                return true;
            }
        });

        searchView.setOnCloseListener(new SearchView.OnCloseListener() {
            @Override
            public boolean onClose() {
                closeSearch();
                return true;
            }
        });

        tvUnreadCount = (TextView) view.findViewById(R.id.tvUnreadCount);
        return view;
    }

    @Override
    public void onViewCreated(View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        update();
    }

    @Override
    public void onClick(View view) {
        if ((view.getId()) == R.id.btnRecent) {
            listener.onRecentClick();
        }
        else if ((view.getId()) == R.id.btnMenu) {
            listener.onMenuClick();
        }
        else if ((view.getId()) == R.id.searchLayout) {
            listener.onSearchClick();
            openSearch();
        }
        else if ((view.getId()) == R.id.avatarView) {
            int position = accountList.getChildLayoutPosition(view);
            if (position == RecyclerView.NO_POSITION || position >= items.size()) return;
            AccountJid accountJid = items.get(position).getAccountJid();
            listener.onAccountShortcutClick(accountJid);
        }
    }

    public void update() {
        ArrayList<AccountJid> list = new ArrayList<>();
        list.addAll(AccountManager.getInstance().getEnabledAccounts());
        Collections.sort(list);
        recentButton.setVisibility(AccountManager.getInstance().getAllAccounts().size() == 1
                && !list.isEmpty() ? View.GONE : View.VISIBLE);

        AccountJid selected = AccountManager.getInstance().getSelectedAccount();
        if (list.contains(selected)) {
            displayedAccount = selected;
        } else if (!list.contains(displayedAccount)) {
            displayedAccount = list.isEmpty() ? null : list.get(0);
        }
        items.clear();
        if (displayedAccount != null) items.add(AccountShortcutVO.convert(displayedAccount));
        adapter.update(list.size() > 1);
        accountList.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private boolean showAccountSwitcher(View anchor) {
        var manager = AccountManager.getInstance();
        var accounts = new ArrayList<>(manager.getEnabledAccounts());
        if (accounts.size() < 2) return false;
        if (accountPopup != null) accountPopup.dismiss();
        Collections.sort(accounts);
        var rows = AccountShortcutVO.convert(accounts);
        Context context = anchor.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        var popup = new ListPopupWindow(context);
        popup.setAnchorView(anchor);
        popup.setModal(true);
        popup.setInputMethodMode(ListPopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setContentWidth(Math.min(Math.round(272 * density),
                Math.max(anchor.getWidth(), requireView().getWidth() - Math.round(32 * density))));
        popup.setVerticalOffset(-Math.round(8 * density));
        var colors = context.obtainStyledAttributes(new int[]{R.attr.bottom_navigation_background});
        var background = new GradientDrawable();
        background.setColor(colors.getColor(0, 0xff222a38));
        colors.recycle();
        background.setCornerRadius(18 * density);
        popup.setBackgroundDrawable(background);
        AccountJid selected = manager.getSelectedAccount();
        popup.setAdapter(new ArrayAdapter<AccountShortcutVO>(context, R.layout.ng_account_switcher_row, rows) {
            @Override
            public View getView(int position, View recycled, ViewGroup parent) {
                View row = recycled != null ? recycled : LayoutInflater.from(context)
                        .inflate(R.layout.ng_account_switcher_row, parent, false);
                AccountShortcutVO account = getItem(position);
                View avatarView = row.findViewById(R.id.avatarView);
                avatarView.setClickable(false);
                avatarView.setFocusable(false);
                var avatar = (de.hdodenhof.circleimageview.CircleImageView) row.findViewById(R.id.ivAvatar);
                avatar.setImageDrawable(account.getAvatar());
                boolean current = account.getAccountJid().equals(selected);
                avatar.setBorderColor(account.getAccountColorIndicator());
                avatar.setBorderWidth(current ? Math.round(2 * density) : 0);
                ((ImageView) row.findViewById(R.id.ivStatus)).setImageLevel(account.getStatusLevel());
                TextView name = row.findViewById(R.id.account_switcher_name);
                name.setText(manager.getVerboseName(account.getAccountJid()));
                name.setTypeface(Typeface.DEFAULT, current ? Typeface.BOLD : Typeface.NORMAL);
                row.setSelected(current);
                return row;
            }
        });
        popup.setOnItemClickListener((parent, view, position, id) -> {
            AccountJid account = rows.get(position).getAccountJid();
            popup.dismiss();
            if (manager.getEnabledAccounts().contains(account)) {
                listener.onAccountShortcutClick(account);
                update();
            }
        });
        accountPopup = popup;
        popup.setOnDismissListener(() -> accountPopup = null);
        popup.show();
        return true;
    }

    @Override
    public void onDestroyView() {
        if (accountPopup != null) accountPopup.dismiss();
        super.onDestroyView();
    }

    public void setUnreadMessages(int count) {
        if (tvUnreadCount != null) {
            if (count > 0) {
                if (count > 99) count = 99;
                tvUnreadCount.setText(String.valueOf(count));
                tvUnreadCount.setVisibility(View.VISIBLE);
            } else tvUnreadCount.setVisibility(View.GONE);
        }
    }

    private void openSearch() {
        expandSearchLayout.setVisibility(View.VISIBLE);
        controlView.setVisibility(View.GONE);
        searchView.setIconified(false);
        searchView.requestFocus();
        ((InputMethodManager) getActivity().getSystemService(Context.INPUT_METHOD_SERVICE)).
                toggleSoftInput(InputMethodManager.SHOW_FORCED, InputMethodManager.HIDE_IMPLICIT_ONLY);
    }

    public void closeSearch() {
        expandSearchLayout.setVisibility(View.GONE);
        controlView.setVisibility(View.VISIBLE);
        searchView.setQuery("", true);
        searchView.clearFocus();
    }
}
