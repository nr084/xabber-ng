package com.xabber.android.service;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import com.xabber.android.data.Application;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.account.StatusMode;
import com.xabber.android.data.account.listeners.OnAccountChangedListener;
import com.xabber.android.data.entity.AccountJid;
import java.util.ArrayList;
import java.util.Collection;

public class ConnectionTileService extends TileService implements OnAccountChangedListener {
    @Override public void onStartListening() {
        super.onStartListening();
        Application.getInstance().addUIListener(OnAccountChangedListener.class, this);
        refresh();
    }

    @Override public void onStopListening() {
        Application.getInstance().removeUIListener(OnAccountChangedListener.class, this);
        super.onStopListening();
    }

    @Override public void onAccountsChanged(Collection<AccountJid> accounts) {
        refresh();
    }

    private boolean wantsConnection(Collection<AccountJid> accounts) {
        for (AccountJid account : accounts) {
            if (AccountManager.getInstance().getAccount(account).getRawStatusMode().isOnline()) return true;
        }
        return false;
    }

    private void refresh() {
        Tile tile = getQsTile();
        if (tile == null) return;
        int state = Tile.STATE_UNAVAILABLE;
        if (Application.getInstance().isInitialized()) {
            Collection<AccountJid> accounts = AccountManager.getInstance().getEnabledAccounts();
            if (!accounts.isEmpty()) state = wantsConnection(accounts) ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        }
        tile.setState(state);
        tile.updateTile();
    }

    @Override public void onClick() {
        super.onClick();
        if (!Application.getInstance().isInitialized()) return;
        AccountManager manager = AccountManager.getInstance();
        Collection<AccountJid> accounts = new ArrayList<>(manager.getEnabledAccounts());
        StatusMode mode = wantsConnection(accounts) ? StatusMode.unavailable : StatusMode.available;
        for (AccountJid account : accounts) {
            manager.setStatus(account, mode, manager.getAccount(account).getStatusText());
        }
        refresh();
    }
}
