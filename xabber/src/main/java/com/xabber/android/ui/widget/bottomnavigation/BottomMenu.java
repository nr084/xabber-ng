package com.xabber.android.ui.widget.bottomnavigation;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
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
import com.xabber.android.ui.activity.ConferenceSelectActivity;
import com.xabber.android.ui.activity.ContactAddActivity;
import com.xabber.android.ui.activity.StatusEditActivity;
import com.xabber.android.ui.adapter.StatusModeAdapter;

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
        boolean isAccountContactListOpen(AccountJid jid);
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
                ContactAddActivity.createIntent(requireContext(),
                        AccountManager.getInstance().getSelectedAccount())));
        view.findViewById(R.id.btnAddConference).setOnClickListener(v -> {
            var accounts = AccountManager.getInstance();
            AccountJid selected = accounts.getSelectedAccount();
            AccountJid account = selected != null && accounts.getEnabledAccounts().contains(selected)
                    ? selected : displayedAccount;
            startActivity(ConferenceSelectActivity.createIntent(requireContext(), account));
        });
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
            closeSearch();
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
            if (isSearchOpen() || !listener.isAccountContactListOpen(accountJid)) {
                closeSearch();
                listener.onAccountShortcutClick(accountJid);
            } else {
                showStatusMenu(accountJid);
            }
        }
    }

    private void showStatusMenu(AccountJid account) {
        var manager = AccountManager.getInstance();
        if (manager.getAccount(account) == null) return;
        var modes = new StatusModeAdapter(requireActivity(), account, true);
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.status_editor)
                .setAdapter(modes, (dialog, position) -> {
                    var mode = modes.getItem(position);
                    manager.applyUserStatus(account, mode, modes.getStatusText(mode));
                })
                .setNeutralButton(R.string.edit_status, (dialog, button) ->
                        startActivity(StatusEditActivity.createIntent(requireContext(), account)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    public void update() {
        var manager = AccountManager.getInstance();
        var allAccounts = manager.getAllAccounts();
        boolean singleAccount = allAccounts.size() == 1;
        var list = new ArrayList<>(singleAccount ? allAccounts : manager.getEnabledAccounts());
        Collections.sort(list);
        recentButton.setVisibility(singleAccount ? View.GONE : View.VISIBLE);

        AccountJid selected = manager.getSelectedAccount();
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
                closeSearch();
                listener.onAccountShortcutClick(account);
                update();
            }
        });
        accountPopup = popup;
        var screen = (ViewGroup) requireActivity().findViewById(android.R.id.content);
        View content = screen.getChildAt(0);
        var shade = new android.graphics.drawable.ColorDrawable(0x38000000);
        shade.setBounds(0, 0, screen.getWidth(), screen.getHeight());
        popup.setOnDismissListener(() -> {
            screen.getOverlay().remove(shade);
            if (android.os.Build.VERSION.SDK_INT >= 31 && content != null) {
                content.setRenderEffect(null);
            }
            accountPopup = null;
        });
        popup.show();
        if (popup.isShowing()) {
            if (android.os.Build.VERSION.SDK_INT >= 31 && content != null) {
                content.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                        16 * density, 16 * density, android.graphics.Shader.TileMode.CLAMP));
            }
            screen.getOverlay().add(shade);
        }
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

    private boolean isSearchOpen() {
        return expandSearchLayout != null && expandSearchLayout.getVisibility() == View.VISIBLE;
    }

    public void closeSearch() {
        if (!isSearchOpen()) return;
        var keyboard = requireContext().getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(searchView.getWindowToken(), 0);
        expandSearchLayout.setVisibility(View.GONE);
        controlView.setVisibility(View.VISIBLE);
        searchView.setQuery("", false);
        searchView.clearFocus();
    }
}
