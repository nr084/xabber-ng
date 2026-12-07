package com.xabber.android.ui.widget.bottomnavigation;

import android.app.Activity;
import androidx.fragment.app.Fragment;
import android.content.Context;
import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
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
    private ImageView btnSearch;
    private SearchView searchView;
    private TextView tvUnreadCount;
    private View recentButton;
    private AccountShortcutAdapter adapter;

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
        btnSearch = (ImageView) view.findViewById(R.id.btnSearch);
        btnSearch.setOnClickListener(this);

        searchLayout = (RelativeLayout) view.findViewById(R.id.searchLayout);
        searchLayout.setOnClickListener(this);
        controlView = (LinearLayout) view.findViewById(R.id.controlView);
        expandSearchLayout = (RelativeLayout) view.findViewById(R.id.expandSearchLayout);

        accountList = (RecyclerView) view.findViewById(R.id.accountList);
        RecyclerView.LayoutManager layoutManager = new LinearLayoutManager(getActivity(), LinearLayoutManager.HORIZONTAL, false);
        accountList.setLayoutManager(layoutManager);

        adapter = new AccountShortcutAdapter(items, this);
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
        else if ((view.getId()) == R.id.btnSearch) {
            listener.onSearchClick();
            openSearch();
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

        this.items.clear();
        this.items.addAll(AccountShortcutVO.convert(list));
        adapter = new AccountShortcutAdapter(items, this);
        accountList.setAdapter(adapter);
        setLayoutParamToRecyclerView();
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

    private void setLayoutParamToRecyclerView() {
        boolean expandedSearch = items.size() < 3;
        searchLayout.setVisibility(expandedSearch ? View.VISIBLE : View.GONE);
        btnSearch.setVisibility(expandedSearch ? View.GONE : View.VISIBLE);
        float density = getResources().getDisplayMetrics().density;
        int availableWidth = getResources().getDisplayMetrics().widthPixels;
        int searchAndActions = Math.round(density * (expandedSearch ? 256 : 192));
        int maxAccountsWidth = Math.max(Math.round(44 * density), availableWidth - searchAndActions);
        int accountWidth = Math.min(maxAccountsWidth, Math.round(44 * density * items.size()));
        accountList.setLayoutParams(new LinearLayout.LayoutParams(accountWidth,
                LinearLayout.LayoutParams.MATCH_PARENT));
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
